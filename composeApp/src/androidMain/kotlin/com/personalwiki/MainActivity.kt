package com.personalwiki

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.personalwiki.data.createAndroidAppContainer
import com.personalwiki.di.AppContainer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = createAndroidAppContainer(applicationContext)
        setContent {
            val remembered: AppContainer = remember { container }
            App(remembered)
        }
    }
}
