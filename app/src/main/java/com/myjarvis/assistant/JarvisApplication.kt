package com.myjarvis.assistant

import android.app.Application
import com.myjarvis.assistant.core.ServiceLocator

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
    }
}
