package com.asd.plume

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.asd.plume.data.createAndroidAppContainer
import com.asd.plume.di.AppContainer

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
