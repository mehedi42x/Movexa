package com.movexa.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.movexa.app.data.Downloads
import com.movexa.app.data.Http
import com.movexa.app.data.NetworkClient
import com.movexa.app.data.Store
import com.movexa.app.ui.AppState
import com.movexa.app.ui.NovaApp
import com.movexa.app.ui.PlayerSession

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        NetworkClient.init(this)
        Http.init(this)
        Downloads.init(this)
        enableEdgeToEdge()
        val state = AppState(applicationContext)
        setContent { NovaApp(state) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Keep watching in a floating window when leaving the app mid-playback.
        if (PlayerSession.isPlaying) {
            PlayerSession.activity = this
            PlayerSession.enterPip()
        }
    }
}
