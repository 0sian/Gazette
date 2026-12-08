package dev.osianj.gazette

import android.app.Application
import androidx.work.Configuration

class GazetteApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    /** Lets WorkManager initialise on first use rather than only through its startup provider. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.editionScheduler.schedule(container.prefs.editionTime.value)
    }
}
