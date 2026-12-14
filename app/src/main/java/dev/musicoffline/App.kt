package dev.musicoffline

import android.app.Application
import dev.musicoffline.data.Downloader
import dev.musicoffline.data.Library
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    /** Escopo que vive enquanto o processo existir: downloads não morrem ao girar a tela/fechar a activity. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var library: Library
        private set
    lateinit var downloader: Downloader
        private set

    override fun onCreate() {
        super.onCreate()
        library = Library(this)
        downloader = Downloader(this, library, appScope)
        downloader.initialize()
    }
}
