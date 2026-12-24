package com.rcst20.currentmusic.engine

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

class EngineApplication : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EngineApplication
        val model = ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[OpenCtViewModel::class.java]
        setContent {
            val appearance = remember { EngineAppearance(this) }
            OpenCtScreen(model, appearance)
        }
    }
}
