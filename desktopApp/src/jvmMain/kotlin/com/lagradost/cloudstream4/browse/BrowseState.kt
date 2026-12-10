package com.lagradost.cloudstream4.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream4.progress.ProgressEntry
import com.lagradost.cloudstream4.progress.WatchProgress

/**
 * Holds what the browse screen shows: the providers currently registered by the
 * loaded extensions, the home rows of the selected one, and search results.
 */
class BrowseState {
    var providers by mutableStateOf<List<MainAPI>>(emptyList())
        private set

    var selected by mutableStateOf<MainAPI?>(null)
        private set

    var home by mutableStateOf<List<HomePageList>>(emptyList())
        private set

    /** The provider's own section that is showing, when it offers more than one. */
    var section by mutableStateOf<MainPageData?>(null)
        private set

    /** Sections come from the provider, so a genre or a year list is the site's own. */
    val sections: List<MainPageData>
        get() = selected?.mainPage.orEmpty()

    var results by mutableStateOf<List<SearchResponse>?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Titles with a saved place, most recently watched first. */
    var continueWatching by mutableStateOf<List<ProgressEntry>>(emptyList())
        private set

    fun refreshContinue() {
        continueWatching = WatchProgress.all()
    }

    /** Called after extensions changed, since providers only exist while one is loaded. */
    fun reloadProviders() {
        providers = APIHolder.allProviders.toList().sortedBy { it.name.lowercase() }
        val previous = selected
        selected = providers.firstOrNull { it.name == previous?.name } ?: providers.firstOrNull()
        home = emptyList()
        results = null
        error = if (providers.isEmpty()) "No provider yet. Open Extensions and install one that has a PC build." else null
    }

    fun select(provider: MainAPI) {
        if (selected?.name == provider.name) return
        selected = provider
        home = emptyList()
        results = null
        error = null
    }

    fun clearSearch() {
        results = null
    }

    suspend fun loadHome() {
        val provider = selected ?: return
        val page = provider.mainPage.firstOrNull() ?: return
        loadPage(provider, page)
    }

    suspend fun loadSection(page: MainPageData) {
        val provider = selected ?: return
        loadPage(provider, page)
    }

    private suspend fun loadPage(provider: MainAPI, page: MainPageData) {
        section = page
        loading = true
        error = null
        results = null
        try {
            val response = provider.getMainPage(
                0,
                MainPageRequest(page.name, page.data, page.horizontalImages)
            )
            home = response?.items.orEmpty()
            if (home.isEmpty()) error = "${provider.name} has nothing in ${page.name}."
        } catch (t: Throwable) {
            error = "${provider.name}: ${t.message ?: t::class.simpleName}"
        } finally {
            loading = false
        }
    }

    /** One query against every provider that is installed, for when the right one is unknown. */
    suspend fun searchAll(text: String) {
        if (providers.isEmpty()) {
            error = "No provider yet. Open Extensions and install one that has a PC build."
            return
        }

        loading = true
        error = null
        home = emptyList()

        val found = mutableListOf<SearchResponse>()
        for (provider in providers) {
            runCatching { provider.search(text, 1)?.items?.let { found += it } }
        }

        results = found
        loading = false
        if (found.isEmpty()) error = "Nothing found in ${providers.size} providers."
    }

    suspend fun search(text: String) {
        val provider = selected ?: return

        loading = true
        error = null
        home = emptyList()
        try {
            // The paginated call also covers providers that only implement plain search.
            results = provider.search(text, 1)?.items.orEmpty()
        } catch (t: Throwable) {
            error = "${provider.name}: ${t.message ?: t::class.simpleName}"
        } finally {
            loading = false
        }
    }
}
