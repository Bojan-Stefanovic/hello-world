package com.aodvreme

import android.app.Application

class AodApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        AodService.createChannel(this)
    }
}
