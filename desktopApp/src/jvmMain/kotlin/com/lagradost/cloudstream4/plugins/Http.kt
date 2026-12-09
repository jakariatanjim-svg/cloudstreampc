package com.lagradost.cloudstream4.plugins

import java.io.File
import java.net.HttpURLConnection
import java.net.URI

/**
 * The extension engine only needs three things from the network: a text body, a
 * file, and one redirect lookup for short codes. Plain HttpURLConnection keeps
 * that independent of the HTTP stack the library uses internally.
 */
internal object Http {
    private const val TIMEOUT_MS = 20_000
    private const val USER_AGENT = "CloudStream/1.0 (Windows)"

    private fun open(url: String): HttpURLConnection {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        return connection
    }

    fun text(url: String): String {
        val connection = open(url)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("$url answered $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    fun download(url: String, target: File) {
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, "${target.name}.part")
        val connection = open(url)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("$url answered $code")
            connection.inputStream.use { input ->
                part.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }

        if (target.exists() && !target.delete()) throw IllegalStateException("Cannot replace ${target.name}")
        if (!part.renameTo(target)) throw IllegalStateException("Cannot write ${target.name}")
    }

    /** Returns the target of a short code without downloading the response body. */
    fun redirectOf(url: String): String? {
        val connection = open(url)
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            val code = connection.responseCode
            if (code !in 300..399) return null
            return connection.getHeaderField("Location")
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Turns whatever the user typed into a repository URL, accepting the same forms
 * as the Android app: a plain URL, a cloudstreamrepo:// or cs.repo shortcut, or
 * a short code looked up at cutt.ly (py.md for codes starting with "!").
 */
internal object Shortcodes {
    private val SHORTCUT = Regex("^(cloudstreamrepo://)|(https://cs\\.repo/\\??)")
    private val CODE = Regex("^[A-Za-z0-9!_-]+$")

    fun toRepositoryUrl(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null

        if (text.startsWith("http://") || text.startsWith("https://")) return normalize(text)

        if (text.contains(SHORTCUT)) {
            val stripped = text.replace(SHORTCUT, "")
            return normalize(if (stripped.startsWith("http")) stripped else "https://$stripped")
        }

        if (!CODE.matches(text)) return null

        val lookup = if (text.startsWith("!")) {
            "https://py.md/${text.removePrefix("!")}"
        } else {
            "https://cutt.ly/$text"
        }
        return Http.redirectOf(lookup)?.let { normalize(it) }
    }

    private fun normalize(url: String): String = url.trim().removeSuffix("/")
}
