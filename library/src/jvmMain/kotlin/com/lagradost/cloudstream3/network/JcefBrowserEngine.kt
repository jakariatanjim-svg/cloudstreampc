package com.lagradost.cloudstream3.network

import com.lagradost.cloudstream3.mvvm.logError
import java.awt.Frame
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.JFrame
import javax.swing.SwingUtilities
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.callback.CefCookieVisitor
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import org.cef.network.CefRequest

/**
 * A real Chromium, the same idea as the WebView the Android app uses, brought in through
 * JCEF. It exists for the sites that answer a plain request with a challenge, so a page
 * is loaded in a browser, its cookies are harvestable, and the requests it makes are
 * visible.
 *
 * The browser window sits off screen: nothing is shown to the user, the page only has to
 * run its own scripts.
 */
internal object JcefBrowserEngine {
    /** One request the page made while it was open. */
    data class Seen(val url: String, val method: String)

    class Session internal constructor(
        internal val browser: CefBrowser,
        internal val frame: Frame,
        internal val seen: MutableList<Seen>,
    )

    private val lock = Any()
    private var client: CefClient? = null
    private var failing = false

    /** JCEF is optional: a build without it simply cannot open challenge pages. */
    val available: Boolean
        get() = runCatching { Class.forName("me.friwi.jcefmaven.CefAppBuilder") }.isSuccess

    fun open(url: String, userAgent: String?): Session? {
        if (!available) return null

        val ready = ensureClient() ?: return null
        val seen = CopyOnWriteArrayList<Seen>()

        return runCatching {
            var session: Session? = null
            onEdt {
                val frame = JFrame("cloudstream").apply {
                    isUndecorated = true
                    // Far off any screen: the page runs, but nobody sees it.
                    setLocation(-4000, -4000)
                    setSize(1280, 800)
                    defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
                }

                ready.addRequestHandler(object : CefRequestHandlerAdapter() {
                    override fun getResourceRequestHandler(
                        browser: CefBrowser?,
                        frame: org.cef.browser.CefFrame?,
                        request: CefRequest?,
                        isNavigation: Boolean,
                        isDownload: Boolean,
                        requestInitiator: String?,
                        disableDefaultHandling: BoolRef?,
                    ): CefResourceRequestHandler? = object : CefResourceRequestHandlerAdapter() {
                        override fun onBeforeResourceLoad(
                            browser: CefBrowser?,
                            frame: org.cef.browser.CefFrame?,
                            request: CefRequest?,
                        ): Boolean {
                            request?.url?.let { seen.add(Seen(it, request.method ?: "GET")) }
                            return false
                        }
                    }
                })

                val browser = ready.createBrowser(url, false, false)
                val component = browser.uiComponent
                frame.add(component)
                frame.isVisible = true
                session = Session(browser, frame, seen)
            }
            session
        }.onFailure { logError(it) }.getOrNull()
    }

    fun snapshot(session: Session): List<Seen> = session.seen.toList()

    /** Every cookie the browser holds, which is how a cleared challenge is carried over. */
    fun cookies(): Map<String, String> {
        val manager = runCatching { CefCookieManager.getGlobalManager() }.getOrNull() ?: return emptyMap()
        val jar = ConcurrentHashMap<String, String>()
        val done = CountDownLatch(1)

        val started = runCatching {
            manager.visitAllCookies(object : CefCookieVisitor {
                override fun visit(cookie: CefCookie?, count: Int, total: Int, delete: BoolRef?): Boolean {
                    val name = cookie?.name
                    val value = cookie?.value
                    if (name != null && value != null) jar[name] = value
                    if (count + 1 >= total) done.countDown()
                    return true
                }
            })
        }.getOrDefault(false)

        if (!started) return emptyMap()
        done.await(2, TimeUnit.SECONDS)
        return jar
    }

    fun close(session: Session) {
        runCatching {
            onEdt {
                session.browser.stopLoad()
                session.browser.close(true)
                session.frame.isVisible = false
                session.frame.dispose()
            }
        }.onFailure { logError(it) }
    }

    private fun ensureClient(): CefClient? {
        synchronized(lock) {
            client?.let { return it }
            if (failing) return null

            val built = runCatching {
                val builder = CefAppBuilder()
                builder.setInstallDir(installDir())
                builder.setAppHandler(object : MavenCefAppHandlerAdapter() { })
                builder.cefSettings.windowless_rendering_enabled = false
                builder.addJcefArgs("--disable-gpu", "--disable-gpu-compositing", "--autoplay-policy=no-user-gesture-required")

                val app = builder.build()
                app.createClient()
            }.onFailure { logError(it) }.getOrNull()

            if (built == null) failing = true
            client = built
            return built
        }
    }

    /** Natives unpack here on first use, next to the data the app already owns. */
    private fun installDir(): File {
        val base = System.getProperty("cloudstream.dataDir")?.let { File(it) }
            ?: File(System.getProperty("user.home"), ".cloudstream")
        return File(base, "jcef")
    }

    private fun onEdt(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeAndWait(block)
    }
}
