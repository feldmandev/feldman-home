package com.feldman.ha.broadlink

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.time.ZonedDateTime
import java.util.concurrent.ThreadLocalRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class BroadlinkLanDevice(
    val host: String,
    val port: Int,
    val mac: ByteArray,
    val deviceType: Int,
    val name: String,
    val locked: Boolean
) {
    val id: String = mac.joinToString(":") { "%02X".format(it) }

    override fun equals(other: Any?): Boolean = other is BroadlinkLanDevice && id == other.id
    override fun hashCode(): Int = id.hashCode()
}

/** Minimal local Broadlink protocol client used to retain the packet that HA's action hides. */
class BroadlinkLanClient(private val device: BroadlinkLanDevice) {
    private var count = ThreadLocalRandom.current().nextInt(0x8000, 0x10000)
    private var deviceId = 0
    private var key = INITIAL_KEY

    suspend fun learn(signalType: String): String = withContext(Dispatchers.IO) {
        authenticate()
        val code = if (signalType == "rf") learnRf() else learnIr()
        Base64.encodeToString(code, Base64.NO_WRAP)
    }

    private fun authenticate() {
        deviceId = 0
        key = INITIAL_KEY
        val payload = ByteArray(0x50)
        for (index in 0x04 until 0x14) payload[index] = 0x31
        payload[0x1E] = 0x01
        payload[0x2D] = 0x01
        "Feldman Home".encodeToByteArray().copyInto(payload, 0x30)
        val response = sendPacket(0x65, payload)
        checkResponse(response)
        val decrypted = decrypt(response.copyOfRange(0x38, response.size))
        deviceId = decrypted.readIntLe(0)
        key = decrypted.copyOfRange(4, 20)
    }

    private fun learnIr(): ByteArray {
        remoteCommand(0x03)
        return pollForCode()
    }

