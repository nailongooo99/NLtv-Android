@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.rcst20.currentmusic.engine

import android.app.DownloadManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** No dismiss/navigation path while a required update is outstanding. */
@Composable
internal fun CtVersionGatePage(updater: CtVersionUpdate, gate: CtVersionGate) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val required = gate as? CtVersionGate.Required
    val target = required?.remote
    var offer by remember(target) { mutableStateOf<CtUpdateOffer?>(null) }
    var loading by remember(target) { mutableStateOf(false) }
    var error by remember(target) { mutableStateOf<String?>(null) }
    var download by remember(target) { mutableStateOf(target?.let(updater::savedDownload)) }
    var busy by remember(target) { mutableStateOf(false) }
    var installPermitted by remember { mutableStateOf(updater.canInstall()) }

    fun launchInstaller(job: CtUpdateDownload, chooser: Boolean) {
        try {
            context.startActivity(updater.openIntent(job, chooser))
            error = "已请求打开安装包；如果系统未出现安装界面，请使用下方按钮或下载目录。"
        } catch (_: Exception) {
            error = "系统未能打开安装包，请尝试其他方式或在下载目录中手动打开。"
        }
    }
    fun manuallyOpen(chooser: Boolean) {
        val job = download ?: return
        busy = true
        scope.launch {
            try {
                val checked = updater.verify(updater.inspect(job))
                if (download?.id != job.id) return@launch
                download = checked
                if (checked.verified) {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        updater.markAutoAttempt(checked.id)
                        launchInstaller(checked, chooser)
                    }
                } else error = checked.error
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "无法读取安装包，请重新下载" }
            finally { busy = false }
        }
    }
    LaunchedEffect(download?.id, lifecycle) {
        val initial = download ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                installPermitted = updater.canInstall()
                try {
                    if (!busy) {
                        var current = updater.inspect(initial)
                        val existing = download
                        if (current.status == DownloadManager.STATUS_SUCCESSFUL) {
                            current = if (!updater.present(current)) current.copy(status = DownloadManager.STATUS_FAILED, error = "安装包已移除或无法访问，请重新下载")
                            else if (existing != null && existing.id == current.id && (existing.verified || existing.error != null))
                                current.copy(verified = existing.verified, error = existing.error)
                            else updater.verify(current)
                        }
                        download = current
                        if (current.status == DownloadManager.STATUS_SUCCESSFUL && current.verified &&
                            installPermitted && !updater.autoAttempted(current.id)) {
                            updater.markAutoAttempt(current.id)
                            launchInstaller(current, false)
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "系统下载状态读取失败，请检查下载目录或重新下载。" }
                delay(1000)
            }
        }
    }

    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = CtTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.Start) {
            Text("NLtv", style = CtTheme.typography.headlineMedium)
            when (gate) {
                CtVersionGate.Checking -> {
                    Text("正在检测版本", style = CtTheme.typography.titleLarge)
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is CtVersionGate.Unavailable -> {
                    Text("无法检查版本", style = CtTheme.typography.titleLarge)
                    Text(gate.message)
                    Button(onClick = updater::checkNow) { Text("重新检测") }
                }
                is CtVersionGate.Required -> {
                    Text("需要更新后继续使用", style = CtTheme.typography.headlineSmall)
                    Text("当前版本 ${updater.localVersion} · 云端版本 ${gate.remote}", style = CtTheme.typography.bodyMedium)
                    gate.warning?.let { Text(it, color = CtTheme.colorScheme.error) }
                    Button(onClick = {
                        loading = true; error = null; offer = null
                        scope.launch {
                            try { offer = updater.loadOffer() }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = "无法读取更新信息：${e.message.orEmpty()}" }
                            finally { loading = false }
                        }
                    }, enabled = !loading) { Text(if (loading) "读取更新信息中…" else "在线立即更新") }
                    TextButton(onClick = updater::checkNow) { Text("重新检测版本") }
                    offer?.let { info ->
                        Text("新版本更新内容", style = CtTheme.typography.titleLarge)
                        SelectionContainer { Text(info.notes) }
                        Text("选择下载渠道", style = CtTheme.typography.titleMedium)
                        info.channels.forEach { channel ->
                            val active = download?.status?.let { it in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED) } == true
                            OutlinedButton(onClick = {
                                try { download = updater.enqueue(gate.remote, channel); error = null }
                                catch (e: Exception) { error = e.message ?: "无法创建下载任务" }
                            }, enabled = !busy && !active, modifier = Modifier.fillMaxWidth()) { Text(channel.name) }
                        }
                    }
                    download?.let { job ->
                        CtSurfaceCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("安装包", style = CtTheme.typography.titleMedium)
                                when (job.status) {
                                    DownloadManager.STATUS_SUCCESSFUL -> {
                                        Text(if (job.verified) "已下载并通过校验" else job.error ?: "正在验证安装包…")
                                        SelectionContainer { Text(updater.location(job), style = CtTheme.typography.bodySmall) }
                                        if (job.verified) {
                                            if (!installPermitted) {
                                                Text("请允许 NLtv 安装未知来源应用，然后返回本页。")
                                                Button(onClick = {
                                                    try { context.startActivity(updater.settingsIntent()) }
                                                    catch (_: Exception) { error = "请在系统设置中为 NLtv 手动允许安装应用。" }
                                                }) { Text("前往系统设置") }
                                            }
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { manuallyOpen(false) }, enabled = !busy) { Text("立即打开") }
                                                OutlinedButton(onClick = { manuallyOpen(true) }, enabled = !busy) { Text("采用其他方式打开") }
                                            }
                                        }
                                    }
                                    DownloadManager.STATUS_FAILED -> Text(job.error ?: "下载失败（系统错误 ${job.reason}），请选择渠道重试。", color = CtTheme.colorScheme.error)
                                    else -> {
                                        Text(if (job.status == DownloadManager.STATUS_PAUSED) "下载暂停，等待系统网络或存储条件" else "正在下载…")
                                        if (job.total > 0) androidx.compose.material3.LinearProgressIndicator(progress = { (job.bytes.toDouble() / job.total).toFloat().coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth())
                                        else androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                                        Text("${job.bytes / 1024 / 1024} MB" + if (job.total > 0) " / ${job.total / 1024 / 1024} MB" else "")
                                        TextButton(onClick = {
                                            try { updater.cancel(job); download = null; error = null }
                                            catch (_: Exception) { error = "无法取消下载，请在系统下载管理中操作。" }
                                        }) { Text("取消下载") }
                                    }
                                }
                            }
                        }
                    }
                    error?.let { Text(it, color = CtTheme.colorScheme.onSurfaceVariant) }
                }
                CtVersionGate.Current -> Unit
            }
        }
    }
}
