package com.lagradost.cloudstream4.plugins

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest

private const val COMMUNITY_REPOSITORIES =
    "https://raw.githubusercontent.com/recloudstream/cs-repos/master/repos-db.json"

/** The repository the project itself publishes; the only one with JVM builds today. */
private const val OFFICIAL_REPOSITORY =
    "https://raw.githubusercontent.com/recloudstream/extensions/master/repo.json"

/**
 * Keeps the repository list, the extension files and the loaded plugins in one
 * place. Everything it calls runs on the caller's dispatcher; the blocking work
 * is pushed to IO so the window stays responsive.
 */
class ExtensionManager {
    var repositories by mutableStateOf<List<RepositoryInfo>>(emptyList())
        private set

    var plugins by mutableStateOf<List<InstalledPlugin>>(emptyList())
        private set

    /** Extension lists per repository URL, filled in as repositories are read. */
    var available by mutableStateOf<Map<String, List<SitePlugin>>>(emptyMap())
        private set

    /** Extensions that are installed but did not load, with the reason. */
    var problems by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var status by mutableStateOf<String?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    private val loaded = mutableMapOf<String, LoadedPlugin>()

    fun start() {
        val saved = readState()
        repositories = saved.repositories
        plugins = saved.plugins
        available = saved.available
        if (saved.repositories.isEmpty()) {
            // A fresh window starts with the one repository that publishes PC builds,
            // so there is something to install without hunting for a link first.
            repositories = listOf(
                RepositoryInfo(
                    name = "Cloudstream providers repository",
                    url = OFFICIAL_REPOSITORY,
                )
            )
            save()
            status = "The official repository was added. Install an extension from it to start."
        }

        loadInstalled()
        if (saved.repositories.isNotEmpty() && problems.isNotEmpty()) {
            status = "${problems.size} extension(s) did not load. Press Repair to fetch them again."
        }
    }

    /** Loads every enabled extension and remembers the ones that failed. */
    private fun loadInstalled() {
        val failed = mutableMapOf<String, String>()
        plugins.filter { it.enabled }.forEach { entry ->
            runCatching { loadEntry(entry) }
                .onFailure { failed[entry.internalName] = it.message ?: it.toString() }
        }
        problems = failed
    }

    suspend fun addRepository(input: String) = runBusy {
        val url = Shortcodes.toRepositoryUrl(input)
            ?: throw IllegalArgumentException(
                "That is not a repository link or a short code. A link such as " +
                    "https://github.com/name/repo works, and so does a code like 3737."
            )

        if (repositories.any { it.url == url }) {
            status = "That repository is already in the list."
            return@runBusy
        }

        val manifest = fetchManifest(url)
        val info = RepositoryInfo(
            name = manifest.name.ifBlank { url },
            url = url,
            description = manifest.description,
        )
        repositories = repositories + info
        save()

        val list = fetchPlugins(manifest)
        val desktop = list.count { !it.jarUrl.isNullOrBlank() }

        if (list.any { it.internalName.equals("Mega", ignoreCase = true) }) {
            // The Mega repository only exists to hand over the community list, and on
            // the desktop no plugin has to run for that to happen.
            available = available + (url to list)
            save()
            val added = addCommunityRepositories(url)
            status = "Mega handed over $added repositories. Mega itself is only a list, " +
                "so it can be removed from the list now."
        } else {
            available = available + (url to list)
            save()
            status = when {
                list.isEmpty() -> "Nothing in ${info.name}."
                desktop == 0 -> "${info.name} has ${list.size} extensions, all built for Android. " +
                    "They are converted here when installed."

                else -> "${desktop} of ${list.size} extensions in ${info.name} have a PC build; " +
                    "the rest are converted from the Android build."
            }
        }
    }

    suspend fun refreshAll() = runBusy {
        val seen = refreshLists(repositories.map { it.url })
        status = "$seen extensions across ${repositories.size} repositories."
    }

    /** Reads the repositories that were never read, so a fresh list is not refetched. */
    suspend fun refreshMissing() = runBusy {
        val pending = repositories.filter { it.url !in available }.map { it.url }
        if (pending.isEmpty()) return@runBusy
        val seen = refreshLists(pending)
        status = "$seen extensions across ${repositories.size} repositories."
    }

