package com.rcst20.currentmusic.engine

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.provider.Settings
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class CtPrivacyGrant(val open: Boolean = false, val filterRelaxed: Boolean = false)

/** Runtime-only grants: neither backup files nor preferences can restore authorization. */
internal object CtPrivacySession {
    private val mutable = MutableStateFlow(CtPrivacyGrant())
    val state = mutable.asStateFlow()
    @Volatile private var foreground = false
    fun foreground(value: Boolean) { foreground = value }
    var onPrivateOpen: (() -> Unit)? = null
    var onPrivateClose: (() -> Unit)? = null
    @Volatile var sessionId = 0L
        private set
    fun grantPrivate(): Boolean {
        if (!foreground) return false
        if (mutable.value.open) return true
        if (runCatching { onPrivateOpen?.invoke() }.isFailure) return false
        sessionId++
        mutable.update { it.copy(open = true) }
        return true
    }
    fun relaxFilter() { if (foreground) mutable.update { it.copy(filterRelaxed = true) } }
    fun enableFilter() { mutable.update { it.copy(filterRelaxed = false) } }
    fun closePrivate() {
        val wasOpen = mutable.value.open
        mutable.update { it.copy(open = false) }
        if (wasOpen) {
            sessionId++
            // The persisted recovery marker remains if cleanup cannot complete.
            runCatching { onPrivateClose?.invoke() }
        }
    }
    fun closeAll() {
        val wasOpen = mutable.value.open
        mutable.value = CtPrivacyGrant()
        if (wasOpen) {
            sessionId++
            // The persisted recovery marker remains if cleanup cannot complete.
            runCatching { onPrivateClose?.invoke() }
        }
    }
}

internal object CtPrivacyAuthorization {
    private const val URL = "https://www.nailong.link/nltv/vip.md"
    private const val MAX_BYTES = 512L * 1024
    private val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    /**
     * Generate once per installation using millisecond time and a fresh cryptographic key.
     * Persist before returning so retries, process restarts and both grants use the same ID.
     * The no-backup directory prevents normal Android backup from cloning it to another device.
     */
    @Synchronized
    fun id(context: Context): String {
        val file = android.util.AtomicFile(java.io.File(context.noBackupFilesDir, "nltv_privacy_id_v2"))
        try {
            val saved = file.readFully().toString(Charsets.UTF_8)
            check(CtPrivacyIdentifier.valid(saved)) { "设备授权标识损坏" }
            return saved
        } catch (_: java.io.FileNotFoundException) {
            // First use only; AtomicFile also recovers a prior interrupted write.
        }
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        val generated = CtPrivacyIdentifier.generate(androidId, System.currentTimeMillis())
        val stream = file.startWrite()
        try {
            stream.write(generated.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        check(file.readFully().toString(Charsets.UTF_8) == generated) { "无法保存设备授权标识" }
        return generated
    }

    fun matches(raw: String, id: String): Boolean = CtPrivacyIdentifier.matches(raw, id)

    /** Fail closed on network errors, non-200, oversized responses or missing IDs. */
    suspend fun allowed(id: String): Boolean = suspendCancellableCoroutine { next ->
        if (!CtPrivacyIdentifier.valid(id)) {
            next.resume(false); return@suspendCancellableCoroutine
        }
        val request = Request.Builder().url(URL).header("Accept", "text/plain, text/markdown")
            .header("Cache-Control", "no-cache, no-store").build()
        val call = client.newCall(request)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (it.code != 200) throw IOException("鉴权服务器返回 HTTP ${it.code}")
                        val source = it.body?.source() ?: throw IOException("授权文件为空")
                        if (source.request(MAX_BYTES + 1)) throw IOException("授权文件过大")
                        val result = matches(source.readUtf8(), id)
                        if (next.isActive) next.resume(result)
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }
}

/** Device-local lock. PIN verifier is salted PBKDF2, never stored as clear text. */
internal class CtPrivacyLock(context: Context) {
    private val prefs = context.getSharedPreferences("nltv_privacy_lock", Context.MODE_PRIVATE)
    val mode: String get() = prefs.getString("mode", "").orEmpty()
    val pinLength: Int get() = prefs.getInt("length", 6)
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)
    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 210_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    @Synchronized
    fun setPin(pin: String) {
        require(pin.matches(Regex("[0-9]{4}|[0-9]{6}")))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        check(prefs.edit().putString("mode", "pin").putInt("length", pin.length)
            .putString("salt", encode(salt)).putString("hash", encode(derive(pin, salt)))
            .remove("attempts").remove("blockedUntil").commit()) { "无法保存密码" }
    }
    @Synchronized
    fun setBiometric() {
        check(prefs.edit().putString("mode", "biometric").remove("salt").remove("hash")
            .remove("length").remove("attempts").remove("blockedUntil").commit()) { "无法保存锁定方式" }
    }
    @Synchronized
    fun verify(pin: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < prefs.getLong("blockedUntil", 0)) throw IOException("尝试次数过多，请 30 秒后再试")
        if (mode != "pin" || pin.length != pinLength) return false
        val expected = decode(prefs.getString("hash", "").orEmpty())
        val salt = decode(prefs.getString("salt", "").orEmpty())
        if (expected.size != 32 || salt.size != 16) throw IOException("锁定数据损坏")
        val ok = MessageDigest.isEqual(expected, derive(pin, salt))
        val failures = if (ok) 0 else prefs.getInt("attempts", 0) + 1
        val editor = prefs.edit().putInt("attempts", if (failures >= 5) 0 else failures)
        if (failures >= 5) editor.putLong("blockedUntil", now + 30_000) else editor.remove("blockedUntil")
        check(editor.commit()) { "无法保存验证状态" }
        return ok
    }
}

