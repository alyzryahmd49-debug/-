package com.lanmanager.network

import com.lanmanager.model.DeviceCategory
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

class MikroTikApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

object MikroTikApi {

    private fun writeWord(out: OutputStream, word: String) {
        val bytes = word.toByteArray(Charsets.UTF_8)
        val len = bytes.size
        when {
            len < 0x80 -> {
                out.write(len)
            }
            len < 0x4000 -> {
                out.write((len or 0x8000) shr 8)
                out.write(len and 0xFF)
            }
            len < 0x200000 -> {
                out.write((len or 0xC00000) shr 16)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            len < 0x10000000 -> {
                out.write(((len.toLong() or 0xE0000000L) shr 24).toInt())
                out.write((len shr 16) and 0xFF)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0xF0)
                out.write((len shr 24) and 0xFF)
                out.write((len shr 16) and 0xFF)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(bytes)
    }

    private fun readWord(input: InputStream): String? {
        val b1 = input.read()
        if (b1 == -1) return null
        if (b1 == 0) return "" // End of sentence

        val len: Int = when {
            (b1 and 0x80) == 0 -> b1
            (b1 and 0xC0) == 0x80 -> {
                val b2 = input.read()
                if (b2 == -1) return null
                ((b1 and 0x3F) shl 8) or b2
            }
            (b1 and 0xE0) == 0xC0 -> {
                val b2 = input.read()
                val b3 = input.read()
                if (b2 == -1 || b3 == -1) return null
                ((b1 and 0x1F) shl 16) or (b2 shl 8) or b3
            }
            (b1 and 0xF0) == 0xE0 -> {
                val b2 = input.read()
                val b3 = input.read()
                val b4 = input.read()
                if (b2 == -1 || b3 == -1 || b4 == -1) return null
                ((b1 and 0x0F) shl 24) or (b2 shl 16) or (b3 shl 8) or b4
            }
            b1 == 0xF0 -> {
                val b2 = input.read()
                val b3 = input.read()
                val b4 = input.read()
                val b5 = input.read()
                if (b2 == -1 || b3 == -1 || b4 == -1 || b5 == -1) return null
                (b2 shl 24) or (b3 shl 16) or (b4 shl 8) or b5
            }
            else -> return null
        }

        val buf = ByteArray(len)
        var readTotal = 0
        while (readTotal < len) {
            val r = input.read(buf, readTotal, len - readTotal)
            if (r == -1) break
            readTotal += r
        }
        return String(buf, 0, readTotal, Charsets.UTF_8)
    }

    private fun readSentence(input: InputStream): List<String> {
        val words = mutableListOf<String>()
        while (true) {
            val w = readWord(input) ?: break
            if (w.isEmpty()) break
            words.add(w)
        }
        return words
    }

    private fun sendSentence(out: OutputStream, words: List<String>) {
        for (w in words) {
            writeWord(out, w)
        }
        out.write(0) // end sentence
        out.flush()
    }

    private fun query(
        out: OutputStream,
        input: InputStream,
        command: String,
        params: Map<String, String> = emptyMap()
    ): List<Map<String, String>> {
        val words = mutableListOf(command)
        params.forEach { (k, v) -> words.add("=$k=$v") }
        sendSentence(out, words)

        val results = mutableListOf<Map<String, String>>()
        while (true) {
            val sentence = readSentence(input)
            if (sentence.isEmpty()) break
            val type = sentence[0]
            if (type == "!re") {
                val row = mutableMapOf<String, String>()
                for (i in 1 until sentence.size) {
                    val attr = sentence[i]
                    if (attr.startsWith("=")) {
                        val eqIdx = attr.indexOf('=', 1)
                        if (eqIdx != -1) {
                            val key = attr.substring(1, eqIdx)
                            val value = attr.substring(eqIdx + 1)
                            row[key] = value
                        }
                    }
                }
                results.add(row)
            } else if (type == "!done") {
                break
            } else if (type == "!trap") {
                val msg = sentence.find { it.startsWith("=message=") }?.removePrefix("=message=")
                    ?: "خطأ من راوتر MikroTik"
                throw MikroTikApiException(msg)
            }
        }
        return results
    }

    private fun md5Hex(input: ByteArray): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }

    private fun login(out: OutputStream, input: InputStream, user: String, pass: String) {
        // Try modern RouterOS v6.43+ login first
        try {
            sendSentence(out, listOf("/login", "=name=$user", "=password=$pass"))
            val first = readSentence(input)
            if (first.isNotEmpty() && first[0] == "!done") {
                val ret = first.find { it.startsWith("=ret=") }?.removePrefix("=ret=")
                if (ret == null) {
                    return // Authenticated!
                }
                // Need MD5 challenge response
                val challengeBytes = hexToBytes(ret)
                val passBytes = pass.toByteArray(Charsets.UTF_8)
                val toHash = ByteArray(1 + passBytes.size + challengeBytes.size)
                toHash[0] = 0
                System.arraycopy(passBytes, 0, toHash, 1, passBytes.size)
                System.arraycopy(challengeBytes, 0, toHash, 1 + passBytes.size, challengeBytes.size)
                val responseHex = "00" + md5Hex(toHash)

                sendSentence(out, listOf("/login", "=name=$user", "=response=$responseHex"))
                val second = readSentence(input)
                if (second.isNotEmpty() && second[0] == "!done") {
                    return
                } else {
                    val msg = second.find { it.startsWith("=message=") }?.removePrefix("=message=")
                        ?: "فشل التحقق من كلمة المرور عبر Challenge MD5"
                    throw MikroTikApiException(msg)
                }
            } else if (first.isNotEmpty() && first[0] == "!trap") {
                val msg = first.find { it.startsWith("=message=") }?.removePrefix("=message=")
                    ?: "فشل تسجيل الدخول لراوتر MikroTik"
                throw MikroTikApiException(msg)
            }
        } catch (e: Exception) {
            if (e is MikroTikApiException) throw e
            throw MikroTikApiException("تعذر تسجيل الدخول لراوتر MikroTik: ${e.message}", e)
        }
    }

    suspend fun testConnection(
        ip: String,
        port: Int = 8728,
        user: String,
        pass: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), 4000)
                socket.soTimeout = 4000
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                login(out, input, user, pass)
                val resources = query(out, input, "/system/resource/print")
                val boardName = resources.firstOrNull()?.get("board-name") ?: "MikroTik RouterOS"
                val version = resources.firstOrNull()?.get("version") ?: ""
                Result.success("تم الاتصال بنجاح بالراوتر ($boardName v$version)")
            }
        } catch (e: Throwable) {
            Result.failure(MikroTikApiException("فشل الاتصال براوتر MikroTik ($ip:$port): ${e.message}", e))
        }
    }

    suspend fun fetchRealDevices(
        ip: String,
        port: Int = 8728,
        user: String,
        pass: String,
        baseLat: Double = 31.9539,
        baseLng: Double = 35.9106
    ): List<NetworkDevice> = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), 5000)
                socket.soTimeout = 5000
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                login(out, input, user, pass)

                val devices = mutableListOf<NetworkDevice>()

                // 1. Fetch Interfaces
                val ifaces = runCatching { query(out, input, "/interface/print") }.getOrDefault(emptyList())
                ifaces.forEachIndexed { idx, iface ->
                    val name = iface["name"] ?: "ether${idx + 1}"
                    val mac = iface["mac-address"] ?: "00:0C:42:00:00:%02X".format(idx + 1)
                    val running = iface["running"] == "true"
                    val disabled = iface["disabled"] == "true"
                    val type = iface["type"] ?: "ether"

                    devices.add(
                        NetworkDevice(
                            id = "mt-iface-$name",
                            name = name,
                            role = "واجهة راوتر ($type)",
                            ipAddress = if (idx == 0) ip else "192.168.88.${idx + 1}",
                            macAddress = mac,
                            location = "راوتر MikroTik ($ip)",
                            status = if (running && !disabled) DeviceStatus.ONLINE else DeviceStatus.ABNORMAL,
                            latitude = baseLat + (idx % 4) * 0.0003,
                            longitude = baseLng + (idx % 3) * 0.0003,
                            category = DeviceCategory.ROUTER,
                            vendor = "MikroTik RouterOS",
                            bandwidthMbps = if (running) 48.0 else 0.0,
                            interfaceName = name
                        )
                    )
                }

                // 2. Fetch Active Hotspot Users
                val hotspotUsers = runCatching { query(out, input, "/ip/hotspot/active/print") }.getOrDefault(emptyList())
                hotspotUsers.forEachIndexed { idx, u ->
                    val uIp = u["address"] ?: return@forEachIndexed
                    val uMac = u["mac-address"] ?: "00:00:00:00:00:00"
                    val uName = u["user"] ?: "مستخدم-هوتسبوت-$idx"

                    devices.add(
                        NetworkDevice(
                            id = "mt-hotspot-$uIp",
                            name = uName,
                            role = "عميل هوتسبوت نشط",
                            ipAddress = uIp,
                            macAddress = uMac,
                            location = "شبكة الهوتسبوت",
                            status = DeviceStatus.ONLINE,
                            latitude = baseLat + 0.0008 + (idx % 4) * 0.0002,
                            longitude = baseLng + 0.0008 + (idx % 3) * 0.0002,
                            category = DeviceCategory.ENDPOINT,
                            vendor = LanScanner.getMacVendor(uMac),
                            bandwidthMbps = 6.4
                        )
                    )
                }

                // 3. Fetch DHCP Leases
                val leases = runCatching { query(out, input, "/ip/dhcp-server/lease/print") }.getOrDefault(emptyList())
                leases.forEachIndexed { idx, lease ->
                    val lIp = lease["address"] ?: return@forEachIndexed
                    val lMac = lease["mac-address"] ?: "00:00:00:00:00:00"
                    val hostName = lease["host-name"] ?: "عميل-DHCP-${idx + 1}"
                    val bound = lease["status"] == "bound"

                    if (devices.none { it.ipAddress == lIp }) {
                        devices.add(
                            NetworkDevice(
                                id = "mt-lease-$lIp",
                                name = hostName,
                                role = "عميل DHCP متصل",
                                ipAddress = lIp,
                                macAddress = lMac,
                                location = "توزيع DHCP",
                                status = if (bound) DeviceStatus.ONLINE else DeviceStatus.ABNORMAL,
                                latitude = baseLat + 0.0012 + (idx % 4) * 0.0002,
                                longitude = baseLng + 0.0012 + (idx % 3) * 0.0002,
                                category = DeviceCategory.ENDPOINT,
                                vendor = LanScanner.getMacVendor(lMac),
                                bandwidthMbps = 11.2
                            )
                        )
                    }
                }

                devices
            }
        } catch (e: Throwable) {
            throw MikroTikApiException("تعذر جلب الأجهزة من راوتر MikroTik ($ip): ${e.message}", e)
        }
    }

    suspend fun toggleInterface(
        ip: String,
        port: Int = 8728,
        user: String,
        pass: String,
        interfaceName: String,
        enable: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), 4000)
                socket.soTimeout = 4000
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                login(out, input, user, pass)
                val cmd = if (enable) "/interface/enable" else "/interface/disable"
                query(out, input, cmd, mapOf("numbers" to interfaceName))
                Result.success(Unit)
            }
        } catch (e: Throwable) {
            Result.failure(MikroTikApiException("تعذر تنفيذ أمر التبديل على الواجهة $interfaceName: ${e.message}", e))
        }
    }
}
