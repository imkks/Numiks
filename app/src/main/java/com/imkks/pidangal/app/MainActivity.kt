package com.imkks.pidangal.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.imkks.pidangal.data.PiDatabase
import com.imkks.pidangal.data.PiPrefs
import com.imkks.pidangal.data.PiRepository
import com.imkks.pidangal.feature.PiDangalRoot

/** Manual DI container (plan §3.2): boring, testable, no Hilt. */
class AppContainer(context: android.content.Context) {
    val prefs = PiPrefs(context)
    val repository = PiRepository(PiDatabase.create(context), prefs)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PiDangalApp).container
        setContent { PiDangalRoot(container.repository, container.prefs) }
    }
}
