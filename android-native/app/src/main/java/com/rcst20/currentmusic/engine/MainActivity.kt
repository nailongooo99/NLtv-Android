package com.rcst20.currentmusic.engine

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class EngineApplication : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private val handler = Handler(Looper.getMainLooper())
    private var started = 0
    private val lock = Runnable { if (started == 0) CtPrivacySession.closeAll() }

    override fun onCreate() {
        super.onCreate()
        // Internal navigation (including the dedicated private player) does not lock the app.
        // A genuine trip to the background invalidates both in-memory grants.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                started++; CtPrivacySession.foreground(true); handler.removeCallbacks(lock)
            }
            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0) {
                    CtPrivacySession.foreground(false)
                    if (!activity.isChangingConfigurations) handler.postDelayed(lock, 300)
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}

/** Application-scoped but strictly distinct view models, including for Media3 checkpoints. */
internal fun engineModel(app: EngineApplication, privateSpace: Boolean = false): OpenCtViewModel {
    val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == OpenCtViewModel::class.java)
            return OpenCtViewModel(app, privateSpace) as T
        }
    }
    val provider = ViewModelProvider(app, factory)
    return if (privateSpace) provider["nltv.private", OpenCtViewModel::class.java] else provider[OpenCtViewModel::class.java]
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EngineApplication
        val model = engineModel(app)
        setContent {
            val appearance = remember { EngineAppearance(this) }
            val privacy by CtPrivacySession.state.collectAsStateWithLifecycle()
            var authorize by remember { mutableStateOf(false) }
            SideEffect {
                if (privacy.open) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            key(privacy.open) {
                val active = if (privacy.open) remember { engineModel(app, true) } else model
                OpenCtScreen(active, appearance,
                    onPrivacy = { authorize = true },
                    onExitPrivacy = { CtPrivacySession.closePrivate() })
            }
            if (authorize && !privacy.open) {
                val dark = appearance.theme == ThemeChoice.DARK ||
                    (appearance.theme == ThemeChoice.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())
                CtTheme(colorScheme = nltvColors(dark, this)) {
                    CtPrivacyAccessDialog(onDismiss = { authorize = false },
                        onGranted = { authorize = false; model.videoStop?.invoke(); CtPrivacySession.grantPrivate() })
                }
            }
        }
    }
}
