package dev.harshpanchal.hlsplayer

import android.app.Application

class HlsPlayerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer()
    }
}
