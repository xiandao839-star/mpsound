package com.mpsound.pro

import android.app.Application
import com.mpsound.pro.audio.AudioEngineController

class MPSoundApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AudioEngineController.init(this)
    }
}
