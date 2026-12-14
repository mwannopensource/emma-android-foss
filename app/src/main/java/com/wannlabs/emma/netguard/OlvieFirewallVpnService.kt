package com.wannlabs.emma.netguard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import com.wannlabs.emma.R
import com.wannlabs.emma.core.EmmaApp
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Official Android [VpnService] powering Olvie NetGuard's two active local firewall modes:
 * - [NetGuardMode.DNS_WATCH_BLOCK]: Routes ONLY local DNS (`10.111.222.2/32`) through our TUN so
 *   all TCP/HTTPS/QUIC traffic runs at 100% native wire speed while every DNS lookup is inspected,
 *   attributed to its caller app on Android 10+, and blocked with NXDOMAIN when matching rules.
 * - [NetGuardMode.STRICT_BLACKHOLE]: Routes ONLY blocked packages (`addAllowedApplication` + `0.0.0.0/0` + `::/0`)
 *   into a kernel packet-drop TUN, severing TCP/UDP/QUIC/hardcoded IPs with zero overhead on allowed apps.
 *
 * NOTE: Because Android permits only one active VpnService at a time, this service is never started
 * automatically when Tailscale is active; users choose between Tailscale Coexist mode and VPN modes.
 */
class OlvieFirewallVpnService : VpnService() {

