package com.rcst20.currentmusic.engine

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun CtBiliQrImage(content: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(null, content) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val size = 320
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                    val pixels = IntArray(size * size) { i ->
                        if (matrix[i % size, i / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                    }
                    setPixels(pixels, 0, size, 0, 0, size, size)
                }
            }.getOrNull()
        }
    }
    Box(
        modifier.size(216.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), "哔哩哔哩登录二维码", Modifier.fillMaxSize())
        } else {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(size = 26.dp) }
        }
    }
}

@Composable
internal fun CtBiliAccountSheet(
    tv: OpenCtViewModel,
    onDismiss: () -> Unit,
    onConnected: (() -> Unit)? = null
) {
    val state by tv.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var qrSession by remember { mutableStateOf<CtBiliQrSession?>(null) }
    var qrLoading by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf("正在获取 B 站登录二维码…") }
    var qrExpired by remember { mutableStateOf(false) }
    var qrAttempt by remember { mutableIntStateOf(0) }
    var actionBusy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }

    val webLoginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            tv.reloadLocalBiliAccountFromVault()
            feedback = "已绑定本机 B 站账号"
            onConnected?.invoke()
        }
    }

    LaunchedEffect(state.biliLocalConnected, qrAttempt) {
        if (state.biliLocalConnected) {
            qrSession = null
            return@LaunchedEffect
        }
        qrLoading = true
        qrExpired = false
        qrSession = null
        qrStatus = "正在获取 B 站登录二维码…"
        try {
            val session = OpenCtBiliPassportClient.shared.generateQr()
            qrSession = session
            qrLoading = false
            qrStatus = "请使用哔哩哔哩 App 扫码并确认登录"
            while (true) {
                delay(2500)
                when (val poll = OpenCtBiliPassportClient.shared.pollQr(session.qrcodeKey)) {
                    CtBiliQrPollResult.Waiting -> qrStatus = "等待扫码…"
                    CtBiliQrPollResult.Scanned -> qrStatus = "已扫码，请在哔哩哔哩 App 中确认登录"
                    CtBiliQrPollResult.Expired -> {
                        qrExpired = true
                        qrStatus = "二维码已过期，请点击刷新"
                        break
                    }
                    is CtBiliQrPollResult.Confirmed -> {
                        tv.saveLocalBiliAccount(poll.account)
                        feedback = "已绑定本机 B 站账号：${poll.account.nickname}"
                        onConnected?.invoke()
                        break
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            qrLoading = false
            qrExpired = true
            qrStatus = e.message ?: "二维码登录失败，请稍后重试"
        }
    }

    CtModalSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("哔哩哔哩本机直连", style = CtTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "使用本机网络与自己的 B 站账号播放已获授权的番剧；搜索、分集和弹幕继续通过原有影视接口。",
                    style = CtTheme.typography.bodySmall,
                    color = CtTheme.colorScheme.onSurfaceVariant
                )
            }

            CtSurfaceCard {
                Text(
                    "隐私说明：B 站登录凭据仅通过 Android Keystore 加密保存在当前手机，不会上传流声服务器，不参与云同步与备份导出；媒体分轨请求仅携带 Referer，不附带 Cookie。",
                    style = CtTheme.typography.bodySmall,
                    color = CtTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }

            feedback?.let { CtMessage(it) }

            if (state.biliLocalConnected) {
                CtSurfaceCard(elevated = true) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painterResource(R.drawable.ic_user), null, Modifier.size(22.dp), tint = CtTheme.colorScheme.primary)
                            Text(
                                state.biliLocalName.ifBlank { "B 站账号" },
                                style = CtTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            CtStatusBadge(
                                state.biliLocalVipLabel.ifBlank { if (state.biliLocalVip) "大会员" else "普通账号" },
                                if (state.biliLocalVip) CtStatusTone.OK else CtStatusTone.NEUTRAL
                            )
                        }
                        Text(
                            "当前播放通道：本机 B 站直连",
                            style = CtTheme.typography.bodySmall,
                            color = CtTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            actionBusy = true; feedback = null
                            scope.launch {
                                try {
                                    val updated = tv.refreshLocalBiliAccount()
                                    feedback = "已刷新：${updated.nickname}（${updated.vipLabel}）"
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { feedback = e.message ?: "刷新失败" }
                                finally { actionBusy = false }
                            }
                        },
                        enabled = !actionBusy,
                        modifier = Modifier.weight(1f),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                    ) { Text(if (actionBusy) "刷新中…" else "刷新状态") }
                    OutlinedButton(
                        onClick = { confirmLogout = true },
                        enabled = !actionBusy,
                        modifier = Modifier.weight(1f),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CtTheme.colorScheme.error)
                    ) { Text("退出本机账号") }
                }
            } else {
                Button(
                    onClick = {
                        if (state.owner > 0) {
                            webLoginLauncher.launch(OpenCtBiliLoginActivity.intent(context, state.owner))
                        }
                    },
                    enabled = state.owner > 0,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_login), null, Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("内置网页登录（单手机推荐）")
                }

                CtSurfaceCard {
                    Column(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("或使用另一台设备扫码登录", style = CtTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        val session = qrSession
                        if (session != null && !qrExpired) {
                            CtBiliQrImage(session.url)
                        } else if (qrLoading) {
                            Box(Modifier.size(216.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(size = 26.dp)
                            }
                        }
                        Text(
                            qrStatus,
                            style = CtTheme.typography.bodySmall,
                            color = CtTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        FilledTonalButton(
                            onClick = { qrAttempt++ },
                            enabled = !qrLoading,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("刷新二维码")
                        }
                    }
                }
            }
        }
    }

    if (confirmLogout) {
        CtConfirm(
            "退出本机 B 站账号？",
            "仅清除保存在本机的 B 站登录凭据，不影响本机观影记录。",
            dismiss = { confirmLogout = false }
        ) {
            tv.clearLocalBiliAccount()
            confirmLogout = false
            feedback = "已清除本机 B 站会话"
        }
    }
}