private const val CT_BIOMETRIC = BiometricManager.Authenticators.BIOMETRIC_WEAK

private fun biometricAvailable(context: Context): Boolean =
    context.getSystemService(BiometricManager::class.java)?.canAuthenticate(CT_BIOMETRIC) ==
        BiometricManager.BIOMETRIC_SUCCESS

private suspend fun biometric(context: Context): Boolean = suspendCancellableCoroutine { next ->
    if (!biometricAvailable(context)) {
        next.resumeWithException(IOException("未检测到系统支持且已录入的指纹或面容")); return@suspendCancellableCoroutine
    }
    val executor = context.mainExecutor
    val signal = CancellationSignal()
    next.invokeOnCancellation { signal.cancel() }
    try {
        BiometricPrompt.Builder(context).setTitle("NL隐私空间")
            .setSubtitle("使用设备已录入的生物识别解锁")
            .setAllowedAuthenticators(CT_BIOMETRIC)
            .setNegativeButton("取消", executor) { _, _ -> if (next.isActive) next.resume(false) }
            .build().authenticate(signal, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (next.isActive) next.resume(true)
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (next.isActive) next.resumeWithException(IOException(errString.toString()))
                }
            })
    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
}

/** The remote allowlist is always checked before the local unlock or initial setup. */
@Composable
internal fun CtPrivacyAccessDialog(filterOnly: Boolean = false, changeLock: Boolean = false,
    onDismiss: () -> Unit, onGranted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lock = remember(context) { CtPrivacyLock(context) }
    val id = remember(context) { runCatching { CtPrivacyAuthorization.id(context) }.getOrDefault("") }
    val deniedMessage = if (filterOnly)
        "当前设备未获该按钮控制权限，如需访问，可将下方随机标识符代码发送给奶龙进行授权。"
    else "当前设备未获访问权限，如需访问，可将下方随机标识符代码发送给奶龙进行授权。"
    var stage by remember { mutableStateOf(if (changeLock) "choose" else "checking") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var pin by remember { mutableStateOf("") }
    var repeatPin by remember { mutableStateOf("") }
    var length by remember { mutableIntStateOf(6) }
    val available = remember(context) { biometricAvailable(context) }
    fun runBiometric(setup: Boolean) {
        if (busy) return
        busy = true; error = ""
        scope.launch {
            try {
                if (biometric(context)) {
                    if (setup) withContext(Dispatchers.IO) { lock.setBiometric() }
                    onGranted()
                } else error = "验证已取消，请重新验证"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "生物识别失败" }
            finally { busy = false }
        }
    }
    LaunchedEffect(attempt) {
        if (changeLock) return@LaunchedEffect
        stage = "checking"; error = ""
        try {
            if (id.isBlank()) throw IOException("无法读取设备标识")
            if (!CtPrivacyAuthorization.allowed(id)) {
                stage = "denied"; error = deniedMessage
            } else if (filterOnly) onGranted()
            else {
                stage = when (lock.mode) { "pin" -> "pin"; "biometric" -> "biometric"; "" -> "choose"; else -> "invalid" }
                length = lock.pinLength
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { stage = "denied"; error = "鉴权未通过：${e.message ?: "网络不可用"}。请检查网络后重试。" }
    }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (filterOnly) "内容过滤授权" else if (changeLock) "更改空间锁" else "NL隐私空间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (stage) {
                    "checking" -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("正在检查设备授权…") }
                    "denied" -> {
                        Text(error)
                        if (id.isNotBlank()) {
                            if (error != deniedMessage) Text(deniedMessage)
                            Text(id, style = CtTheme.typography.bodyLarge)
                            OutlinedButton(onClick = {
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText("NLtv 授权标识", id))
                            }) { Text("复制标识符") }
                        }
                    }
                    "choose" -> {
                        Text("选择一种本机锁定方式。指纹、面容由系统提供，未支持的设备可使用数字密码。")
                        if (available) OutlinedButton(onClick = { runBiometric(true) }, enabled = !busy) { Text("指纹 / 面容") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { length = 4; pin = ""; repeatPin = ""; error = ""; stage = "setup" }, enabled = !busy) { Text("4 位密码") }
                            OutlinedButton(onClick = { length = 6; pin = ""; repeatPin = ""; error = ""; stage = "setup" }, enabled = !busy) { Text("6 位密码") }
                        }
                    }
                    "biometric" -> {
                        Text("请使用设备的指纹或面容解锁。")
                        if (!available) Text("当前生物识别不可用，请在系统设置中恢复已录入的识别方式。")
                        Button(onClick = { runBiometric(false) }, enabled = available && !busy) { Text("验证生物识别") }
                    }
                    "pin", "setup" -> {
                        Text(if (stage == "setup") "设置并确认 $length 位数字密码" else "请输入 $length 位数字密码")
                        OutlinedTextField(value = pin, onValueChange = { pin = it.filter { c -> c in '0'..'9' }.take(length) },
                            modifier = Modifier.fillMaxWidth(), label = { Text("密码") }, singleLine = true, enabled = !busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation())
                        if (stage == "setup") OutlinedTextField(value = repeatPin,
                            onValueChange = { repeatPin = it.filter { c -> c in '0'..'9' }.take(length) },
                            modifier = Modifier.fillMaxWidth(), label = { Text("确认密码") }, singleLine = true, enabled = !busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation())
                    }
                    else -> Text("锁定方式无效，无法解锁。")
                }
                if (error.isNotBlank() && stage != "denied") Text(error, color = CtTheme.colorScheme.error)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            when (stage) {
                "denied" -> TextButton(onClick = { attempt++ }) { Text("重新鉴权") }
                "pin", "setup" -> TextButton(enabled = !busy && pin.length == length &&
                    (stage != "setup" || repeatPin.length == length), onClick = {
                    if (stage == "setup" && pin != repeatPin) { error = "两次密码不一致"; return@TextButton }
                    val candidate = pin; val setup = stage == "setup"
                    busy = true; error = ""
                    scope.launch {
                        try {
                            val ok = withContext(Dispatchers.IO) {
                                if (setup) { lock.setPin(candidate); true } else lock.verify(candidate)
                            }
                            if (ok) onGranted() else { pin = ""; error = "密码不正确" }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.message ?: "密码验证失败" }
                        finally { busy = false }
                    }
                }) { Text(if (stage == "setup") "保存并继续" else "解锁") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
