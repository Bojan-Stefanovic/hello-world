package com.phoneguard

import android.app.Application
import com.phoneguard.data.AppDatabase
import com.phoneguard.data.Prefs
import com.phoneguard.data.ScanRepository
import com.phoneguard.ioc.IocDatabase
import com.phoneguard.monitor.SensorMonitorService

class AppContainer(app: Application) {
    val db = AppDatabase.create(app)
    val prefs = Prefs(app)
    val ioc = IocDatabase(app)
    val repository = ScanRepository(app, db, ioc, prefs)
}

class PhoneGuardApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SensorMonitorService.createChannels(this)
    }
}
