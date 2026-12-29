package com.rcst20.currentmusic.engine

import android.app.Activity
import android.app.Application
import android.content.Intent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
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
    internal val sourceNetwork by lazy { CtSourceNetwork(this) }
    internal val versionUpdate by lazy { CtVersionUpdate(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var resumed: Activity? = null
    private val handler = Handler(Looper.getMainLooper())
    private var started = 0
    private val lock = Runnable { if (started == 0) CtPrivacySession.closeAll() }

    override fun onCreate() {
        super.onCreate()
        // Recover from force-stop/process death while the privacy grant was open.
        runCatching { OpenCtStore(this, NLTV_PRIVATE_OWNER).finishPrivateSession() }
        CtPrivacySession.onPrivateOpen = { engineModel(this, true).privateOpened() }
        CtPrivacySession.onPrivateClose = { engineModel(this, true).privateClosed() }
        appScope.launch {
            versionUpdate.gate.collect { gate ->
                if (gate !is CtVersionGate.Current) {
                    CtPrivacySession.closeAll()
                    val activity = resumed
                    if (activity != null && activity !is MainActivity && !activity.isFinishing) {
                        activity.startActivity(Intent(activity, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        activity.finish()
                    }
                }
            }
        }
        // Internal navigation (including the dedicated private player) does not lock the app.
        // A genuine trip to the background invalidates both in-memory grants.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (started == 0) versionUpdate.foreground(true)
                started++; CtPrivacySession.foreground(true); handler.removeCallbacks(lock)
            }
            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0) {
                    versionUpdate.foreground(false)
                    CtPrivacySession.foreground(false)
                    if (!activity.isChangingConfigurations) handler.postDelayed(lock, 300)
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) {
                resumed = activity
                if (!versionUpdate.allowed && activity !is MainActivity && !activity.isFinishing) {
                    activity.startActivity(Intent(activity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    activity.finish()
                }
            }
            override fun onActivityPaused(activity: Activity) { if (resumed === activity) resumed = null }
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
            val versionGate by app.versionUpdate.gate.collectAsStateWithLifecycle()
            var authorize by remember { mutableStateOf(false) }
            SideEffect {
                if (privacy.open) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            if (versionGate !is CtVersionGate.Current) {
                LaunchedEffect(versionGate) { authorize = false }
                val dark = appearance.theme == ThemeChoice.DARK ||
                    (appearance.theme == ThemeChoice.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())
                CtTheme(colorScheme = nltvColors(dark, this)) {
                    CtVersionGatePage(app.versionUpdate, versionGate)
                }
                return@setContent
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
                        onGranted = {
                            authorize = false
                            if (app.versionUpdate.allowed) {
                                model.videoStop?.invoke()
                                if (!CtPrivacySession.grantPrivate()) model.message("无法保存隐私空间会话，请检查本机存储")
                            }
                        })
                }
            }
        }
    }
}
