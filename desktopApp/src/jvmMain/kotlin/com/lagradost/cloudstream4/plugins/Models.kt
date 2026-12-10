package com.lagradost.cloudstream4.plugins

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val desktopJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
}

/** A repository file (repo.json) as published by an extension author. */
@Serializable
data class RepoManifest(
    val name: String = "",
    val description: String? = null,
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList(),
)

/**
 * One entry of a plugin list. Repositories publish the Android file under [url] and,
 * when the author keeps the desktop build up to date, the JVM file under [jarUrl].
 * Only the jar can be loaded here; the .cs3 file is a dex archive.
 */
@Serializable
data class SitePlugin(
    val url: String = "",
    val jarUrl: String? = null,
    val jarHash: String? = null,
    val jarFileSize: Long? = null,
    val status: Int = 1,
    val version: Int = 1,
    val apiVersion: Int = 1,
    val name: String = "",
    val internalName: String = "",
    val authors: List<String> = emptyList(),
    val description: String? = null,
    val repositoryUrl: String? = null,
    val language: String? = null,
    val iconUrl: String? = null,
    val fileSize: Long? = null,
    val fileHash: String? = null,
)

/** A repository the user has added. */
@Serializable
data class RepositoryInfo(
    val name: String,
    val url: String,
    val description: String? = null,
    val iconUrl: String? = null,
)

/** A plugin file that sits in the data folder. */
@Serializable
data class InstalledPlugin(
    val internalName: String,
    val name: String,
    val repositoryUrl: String,
    val version: Int,
    val relativePath: String,
    val enabled: Boolean = true,
)

@Serializable
data class SavedState(
    val repositories: List<RepositoryInfo> = emptyList(),
    val plugins: List<InstalledPlugin> = emptyList(),
    /** The extension lists, kept so the repository cards are not blank on the next start. */
    val available: Map<String, List<SitePlugin>> = emptyMap(),
)

/** The manifest.json inside a plugin file. */
@Serializable
data class PluginManifest(
    val name: String? = null,
    val pluginClassName: String? = null,
    val requiresResources: Boolean = false,
    val version: Int? = null,
)
