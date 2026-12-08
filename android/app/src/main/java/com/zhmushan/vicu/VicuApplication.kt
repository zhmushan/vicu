package com.zhmushan.vicu

import android.app.Application

class VicuApplication : Application() {
    lateinit var container: VicuAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = VicuAppContainer(this)
    }
}
