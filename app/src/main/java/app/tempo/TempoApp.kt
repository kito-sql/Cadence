package app.tempo

import android.app.Application
import android.content.Context
import app.tempo.data.SettingsStore
import app.tempo.data.TempoDatabase
import app.tempo.data.TempoRepository
import app.tempo.notify.Alarms
import app.tempo.notify.Notifier

/** Manual dependency container: the app is small enough not to need a DI framework. */
class AppContainer(context: Context) {
    val settings = SettingsStore(context)
    val database = TempoDatabase.build(context)
    val repository = TempoRepository(database, settings)
    val alarms = Alarms(context)
}

class TempoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannels(this)
    }
}
