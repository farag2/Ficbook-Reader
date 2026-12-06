package dev.ficreader

import android.annotation.SuppressLint
import android.app.Application
import android.webkit.CookieManager
import dev.ficreader.data.FicbookRepository
import dev.ficreader.data.Http
import dev.ficreader.data.Store
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** The simplest DI: one instance of each dependency per process. */
@SuppressLint("StaticFieldLeak") // holds only the Application, which lives as long as the process
object Graph {
    lateinit var repo: FicbookRepository
        private set
    lateinit var store: Store
        private set
    lateinit var pdf: dev.ficreader.data.PdfExporter
        private set

    /** Incremented after a login or a passed check: screens showing an error reload. */
    val session = MutableStateFlow(0)

    /** Volume key presses for paging in the reader (+1 down, -1 up). */
    val volumeKeys = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    @Volatile var volumeKeysActive = false

    /** The ficbook.net/readfic/… link the app was opened with (cleared after navigation). */
    val deepLink = MutableStateFlow<String?>(null)

    fun init(app: Application) {
        // WebView and cookies are initialised on the main thread, before the first network requests.
        CookieManager.getInstance().setAcceptCookie(true)
        store = Store(app)
        repo = FicbookRepository(Http(app))
        pdf = dev.ficreader.data.PdfExporter(app, repo, session)
    }
}

class FicReaderApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
