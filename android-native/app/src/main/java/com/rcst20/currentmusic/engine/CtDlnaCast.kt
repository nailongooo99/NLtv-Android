package com.rcst20.currentmusic.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI

internal data class CtCastDevice(val name: String, val network: Network, val peer: InetAddress,
    val control: URI, val service: String) {
    val id get() = "$network/$control"
}

/** SSDP/DLNA AVTransport over the selected local Wi-Fi or Ethernet link, never over a VPN.
 * No global cleartext permission, HTTP proxy, executable plugin or incoming server is needed.
 * The raw LAN HTTP request is pinned to the on-link responder's numeric IPv4 address.
 */
internal class CtDlnaClient(context: Context) {
    private val app = context.applicationContext
    private val cm = requireNotNull(app.getSystemService(ConnectivityManager::class.java))
    private fun networks() = cm.allNetworks.filter { network ->
        val caps = cm.getNetworkCapabilities(network)
        caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
            cm.getLinkProperties(network)?.linkAddresses.orEmpty().any { CtDlnaProtocol.localIpv4(it.address) }
    }
    private fun onLink(network: Network, address: InetAddress): Boolean =
        CtDlnaProtocol.localIpv4(address) && cm.getLinkProperties(network)?.linkAddresses.orEmpty().any {
            CtDlnaProtocol.sameSubnet(it.address, address, it.prefixLength) && it.address != address
        }

    suspend fun scan(): List<CtCastDevice> = withContext(Dispatchers.IO) {
        val links = networks()
        if (links.isEmpty()) throw IOException("请先连接局域网 Wi-Fi 或以太网")
        val lock = runCatching {
            app.getSystemService(WifiManager::class.java)?.createMulticastLock("NLtv-DLNA")?.apply {
                setReferenceCounted(false); acquire()
            }
        }.getOrNull()
        try {
            coroutineScope {
                links.map { link -> async { scanLink(link) } }.awaitAll().flatten()
                    .distinctBy { it.id }.sortedBy { it.name }
            }
        } finally { runCatching { if (lock?.isHeld == true) lock.release() } }
    }