    /**
     * Downloads the desktop build again for every extension that failed to load. The
     * files saved by the first version of the window were Android archives, so this is
     * what turns them into working extensions without the user removing them by hand.
     */
    suspend fun repair() = runBusy {
        if (problems.isEmpty()) return@runBusy
        refreshLists(repositories.map { it.url })

        var fixed = 0
        val broken = plugins.filter { it.enabled && problems.containsKey(it.internalName) }
        broken.forEach { entry ->
            val candidate = available[entry.repositoryUrl]
                ?.firstOrNull { it.internalName == entry.internalName }
                ?: available.values.firstNotNullOfOrNull { list ->
                    list.firstOrNull { it.internalName == entry.internalName }
                }
            if (candidate == null) return@forEach
            runCatching { installNow(entry.repositoryUrl, candidate) }.onSuccess { fixed++ }
        }

        status = when {
            fixed > 0 -> "$fixed extension(s) downloaded again and loaded."
            broken.isEmpty() -> "Nothing needed repairing."
            else -> "The extensions that failed could not be converted either."
        }
    }

    suspend fun addCommunityRepositories(except: String? = null) = addCommunity(except)

    suspend fun install(repositoryUrl: String, plugin: SitePlugin) = runBusy {
        installNow(repositoryUrl, plugin)
    }

    private suspend fun installNow(repositoryUrl: String, plugin: SitePlugin) {
        val label = plugin.name.ifBlank { plugin.internalName }
        val jarUrl = plugin.jarUrl?.takeIf { it.isNotBlank() }
        val dexUrl = plugin.url.takeIf { it.isNotBlank() && jarUrl == null }
        val source = jarUrl ?: dexUrl
            ?: throw IllegalStateException("$label has no file to download.")

        val file = PluginFiles.fileFor(repositoryUrl, plugin.internalName)
        withContext(Dispatchers.IO) { Http.download(source, file) }

        // The jar build is checked against its own hash; the Android build against the
        // hash the repository publishes for that file.
        val expected = (if (jarUrl != null) plugin.jarHash else plugin.fileHash)?.takeIf { it.isNotBlank() }
        if (expected != null) {
            val actual = withContext(Dispatchers.IO) { hashOf(file) }
            if (!actual.equals(expected, ignoreCase = true)) {
                file.delete()
                throw IllegalStateException("Checksum mismatch for ${plugin.name}.")
            }
        }

        val entry = InstalledPlugin(
            internalName = plugin.internalName,
            name = plugin.name.ifBlank { plugin.internalName },
            repositoryUrl = repositoryUrl,
            version = plugin.version,
            relativePath = file.relativeTo(PluginFiles.root).path,
            enabled = true,
        )

        plugins.filter { it.internalName == entry.internalName }.forEach { unloadEntry(it) }
        plugins = plugins.filterNot { it.internalName == entry.internalName } + entry
        save()

        try {
            loadEntry(entry)
            problems = problems - entry.internalName
            status = if (jarUrl == null) {
                "${entry.name} installed and converted from the Android build."
            } else {
                "${entry.name} installed."
            }
        } catch (t: Throwable) {
            problems = problems + (entry.internalName to (t.message ?: t.toString()))
            throw t
        }
    }

    fun removePlugin(entry: InstalledPlugin) {
        unloadEntry(entry)
        File(PluginFiles.root, entry.relativePath).delete()
        plugins = plugins.filterNot { it.internalName == entry.internalName }
        problems = problems - entry.internalName
        save()
        status = "${entry.name} removed."
    }

    fun setEnabled(entry: InstalledPlugin, enabled: Boolean) {
        plugins = plugins.map { if (it.internalName == entry.internalName) it.copy(enabled = enabled) else it }
        save()

        if (enabled) {
            runCatching { loadEntry(entry) }
                .onSuccess {
                    problems = problems - entry.internalName
                    status = "${entry.name} enabled."
                }
                .onFailure { problems = problems + (entry.internalName to (it.message ?: it.toString())) }
        } else {
            unloadEntry(entry)
            problems = problems - entry.internalName
            status = "${entry.name} disabled."
        }
    }