    private fun learnRf(): ByteArray {
        remoteCommand(0x19)
        val deadline = System.currentTimeMillis() + LEARN_TIMEOUT_MS
        var found = false
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(600)
            val result = runCatching { remoteCommand(0x1A) }.getOrNull() ?: continue
            if (result.firstOrNull()?.toInt() != 0) {
                found = true
                break
            }
        }
        if (!found) {
            runCatching { remoteCommand(0x1E) }
            error("No RF frequency was detected. Hold the remote button until the Broadlink light changes.")
        }
        remoteCommand(0x1B)
        return pollForCode()
    }

    private fun pollForCode(): ByteArray {
        val deadline = System.currentTimeMillis() + LEARN_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(600)
            val result = runCatching { remoteCommand(0x04) }.getOrNull()
            if (result != null && result.isNotEmpty()) return result
        }
        error("No command was received. Point the remote at the Broadlink and press the requested button.")
    }

    private fun remoteCommand(command: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val rm4 = device.deviceType in RM4_DEVICE_TYPES
        val payload = if (rm4) {
            ByteArray(6 + data.size).also {
                it.writeShortLe(0, data.size + 4)
                it.writeIntLe(2, command)
                data.copyInto(it, 6)
            }
        } else {
            ByteArray(4 + data.size).also {
                it.writeIntLe(0, command)
                data.copyInto(it, 4)
            }
        }
        val response = sendPacket(0x6A, payload)
        checkResponse(response)
        val decrypted = decrypt(response.copyOfRange(0x38, response.size))
        return if (rm4) {
            val length = decrypted.readShortLe(0)
            decrypted.copyOfRange(6, minOf(length + 2, decrypted.size))
        } else {
            decrypted.copyOfRange(4, decrypted.size).dropLastWhile { it == 0.toByte() }.toByteArray()
        }
    }

    private fun sendPacket(type: Int, payload: ByteArray): ByteArray {
        count = ((count + 1) or 0x8000) and 0xFFFF
        val packet = ByteArray(0x38)
        MAGIC.copyInto(packet)
        packet.writeShortLe(0x24, device.deviceType)
        packet.writeShortLe(0x26, type)
        packet.writeShortLe(0x28, count)
        device.mac.reversedArray().copyInto(packet, 0x2A)
        packet.writeIntLe(0x30, deviceId)
        packet.writeShortLe(0x34, checksum(payload))
        val padding = (16 - payload.size % 16) % 16
        val encrypted = encrypt(payload + ByteArray(padding))
        val complete = packet + encrypted
        complete.writeShortLe(0x20, checksum(complete))

        DatagramSocket().use { socket ->
            socket.soTimeout = 1_000
            val target = InetSocketAddress(device.host, device.port)
            val started = System.currentTimeMillis()
            while (System.currentTimeMillis() - started < REQUEST_TIMEOUT_MS) {
                socket.send(DatagramPacket(complete, complete.size, target))
                val buffer = ByteArray(2048)
                try {
                    val response = DatagramPacket(buffer, buffer.size)
                    socket.receive(response)
                    return response.data.copyOf(response.length)
                } catch (_: java.net.SocketTimeoutException) {
                    // Retry because Broadlink UDP responses are occasionally dropped.
                }
            }
        }
        error("The Broadlink did not respond. Make sure the phone and remote are on the same network.")
    }

    private fun checkResponse(response: ByteArray) {
        require(response.size >= 0x38) { "The Broadlink returned an incomplete packet." }
        val error = response.readShortLe(0x22)
        require(error == 0) {
            if (device.locked) "The Broadlink is locked. Disable device lock in the Broadlink app." else "Broadlink error $error."
        }
    }

    private fun encrypt(payload: ByteArray): ByteArray = cipher(Cipher.ENCRYPT_MODE).doFinal(payload)
    private fun decrypt(payload: ByteArray): ByteArray = cipher(Cipher.DECRYPT_MODE).doFinal(payload)

    private fun cipher(mode: Int): Cipher = Cipher.getInstance("AES/CBC/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(INITIAL_IV))
    }

    companion object {
        private const val REQUEST_TIMEOUT_MS = 5_000L
        private const val LEARN_TIMEOUT_MS = 30_000L
        private val MAGIC = hex("5aa5aa555aa5aa55")
        private val INITIAL_KEY = hex("097628343fe99e23765c1513accf8b02")
        private val INITIAL_IV = hex("562e17996d093d28ddb3ba695a2e6f58")
        private val RM4_DEVICE_TYPES = setOf(
            0x51DA, 0x5209, 0x520B, 0x520C, 0x520D, 0x5211, 0x5212, 0x5213,
            0x5216, 0x5218, 0x521C, 0x6026, 0x6070, 0x610E, 0x610F, 0x6184,
            0x61A2, 0x62BC, 0x62BE, 0x6364, 0x648D, 0x649B, 0x6539, 0x653A, 0x653C
        )

        suspend fun discover(timeoutMs: Int = 4_000): List<BroadlinkLanDevice> = withContext(Dispatchers.IO) {
            val localAddress = NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?: error("Connect this phone to the same Wi-Fi network as the Broadlink.")
            val found = linkedMapOf<String, BroadlinkLanDevice>()
            DatagramSocket(InetSocketAddress(localAddress, 0)).use { socket ->
                socket.broadcast = true
                socket.soTimeout = 700
                val packet = discoveryPacket(localAddress, socket.localPort)
                val targets = listOf(
                    InetSocketAddress("255.255.255.255", 80),
                    InetSocketAddress(subnetBroadcast(localAddress), 80)
                ).distinctBy { it.address.hostAddress }
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    targets.forEach { socket.send(DatagramPacket(packet, packet.size, it)) }
                    while (true) {
                        try {
                            val buffer = ByteArray(1024)
                            val response = DatagramPacket(buffer, buffer.size)
                            socket.receive(response)
                            if (response.length < 0x40) continue
                            val data = response.data
                            val mac = data.copyOfRange(0x3A, 0x40).reversedArray()
                            val id = mac.joinToString(":") { "%02X".format(it) }
                            val nameEnd = (0x40 until response.length)
                                .firstOrNull { data[it] == 0.toByte() } ?: response.length
                            found[id] = BroadlinkLanDevice(
                                host = response.address.hostAddress.orEmpty(),
                                port = response.port,
                                mac = mac,
                                deviceType = data.readShortLe(0x34),
                                name = data.copyOfRange(0x40, nameEnd).toString(Charsets.UTF_8).ifBlank { "Broadlink $id" },
                                locked = response.length > 0x7F && data[0x7F] != 0.toByte()
                            )
                        } catch (_: java.net.SocketTimeoutException) {
                            break
                        }
                    }
                }
            }
            found.values.toList()
        }

        private fun discoveryPacket(address: InetAddress, port: Int): ByteArray {
            val now = ZonedDateTime.now()
            return ByteArray(0x30).also { packet ->
                packet.writeIntLe(0x08, now.offset.totalSeconds / 3600)
                packet.writeShortLe(0x0C, now.year)
                packet[0x0E] = now.minute.toByte()
                packet[0x0F] = now.hour.toByte()
                packet[0x10] = (now.year % 100).toByte()
                packet[0x11] = now.dayOfWeek.value.toByte()
                packet[0x12] = now.dayOfMonth.toByte()
                packet[0x13] = now.monthValue.toByte()
                address.address.reversedArray().copyInto(packet, 0x18)
                packet.writeShortLe(0x1C, port)
                packet[0x26] = 0x06
                packet.writeShortLe(0x20, checksum(packet))
            }
        }

        private fun subnetBroadcast(address: Inet4Address): String {
            val bytes = address.address.copyOf()
            bytes[3] = 0xFF.toByte()
            return InetAddress.getByAddress(bytes).hostAddress.orEmpty()
        }

        private fun checksum(bytes: ByteArray): Int = bytes.fold(0xBEAF) { sum, byte ->
            (sum + (byte.toInt() and 0xFF)) and 0xFFFF
        }

        private fun hex(value: String): ByteArray = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}

private fun ByteArray.readShortLe(offset: Int): Int =
    (this[offset].toInt() and 0xFF) or ((this[offset + 1].toInt() and 0xFF) shl 8)

private fun ByteArray.readIntLe(offset: Int): Int =
    readShortLe(offset) or (readShortLe(offset + 2) shl 16)

private fun ByteArray.writeShortLe(offset: Int, value: Int) {
    this[offset] = value.toByte()
    this[offset + 1] = (value ushr 8).toByte()
}

private fun ByteArray.writeIntLe(offset: Int, value: Int) {
    writeShortLe(offset, value)
    writeShortLe(offset + 2, value ushr 16)
}