    private val running = AtomicBoolean(false)
    private var tunInterface: ParcelFileDescriptor? = null
    private var workerThread: Thread? = null
    private val forwardPool = Executors.newFixedThreadPool(6)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFirewall()
                return START_NOT_STICKY
            }
            ACTION_RELOAD, ACTION_START, null -> {
                val cfg = EmmaApp.containerOf(this).storage.getNetGuardConfig()
                if (cfg.mode == NetGuardMode.TAILSCALE_COEXIST) {
                    stopFirewall()
                    return START_NOT_STICKY
                }
                startOrRestartFirewall(cfg)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        stopFirewall()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopFirewall()
        runCatching { forwardPool.shutdownNow() }
        super.onDestroy()
    }

    private fun startOrRestartFirewall(config: NetGuardConfig) {
        stopTunnelOnly()
        ensureChannel()
        startForeground(NOTIF_ID, buildNotification(config))

        val builder = Builder()
            .setSession("Olvie NetGuard (${config.mode.shortLabel})")
            .setMtu(1500)

        val pfd = when (config.mode) {
            NetGuardMode.DNS_WATCH_BLOCK -> {
                builder
                    .addAddress(VPN_LOCAL_IP, 32)
                    .addDnsServer(VPN_DNS_IP)
                    .addRoute(VPN_DNS_IP, 32)
                // Keep our own process out of any DNS recursion loop
                runCatching { builder.addDisallowedApplication(packageName) }
                builder.establish()
            }
            NetGuardMode.STRICT_BLACKHOLE -> {
                builder
                    .addAddress(VPN_LOCAL_IP, 32)
                    .addRoute("0.0.0.0", 0)
                    .addAddress("fd00:111:222::1", 128)
                    .addRoute("::", 0)
                val blocked = config.blockedPackages.filterNot { it == packageName }
                if (blocked.isEmpty()) {
                    // Add a dummy self-excluded tunnel? Better: stop cleanly if no apps are blocked
                    stopFirewall()
                    return
                }
                blocked.forEach { pkg ->
                    runCatching { builder.addAllowedApplication(pkg) }
                }
                builder.establish()
            }
            NetGuardMode.TAILSCALE_COEXIST -> null
        }

        if (pfd == null) {
            stopFirewall()
            return
        }

        tunInterface = pfd
        running.set(true)
        NetGuardRuntimeBus.setVpnRunningMode(config.mode)

        workerThread = Thread({
            if (config.mode == NetGuardMode.DNS_WATCH_BLOCK) {
                runDnsWatchLoop(pfd)
            } else {
                runBlackholeDropLoop(pfd)
            }
        }, "OlvieNetGuardTun").apply {
            isDaemon = true
            start()
        }
    }

    private fun runDnsWatchLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val writeLock = Any()
        val buf = ByteArray(4096)
        val storage = EmmaApp.containerOf(this).storage
        val cm = getSystemService(ConnectivityManager::class.java)

        while (running.get()) {
            val len = runCatching { input.read(buf) }.getOrDefault(-1)
            if (len <= 0) {
                if (!running.get()) break
                continue
            }
            val parsed = DnsPacketCodec.parseIpv4UdpDnsQuery(buf, len) ?: continue
            val cfg = storage.getNetGuardConfig()
            val (callerPkg, callerLabel) = resolveOwnerApp(cm, parsed)
            val decision = NetGuardPolicy.evaluateDnsQuery(parsed.domain, callerPkg, cfg)

            NetGuardRuntimeBus.emit(
                packageName = callerPkg,
                appName = callerLabel,
                target = parsed.domain,
                detail = if (decision.blocked) decision.reason else "DNS A/AAAA -> ${cfg.upstreamDns}",
                bytesDelta = len.toLong(),
                blocked = decision.blocked,
                source = NetGuardEventSource.DNS
            )

            if (decision.blocked) {
                val nxPayload = DnsPacketCodec.buildNxDomainDnsPayload(parsed.dnsPayload)
                val respPkt = DnsPacketCodec.buildIpv4UdpPacket(
                    srcIp = parsed.dstIp,
                    dstIp = parsed.srcIp,
                    srcPort = parsed.dstPort,
                    dstPort = parsed.srcPort,
                    udpPayload = nxPayload
                )
                synchronized(writeLock) {
                    runCatching { output.write(respPkt) }
                }
            } else {
                val upstream = cfg.upstreamDns.trim().ifBlank { "9.9.9.9" }
                forwardPool.execute {
                    forwardDnsToUpstream(parsed, upstream, output, writeLock)
                }
            }
        }
    }

    private fun forwardDnsToUpstream(
        query: ParsedDnsQuery,
        upstreamHost: String,
        output: FileOutputStream,
        writeLock: Any
    ) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            if (!protect(socket)) return
            socket.soTimeout = 3_500
            val upstreamAddr = InetAddress.getByName(upstreamHost)
            val req = DatagramPacket(query.dnsPayload, query.dnsPayload.size, upstreamAddr, 53)
            socket.send(req)

            val respBuf = ByteArray(2048)
            val resp = DatagramPacket(respBuf, respBuf.size)
            socket.receive(resp)
            val dnsBytes = respBuf.copyOfRange(0, resp.length)
            val ipPacket = DnsPacketCodec.buildIpv4UdpPacket(
                srcIp = query.dstIp,
                dstIp = query.srcIp,
                srcPort = query.dstPort,
                dstPort = query.srcPort,
                udpPayload = dnsBytes
            )
            synchronized(writeLock) {
                runCatching { output.write(ipPacket) }
            }
        } catch (_: Throwable) {
            // Upstream timeout — client retries cleanly
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun runBlackholeDropLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val buf = ByteArray(2048)
        var lastEmitMs = 0L
        while (running.get()) {
            val len = runCatching { input.read(buf) }.getOrDefault(-1)
            if (len <= 0) {
                if (!running.get()) break
                continue
            }
            val now = System.currentTimeMillis()
            if (now - lastEmitMs > 1_200L) {
                lastEmitMs = now
                NetGuardRuntimeBus.emit(
                    packageName = "blocked.apps",
                    appName = "Blocked App",
                    target = "Packet dropped (Strict Blackhole)",
                    detail = "Blocked at kernel VPN tunnel",
                    bytesDelta = len.toLong(),
                    blocked = true,
                    source = NetGuardEventSource.DNS
                )
            }
        }
    }

    private fun resolveOwnerApp(cm: ConnectivityManager?, query: ParsedDnsQuery): Pair<String, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cm != null) {
            val uid = runCatching {
                cm.getConnectionOwnerUid(
                    OsConstants.IPPROTO_UDP,
                    InetSocketAddress(query.srcAddress, query.srcPort),
                    InetSocketAddress(query.dstAddress, query.dstPort)
                )
            }.getOrDefault(-1)
            if (uid > 10_000) {
                val pkg = packageManager.getPackagesForUid(uid)?.firstOrNull()
                if (!pkg.isNullOrBlank()) {
                    val label = runCatching {
                        val ai = packageManager.getApplicationInfo(pkg, 0)
                        packageManager.getApplicationLabel(ai).toString()
                    }.getOrDefault(pkg)
                    return pkg to label
                }
            }
        }
        return "android.dns" to "System DNS Resolver"
    }

    private fun stopTunnelOnly() {
        running.set(false)
        runCatching { tunInterface?.close() }
        tunInterface = null
        runCatching { workerThread?.interrupt() }
        workerThread = null
    }

    private fun stopFirewall() {
        stopTunnelOnly()
        NetGuardRuntimeBus.setVpnRunningMode(null)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Olvie NetGuard Firewall",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active local DNS & per-app firewall status"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(config: NetGuardConfig): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, OlvieNetGuardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, OlvieFirewallVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_emma_tile)
            .setContentTitle("Olvie NetGuard · ${config.mode.shortLabel}")
            .setContentText("${config.blockedPackages.size} blocked apps · ${config.blockedDomains.size} custom domain rules")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, "Stop", stopIntent).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "olvie_netguard_vpn"
        private const val NOTIF_ID = 4920
        const val VPN_LOCAL_IP = "10.111.222.1"
        const val VPN_DNS_IP = "10.111.222.2"

        const val ACTION_START = "com.wannlabs.emma.netguard.START"
        const val ACTION_RELOAD = "com.wannlabs.emma.netguard.RELOAD"
        const val ACTION_STOP = "com.wannlabs.emma.netguard.STOP"

        fun start(context: Context) {
            val intent = Intent(context, OlvieFirewallVpnService::class.java).setAction(ACTION_START)
            runCatching { context.startForegroundService(intent) }
        }

        fun reload(context: Context) {
            if (NetGuardRuntimeBus.vpnRunningMode.value != null) {
                val intent = Intent(context, OlvieFirewallVpnService::class.java).setAction(ACTION_RELOAD)
                runCatching { context.startForegroundService(intent) }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, OlvieFirewallVpnService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
