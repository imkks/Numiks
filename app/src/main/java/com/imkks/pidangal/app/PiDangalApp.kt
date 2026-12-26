package com.imkks.pidangal.app

import android.app.Application

class PiDangalApp : Application() {
    val container: AppContainer by lazy { AppContainer(applicationContext) }
}
