package com.lanmanager.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import com.lanmanager.model.DeviceCategory
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

data class LocalSubnetInfo(
    val localIp: String,
    val subnetPrefix: String,
    val gatewayIp: String?,
    val dnsIp: String?,
    val interfaceName: String
)

object LanScanner {

    fun detectLocalSubnet(context: Context): LocalSubnetInfo? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val network = cm.activeNetwork ?: return null
        val linkProps: LinkProperties = cm.getLinkProperties(network) ?: return null

        val ipv4 = linkProps.linkAddresses
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress }
            ?: return null

        val ipStr = ipv4.hostAddress ?: return null
        val parts = ipStr.split(".")
        if (parts.size != 4) return null
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        val gateway = linkProps.routes
            .mapNotNull { it.gateway as? Inet4Address }
            .firstOrNull { !it.isAnyLocalAddress }
            ?.hostAddress
        val dns = linkProps.dnsServers
            .filterIsInstance<Inet4Address>()
            .firstOrNull()
            ?.hostAddress

        return LocalSubnetInfo(
            localIp = ipStr,
            subnetPrefix = prefix,
            gatewayIp = gateway,
            dnsIp = dns,
            interfaceName = linkProps.interfaceName ?: "wlan0"
        )
    }

    fun getMacVendor(mac: String): String {
        val clean = mac.replace(":", "").replace("-", "").uppercase()
        return when {
            clean.startsWith("000C42") || clean.startsWith("CC2DE0") || clean.startsWith("B869F4") || clean.startsWith("488F5A") -> "MikroTik"
            clean.startsWith("AC84C6") || clean.startsWith("F01898") || clean.startsWith("3C0630") || clean.startsWith("BC926B") || clean.startsWith("701124") -> "Apple"
            clean.startsWith("B827EB") || clean.startsWith("DCA632") || clean.startsWith("E45F01") -> "Raspberry Pi"
            clean.startsWith("001A2B") || clean.startsWith("005056") || clean.startsWith("00000C") -> "Cisco"
            clean.startsWith("F4F5DB") || clean.startsWith("50C7BF") || clean.startsWith("14CC20") || clean.startsWith("30B5C2") -> "TP-Link"
            clean.startsWith("C025E9") || clean.startsWith("288023") || clean.startsWith("00E04C") -> "Realtek / D-Link"
            clean.startsWith("40167E") || clean.startsWith("6045BD") || clean.startsWith("A44CC8") -> "Intel"
            clean.startsWith("THIS-PHONE") -> "هذا الهاتف"
            clean.startsWith("WLAN-ACTIVE") -> "عميل Wi-Fi نشط"
            else -> "جهاز شبكة محلي"
        }
    }

    suspend fun pingHost(ip: String, timeoutMs: Int = 1000): Pair<Boolean, Long?> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val isReachable = runCatching {
            val inet = InetAddress.getByName(ip)
            if (inet.isReachable(timeoutMs)) {
                true
            } else {
                val ports = intArrayOf(80, 443, 8728, 53, 22, 8080)
                ports.any { port ->
                    runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(ip, port), 350)
                            true
                        }
                    }.getOrDefault(false)
                }
            }
        }.getOrDefault(false)
        val latency = if (isReachable) (System.currentTimeMillis() - start).coerceAtLeast(1) else null
        Pair(isReachable, latency)
    }

    private fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int = 180): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        }.getOrDefault(false)

    private fun isHostAlive(ip: String): Boolean {
        val icmp = runCatching { InetAddress.getByName(ip).isReachable(180) }.getOrDefault(false)
        if (icmp) return true
        val commonPorts = intArrayOf(80, 443, 22, 445, 9100, 8080)
        for (port in commonPorts) {
            if (isTcpPortOpen(ip, port, 140)) return true
        }
        return false
    }

    private fun readArpTable(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        runCatching {
            val arpFile = File("/proc/net/arp")
            if (arpFile.exists() && arpFile.canRead()) {
                arpFile.readLines().drop(1).forEach { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    if (cols.size >= 4) {
                        val ip = cols[0]
                        val mac = cols[3].uppercase()
                        if (mac != "00:00:00:00:00:00") {
                            map[ip] = mac
                        }
                    }
                }
            }
        }
        return map
    }

    suspend fun scanRealLocalSubnet(
        context: Context,
        siteLat: Double = 31.9539,
        siteLng: Double = 35.9106
    ): List<NetworkDevice> = withContext(Dispatchers.IO) {
        val info = detectLocalSubnet(context) ?: return@withContext emptyList()
        val arpMap = readArpTable()
        val prefix = info.subnetPrefix
        val limiter = Semaphore(48)

        val discovered = coroutineScope {
            (1..254).map { host ->
                async {
                    limiter.withPermit {
                        val targetIp = "$prefix.$host"
                        val isSelf = targetIp == info.localIp
                        val isGateway = targetIp == info.gatewayIp || host == 1
                        val alive = isSelf || arpMap.containsKey(targetIp) || isHostAlive(targetIp)

                        if (alive) {
                            val hostName = runCatching {
                                val resolved = InetAddress.getByName(targetIp).canonicalHostName
                                if (resolved != targetIp) resolved else null
                            }.getOrNull()

                            val mac = arpMap[targetIp] ?: when {
                                isSelf -> "THIS-PHONE"
                                else -> "WLAN-ACTIVE"
                            }

                            val vendor = getMacVendor(mac)
                            val category = when {
                                isGateway -> DeviceCategory.ROUTER
                                targetIp.endsWith(".2") || targetIp.endsWith(".254") -> DeviceCategory.AP
                                else -> DeviceCategory.ENDPOINT
                            }

                            NetworkDevice(
                                id = "lan-$targetIp",
                                name = when {
                                    isGateway -> hostName ?: "راوتر الشبكة (Gateway)"
                                    isSelf -> "هذا الهاتف المحمول"
                                    else -> hostName ?: "جهاز-متصل-$host"
                                },
                                role = when {
                                    isGateway -> "بوابة الاتصال الرئيسية"
                                    isSelf -> "جهاز التحكم الحالي"
                                    else -> "عميل شبكة نشط"
                                },
                                ipAddress = targetIp,
                                macAddress = mac,
                                location = if (isGateway) "غرفة السيرفرات والشبكة" else "المكتب الرئيسي",
                                status = DeviceStatus.ONLINE,
                                latitude = siteLat + (host % 8) * 0.0003,
                                longitude = siteLng + (host % 6) * 0.0003,
                                category = category,
                                vendor = vendor,
                                bandwidthMbps = if (isGateway) 45.2 else 8.5
                            )
                        } else null
                    }
                }
            }
        }.mapNotNull { it.await() }

        discovered
    }
}
