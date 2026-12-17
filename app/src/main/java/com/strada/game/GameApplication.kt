package com.strada.game

import android.app.Application

class GameApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: GameApplication
            private set
    }
}
