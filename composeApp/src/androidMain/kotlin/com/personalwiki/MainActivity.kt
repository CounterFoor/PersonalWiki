package com.personalwiki

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.personalwiki.data.createAndroidNoteRepository
import com.personalwiki.di.AppContainer
import com.personalwiki.di.DefaultAppContainer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val repository = createAndroidNoteRepository(applicationContext)
        setContent {
            val container: AppContainer = remember { DefaultAppContainer(repository) }
            App(container)
        }
    }
}