    fun removeRepository(repository: RepositoryInfo) {
        plugins.filter { it.repositoryUrl == repository.url }.forEach { entry ->
            unloadEntry(entry)
            File(PluginFiles.root, entry.relativePath).delete()
        }
        plugins = plugins.filterNot { it.repositoryUrl == repository.url }
        PluginFiles.folderFor(repository.url).deleteRecursively()
        repositories = repositories.filterNot { it.url == repository.url }
        available = available - repository.url
        save()
        status = "${repository.name} removed."
    }

    /** Fetches the manifests and extension lists for the given repositories. */
    private suspend fun refreshLists(urls: List<String>): Int {
        if (urls.isEmpty()) return 0

        var seen = 0
        val lists = available.toMutableMap()
        val known = repositories.toMutableList()

        urls.forEach { url ->
            val manifest = runCatching { fetchManifest(url) }.getOrNull() ?: return@forEach
            val list = runCatching { fetchPlugins(manifest) }.getOrDefault(emptyList())
            lists[url] = list
            seen += list.size

            val index = known.indexOfFirst { it.url == url }
            if (index >= 0) {
                val name = manifest.name.ifBlank { url }
                known[index] = known[index].copy(name = name, description = manifest.description)
            }
        }

        available = lists
        repositories = known
        save()
        return seen
    }

    private suspend fun addCommunity(except: String?): Int {
        val text = withContext(Dispatchers.IO) { Http.text(COMMUNITY_REPOSITORIES) }
        val urls = desktopJson.parseToJsonElement(text).jsonArray.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> element["url"]?.jsonPrimitive?.contentOrNull
                else -> null
            }
        }.map { it.trim().removeSuffix("/") }
            .filterNot { it.isBlank() || it == except || repositories.any { repo -> repo.url == it } }

        // Most of the community list is built for Android only. Those repositories are
        // read once and dropped, otherwise the window fills with cards nobody can use.
        val usable = coroutineScope {
            urls.map { url -> async(Dispatchers.IO) { readIfUsable(url) } }.awaitAll()
        }.filterNotNull()

        if (usable.isNotEmpty()) {
            repositories = repositories + usable
            save()
        }
        return usable.size
    }

    /** The repository, but only when it actually lists something to install. */
    private suspend fun readIfUsable(url: String): RepositoryInfo? {
        val manifest = runCatching { fetchManifest(url) }.getOrNull() ?: return null
        val list = runCatching { fetchPlugins(manifest) }.getOrDefault(emptyList())
        if (list.isEmpty()) return null
        return RepositoryInfo(
            name = manifest.name.ifBlank { url },
            url = url,
            description = manifest.description,
        )
    }

    private suspend fun fetchManifest(url: String): RepoManifest {
        val text = withContext(Dispatchers.IO) { Http.text(url) }
        return desktopJson.decodeFromString(RepoManifest.serializer(), text)
    }

    private suspend fun fetchPlugins(manifest: RepoManifest): List<SitePlugin> {
        return manifest.pluginLists.flatMap { listUrl ->
            val text = withContext(Dispatchers.IO) { Http.text(listUrl) }
            desktopJson.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(SitePlugin.serializer()),
                text
            )
        }
    }

    private fun loadEntry(entry: InstalledPlugin) {
        val file = File(PluginFiles.root, entry.relativePath)
        loaded[entry.relativePath] = PluginLoader.load(file)
    }

    private fun unloadEntry(entry: InstalledPlugin) {
        val plugin = loaded.remove(entry.relativePath) ?: return
        runCatching { plugin.instance.beforeUnload() }
        runCatching { plugin.loader.close() }
    }

    private fun save() {
        PluginFiles.root.mkdirs()
        val state = SavedState(repositories = repositories, plugins = plugins, available = available)
        PluginFiles.stateFile.writeText(desktopJson.encodeToString(SavedState.serializer(), state))
    }

    private fun readState(): SavedState = runCatching {
        if (!PluginFiles.stateFile.isFile) return@runCatching SavedState()
        desktopJson.decodeFromString(SavedState.serializer(), PluginFiles.stateFile.readText())
    }.getOrDefault(SavedState())

    private fun hashOf(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return "sha256-" + digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun runBusy(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        try {
            block()
        } catch (t: Throwable) {
            status = t.message ?: t.toString()
        } finally {
            busy = false
        }
    }
}
