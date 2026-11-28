package com.signora.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.signora.app.ui.SignoraNavHost
import com.signora.app.ui.theme.SignoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SignoraApp).container
        setContent {
            SignoraTheme {
                SignoraNavHost(container)
            }
        }
    }
}
