package com.custom.doomsdaycloner

import android.app.Application
import android.content.Context
import android.util.Log
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.app.configuration.ClientConfiguration

class DoomsdayClonerApp : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        try {
            BlackBoxCore.get().doAttachBaseContext(base, object : ClientConfiguration() {
                override fun getHostPackageName(): String = base.packageName
                override fun isHideRoot(): Boolean = true
                override fun isEnableDaemonService(): Boolean = true
            })
        } catch (t: Throwable) {
            // Do not continue into doCreate() on top of a broken engine: surface the
            // failure in the UI instead of leaving a vague "nothing happens" start-up.
            fail("BlackBox engine failed to initialize", t)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (initFailure != null) return
        try {
            BlackBoxCore.get().doCreate()
        } catch (t: Throwable) {
            fail("BlackBox engine failed to start", t)
        }
    }

    private fun fail(what: String, t: Throwable) {
        initFailure = "$what.\n\n${t.javaClass.simpleName}: ${t.message ?: "no message"}"
        Log.e(TAG, what, t)
    }

    companion object {
        const val TAG = "DoomsdayCloner"

        /** Null when the virtual engine initialised cleanly; otherwise shown by MainActivity. */
        @Volatile
        var initFailure: String? = null
            private set
    }
}
