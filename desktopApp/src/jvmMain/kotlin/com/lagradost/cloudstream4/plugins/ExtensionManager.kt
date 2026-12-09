package com.lagradost.cloudstream4.plugins

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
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

    var status by mutableStateOf<String?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    private val loaded = mutableMapOf<String, LoadedPlugin>()

    fun start() {
        val saved = readState()
        repositories = saved.repositories
        plugins = saved.plugins
        saved.plugins.filter { it.enabled }.forEach { entry ->
            runCatching { loadEntry(entry) }.onFailure { status = "${entry.name}: ${it.message}" }
        }
        if (saved.repositories.isEmpty()) {
            status = "No repository added yet. Try cspr, megarepo or a repository link."
        }
    }

    suspend fun addRepository(input: String) = runBusy {
        val url = Shortcodes.toRepositoryUrl(input)
            ?: throw IllegalArgumentException("That is not a repository link or short code.")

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
        if (list.any { it.internalName.equals("Mega", ignoreCase = true) }) {
            // The Mega repository only exists to hand over the community list,
            // and on the desktop no plugin has to run for that to happen.
            val added = addCommunityRepositories(url)
            status = "Mega handed over $added repositories. It can be removed from the list."
        } else {
            available = available + (url to list)
            status = "${list.size} extensions in ${info.name}."
        }
    }

    suspend fun refreshAll() = runBusy {
        var seen = 0
        val lists = mutableMapOf<String, List<SitePlugin>>()
        repositories.forEach { repository ->
            val list = fetchPlugins(fetchManifest(repository.url))
            lists[repository.url] = list
            seen += list.size
        }
        available = lists
        status = "$seen extensions across ${repositories.size} repositories."
    }

    suspend fun addCommunityRepositories(except: String? = null) = addCommunity(except)

    suspend fun install(repositoryUrl: String, plugin: SitePlugin) = runBusy {
        val file = PluginFiles.fileFor(repositoryUrl, plugin.internalName)
        withContext(Dispatchers.IO) { Http.download(plugin.url, file) }

        plugin.fileHash?.let { expected ->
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

        plugins = plugins.filterNot { it.internalName == entry.internalName } + entry
        save()
        loadEntry(entry)
        status = "${entry.name} installed."
    }

    fun removePlugin(entry: InstalledPlugin) {
        unloadEntry(entry)
        File(PluginFiles.root, entry.relativePath).delete()
        plugins = plugins.filterNot { it.internalName == entry.internalName }
        save()
        status = "${entry.name} removed."
    }

    fun setEnabled(entry: InstalledPlugin, enabled: Boolean) {
        plugins = plugins.map { if (it.internalName == entry.internalName) it.copy(enabled = enabled) else it }
        save()

        if (enabled) {
            runCatching { loadEntry(entry) }.onFailure { status = "${entry.name}: ${it.message}" }
        } else {
            unloadEntry(entry)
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

    private suspend fun addCommunity(except: String?): Int {
        val text = withContext(Dispatchers.IO) { Http.text(COMMUNITY_REPOSITORIES) }
        val urls = desktopJson.parseToJsonElement(text).jsonArray.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> element["url"]?.jsonPrimitive?.contentOrNull
                else -> null
            }
        }.filterNot { it.isBlank() }

        var added = 0
        urls.forEach { raw ->
            val url = raw.trim().removeSuffix("/")
            if (url == except || repositories.any { it.url == url }) return@forEach
            repositories = repositories + RepositoryInfo(name = url, url = url)
            added++
        }
        if (added > 0) save()
        return added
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
        val state = SavedState(repositories = repositories, plugins = plugins)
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