    private suspend fun scanLink(network: Network): List<CtCastDevice> = coroutineScope {
        val locations = linkedMapOf<URI, InetAddress>()
        try {
            DatagramSocket(null).use { socket ->
                network.bindSocket(socket)
                socket.bind(InetSocketAddress(0))
                socket.soTimeout = 400
                val group = InetAddress.getByName("239.255.255.250")
                for (target in listOf("urn:schemas-upnp-org:device:MediaRenderer:1",
                    "urn:schemas-upnp-org:service:AVTransport:1")) {
                    val packet = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $target\r\n\r\n").toByteArray(Charsets.US_ASCII)
                    socket.send(DatagramPacket(packet, packet.size, group, 1900))
                }
                val deadline = SystemClock.elapsedRealtime() + 3_200L
                while (SystemClock.elapsedRealtime() < deadline && locations.size < 32) {
                    ensureActive()
                    val packet = DatagramPacket(ByteArray(8192), 8192)
                    try { socket.receive(packet) } catch (_: java.net.SocketTimeoutException) { continue }
                    if (!onLink(network, packet.address)) continue
                    val location = CtDlnaProtocol.location(String(packet.data, packet.offset, packet.length, Charsets.US_ASCII), packet.address)
                    if (location != null) locations[location] = packet.address
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: IOException) { return@coroutineScope emptyList() }
        val devices = mutableListOf<CtCastDevice>()
        locations.entries.chunked(6).forEach { batch ->
            devices.addAll(batch.map { (uri, peer) -> async {
                try {
                    val xml = request(network, peer, uri, null, null)
                    val desc = CtDlnaProtocol.description(xml, uri, peer)
                    CtCastDevice(desc.name(), network, peer, desc.control(), desc.service())
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            } }.awaitAll().filterNotNull())
        }
        devices
    }

    private fun request(network: Network, peer: InetAddress, uri: URI, action: String?, xml: String?): String {
        // Validate every request again after a Wi-Fi/VPN change; no DNS, redirects or off-link URLBase.
        require(onLink(network, peer) && CtDlnaProtocol.peerUri(uri.toASCIIString(), peer) != null) { "电视已离开当前局域网" }
        val port = if (uri.port == -1) 80 else uri.port
        val path = uri.rawPath.ifBlank { "/" } + (uri.rawQuery?.let { "?$it" } ?: "")
        val body = xml?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        network.socketFactory.createSocket().use { socket ->
            socket.connect(InetSocketAddress(peer, port), 3_000)
            socket.soTimeout = 3_000
            val headers = buildString {
                append(if (action == null) "GET" else "POST").append(" $path HTTP/1.1\r\n")
                append("Host: ${peer.hostAddress}:$port\r\nConnection: close\r\nAccept: text/xml\r\nUser-Agent: NLtv/1.0 UPnP/1.1\r\n")
                if (action != null) append("Content-Type: text/xml; charset=utf-8\r\nSOAPAction: \"$action\"\r\nContent-Length: ${body.size}\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply { write(headers.toByteArray(Charsets.US_ASCII)); write(body); flush() }
            return CtDlnaProtocol.readResponse(socket.getInputStream())
        }
    }
    private fun command(device: CtCastDevice, command: String, args: Map<String, String> = emptyMap()) {
        val response = request(device.network, device.peer, device.control, "${device.service}#$command",
            CtDlnaProtocol.soap(device.service, command, args))
        if (Regex("<(?:[A-Za-z0-9_.-]+:)?Fault(?:\\s|>)", RegexOption.IGNORE_CASE).containsMatchIn(response))
            throw IOException("电视拒绝了投屏指令")
    }

    suspend fun play(device: CtCastDevice, url: String, title: String, position: Long, mime: String): Unit = withContext(Dispatchers.IO) {
        val parsed = url.toHttpUrlOrNull()
        require(parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.fragment == null) { "当前播放地址不支持电视直连" }
        val args = linkedMapOf("CurrentURI" to parsed.toString(), "CurrentURIMetaData" to CtDlnaProtocol.metadata(parsed.toString(), title, mime))
        try {
            try { command(device, "SetAVTransportURI", args) }
            catch (_: IOException) { command(device, "SetAVTransportURI", args + ("CurrentURIMetaData" to "")) }
            command(device, "Play", mapOf("Speed" to "1"))
            // Live devices and some renderers reject Seek: this must not invalidate a successful Play.
            if (position > 0) runCatching { command(device, "Seek", linkedMapOf("Unit" to "REL_TIME", "Target" to CtDlnaProtocol.seekTime(position))) }
        } catch (e: Exception) {
            runCatching { command(device, "Stop") }
            throw e
        }
        Unit
    }
    suspend fun stop(device: CtCastDevice) = withContext(Dispatchers.IO) { command(device, "Stop") }
}

/** Owned by the player page, not by the transient device sheet. */
internal class CtCastState(private val client: CtDlnaClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var operation: Job? = null
    private var closed = false
    var devices by mutableStateOf(emptyList<CtCastDevice>()); private set
    var scanning by mutableStateOf(false); private set
    var connecting by mutableStateOf(false); private set
    var current by mutableStateOf<CtCastDevice?>(null); private set
    var message by mutableStateOf<String?>(null); private set

    fun scan() {
        if (closed || scanning) return
        scanning = true; message = null
        scope.launch {
            try { devices = client.scan() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "扫描失败，请检查 Wi-Fi、局域网权限和电视投屏设置" }
            finally { scanning = false }
        }
    }
    fun play(device: CtCastDevice, url: String, title: String, position: Long, mime: String, onStarted: () -> Unit) {
        if (closed || connecting) return
        connecting = true; message = null
        operation = scope.launch {
            try {
                current?.let { client.stop(it); current = null }
                client.play(device, url, title, position, mime)
                current = device
                if (!closed) { onStarted(); message = "电视已接受投屏指令" }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "投屏失败，电视可能不支持此视频格式或无法访问片源" }
            finally { connecting = false }
        }
    }
    fun stop() {
        val device = current ?: return
        if (closed || connecting) return
        connecting = true
        operation = scope.launch {
            try { client.stop(device); current = null; message = "已停止投屏" }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "停止失败，请在电视上停止播放" }
            finally { connecting = false }
        }
    }
    fun mediaChanged() {
        if (closed) return
        val prior = operation
        scope.launch { prior?.join(); if (!closed) stop() }
    }
    fun close() {
        if (closed) return
        closed = true
        scope.launch {
            operation?.join()
            current?.let { runCatching { client.stop(it) } }
            scope.cancel()
        }
    }
}

@Composable
internal fun CtCastSheet(cast: CtCastState, url: String?, title: String, position: Long, mime: String,
    onStarted: () -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(cast) { cast.scan() }
    CtModalSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp),
            contentPadding = PaddingValues(CtDimens.Page), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("投屏到电视", style = CtTheme.typography.titleLarge)
                Text("将当前播放地址发送给同一局域网内支持 DLNA 的电视，由电视直接播放。", style = CtTheme.typography.bodySmall)
                if (url == null) Text("当前视频暂不支持 DLNA 直连。", color = CtTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = cast::scan, enabled = !cast.scanning && !cast.connecting) { Text("重新扫描") }
                    if (cast.current != null) TextButton(onClick = cast::stop, enabled = !cast.connecting) { Text("停止投屏") }
                }
                cast.current?.let { Text("已连接：${it.name}") }
                if (cast.scanning || cast.connecting) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                cast.message?.let { CtMessage(it) }
            }
            items(cast.devices, key = { it.id }) { device ->
                CtSurfaceCard(onClick = {
                    if (url != null && !cast.connecting) cast.play(device, url, title, position, mime, onStarted)
                }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_tv), null)
                        Text(device.name, Modifier.weight(1f))
                    }
                }
            }
            if (!cast.scanning && cast.devices.isEmpty()) item {
                CtMessage("未发现电视，请确认已开启 DLNA、使用同一个 Wi-Fi，且路由器没有启用 AP 隔离。", retry = cast::scan)
            }
        }
    }
}
