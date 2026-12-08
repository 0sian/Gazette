package dev.osianj.gazette

import android.app.Application
import androidx.work.Configuration

class GazetteApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    /** WorkManager starts on first use with this configuration; the manifest removes its startup initialiser. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.editionScheduler.schedule(container.prefs.editionTime.value)
    }
}
