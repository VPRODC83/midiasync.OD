package app.midiasync.od

import android.app.Application
import app.midiasync.od.work.Notifications

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
