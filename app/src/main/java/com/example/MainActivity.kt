package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firebase.configureAppCheck
import com.example.ui.HindiDubApp
import com.example.ui.theme.HindiDubTheme
import com.example.viewmodel.DubbingViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before Compose UI or ViewModels.
        configureAppCheck(this, intent)

        // STEP 2: Enable dark edge-to-edge system bars and render Compose UI.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            HindiDubTheme {
                val dubbingViewModel: DubbingViewModel = viewModel()
                HindiDubApp(viewModel = dubbingViewModel)
            }
        }
    }
}
