package com.clumsy.mobile

import android.net.VpnService
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Local SOCKS5 endpoint used by hev-socks5-tunnel.
 * Outbound sockets are protected from the VPN, so traffic exits directly using
 * the device's current Wi-Fi/mobile connection. No remote VPN server is involved.
 */
class LocalSocks5Server(
    private val vpn: VpnService,
    private val shaper: NetworkShaper
) {
    private val workers: ExecutorService = Executors.newCachedThreadPool()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val activeDatagrams = ConcurrentHashMap.newKeySet<DatagramSocket>()
    @Volatile private var server: ServerSocket? = null
    @Volatile private var stopped = false

    val port: Int get() = server?.localPort ?: error("SOCKS server is not running")

    fun start(): Int {
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 64)
        server = socket
        workers.execute {
            while (!stopped) {
                try {
                    val client = socket.accept()
                    activeSockets.add(client)
                    workers.execute { handleClient(client) }
                } catch (_: SocketException) {
                    if (!stopped) RuntimeState.setStatus(VpnStatus.ERROR, "Локальный SOCKS-сервер остановлен")
                } catch (_: Exception) {
                    if (!stopped) RuntimeState.setStatus(VpnStatus.ERROR, "Ошибка локального SOCKS-сервера")
                }
            }
        }
        return socket.localPort
    }

    private fun handleClient(client: Socket) {
        try {
            client.tcpNoDelay = true
            val input = DataInputStream(client.getInputStream())
            val output = DataOutputStream(client.getOutputStream())
            if (input.readUnsignedByte() != 5) return
            val methodCount = input.readUnsignedByte()
            val methods = ByteArray(methodCount)
            input.readFully(methods)
            if (methods.none { (it.toInt() and 0xFF) == 0 }) {
                output.write(byteArrayOf(5, 0xFF.toByte()))
                output.flush()
                return
            }
            output.write(byteArrayOf(5, 0))
            output.flush()

            val requestVersion = input.readUnsignedByte()
            val command = input.readUnsignedByte()
            input.readUnsignedByte() // RSV
            val addressType = input.readUnsignedByte()
            if (requestVersion != 5) {
                writeReply(output, 1)
                return
            }
            val host = readAddress(input, addressType)
            if (host == null) {
                writeReply(output, 8)
                return
            }
            val targetPort = input.readUnsignedShort()

            when (command) {
                1 -> handleTcpConnect(client, output, host, targetPort)
                3 -> handleUdpAssociate(client, input, output)
                else -> writeReply(output, 7)
            }
        } catch (_: EOFException) {
            // Expected when the native tunnel closes a session.
        } catch (_: Exception) {
            try { writeReply(DataOutputStream(client.getOutputStream()), 1) } catch (_: Exception) { }
        } finally {
            activeSockets.remove(client)
            try { client.close() } catch (_: Exception) { }
        }
    }

    private fun handleTcpConnect(client: Socket, output: DataOutputStream, host: String, port: Int) {
        val remote = Socket()
        activeSockets.add(remote)
        try {
            if (!vpn.protect(remote)) throw SocketException("VpnService.protect(Socket) failed")
            remote.tcpNoDelay = true
            remote.connect(InetSocketAddress(host, port), 15_000)
            writeReply(output, 0)
        } catch (_: Exception) {
            try { writeReply(output, 5) } catch (_: Exception) { }
            activeSockets.remove(remote)
            try { remote.close() } catch (_: Exception) { }
            return
        }

        val closed = AtomicBoolean(false)
        val finishedDirections = AtomicInteger(0)

        fun closePair() {
            if (closed.compareAndSet(false, true)) {
                try { client.close() } catch (_: Exception) { }
                try { remote.close() } catch (_: Exception) { }
            }
        }

        fun directionFinished(gracefulEof: Boolean) {
            if (!gracefulEof || finishedDirections.incrementAndGet() >= 2) {
                closePair()
            }
        }

        workers.execute { relayTcp(client, remote, ::directionFinished, true) }
        workers.execute { relayTcp(remote, client, ::directionFinished, false) }
        try {
            while (!closed.get() && !stopped) Thread.sleep(100)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            closePair()
            activeSockets.remove(remote)
        }
    }

    private fun relayTcp(
        source: Socket,
        destination: Socket,
        onDirectionFinished: (Boolean) -> Unit,
        outbound: Boolean
    ) {
        var gracefulEof = false
        try {
            val input = source.getInputStream()
            val output = destination.getOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (!stopped) {
                val count = input.read(buffer)
                if (count < 0) {
                    gracefulEof = true
                    break
                }
                val chunk = buffer.copyOf(count)
                shaper.shapeTcp(chunk, SettingsStore.load())
                output.write(chunk)
                output.flush()
                if (outbound) RuntimeState.recordTx(count) else RuntimeState.recordRx(count)
            }
        } catch (_: Exception) {
            gracefulEof = false
        } finally {
            if (gracefulEof) {
                try { destination.shutdownOutput() } catch (_: Exception) { }
            }
            onDirectionFinished(gracefulEof)
        }
    }

    private data class UdpDestination(val host: String, val port: Int) {
        val key: String get() = "$host:$port"
    }

    private fun handleUdpAssociate(client: Socket, controlInput: DataInputStream, output: DataOutputStream) {
        val relay = DatagramSocket(null)
        activeDatagrams.add(relay)
        val sessions = ConcurrentHashMap<String, DatagramSocket>()
        val clientEndpoint = AtomicReference<InetSocketAddress?>(null)
        val closed = AtomicBoolean(false)

        try {
            relay.reuseAddress = true
            relay.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
            if (!vpn.protect(relay)) throw SocketException("VpnService.protect(DatagramSocket) failed")

            val bindAddress = byteArrayOf(127, 0, 0, 1)
            output.write(byteArrayOf(5, 0, 0, 1) + bindAddress +
                byteArrayOf((relay.localPort shr 8).toByte(), relay.localPort.toByte()))
            output.flush()

            workers.execute {
                val buffer = ByteArray(65_535)
                while (!closed.get() && !stopped) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        relay.receive(packet)
                        clientEndpoint.set(InetSocketAddress(packet.address, packet.port))
                        val parsed = parseUdpRequest(packet.data, packet.offset, packet.length) ?: continue
                        val target = parsed.first
                        val payload = parsed.second
                        if (payload.isEmpty()) continue

                        val upstream = sessions.computeIfAbsent(target.key) {
                            val address = InetAddress.getByName(target.host)
                            val udp = DatagramSocket(null)
                            activeDatagrams.add(udp)
                            if (!vpn.protect(udp)) {
                                activeDatagrams.remove(udp)
                                udp.close()
                                throw SocketException("Could not protect UDP socket")
                            }
                            udp.connect(InetSocketAddress(address, target.port))
                            workers.execute {
                                val responseBuffer = ByteArray(65_535)
                                while (!closed.get() && !udp.isClosed && !stopped) {
                                    try {
                                        val response = DatagramPacket(responseBuffer, responseBuffer.size)
                                        udp.receive(response)
                                        val from = response.socketAddress as? InetSocketAddress ?: continue
                                        val wrapped = encodeUdpResponse(
                                            from,
                                            response.data.copyOfRange(response.offset, response.offset + response.length)
                                        )
                                        shaper.shapeUdp(wrapped, SettingsStore.load()) { bytes ->
                                            val endpoint = clientEndpoint.get() ?: return@shapeUdp
                                            relay.send(DatagramPacket(bytes, bytes.size, endpoint))
                                            RuntimeState.recordRx(bytes.size)
                                        }
                                    } catch (_: Exception) {
                                        if (!udp.isClosed) break
                                    }
                                }
                            }
                            udp
                        }

                        shaper.shapeUdp(payload, SettingsStore.load()) { bytes ->
                            try {
                                upstream.send(DatagramPacket(bytes, bytes.size))
                                RuntimeState.recordTx(bytes.size)
                            } catch (_: Exception) {
                                RuntimeState.recordUdpDrop()
                            }
                        }
                    } catch (_: SocketException) {
                        if (!closed.get()) RuntimeState.recordUdpDrop()
                    } catch (_: Exception) {
                        RuntimeState.recordUdpDrop()
                    }
                }
            }

            // The SOCKS5 UDP association lives as long as its TCP control connection.
            while (!closed.get() && !stopped && controlInput.read() != -1) { }
        } finally {
            closed.set(true)
            try { relay.close() } catch (_: Exception) { }
            activeDatagrams.remove(relay)
            sessions.values.forEach {
                activeDatagrams.remove(it)
                try { it.close() } catch (_: Exception) { }
            }
            sessions.clear()
        }
    }

    private fun parseUdpRequest(bytes: ByteArray, offset: Int, length: Int): Pair<UdpDestination, ByteArray>? {
        if (length < 7) return null
        var index = offset
        if (bytes[index++].toInt() != 0 || bytes[index++].toInt() != 0) return null
        if (bytes[index++].toInt() != 0) return null // SOCKS UDP fragmentation is not supported.
        val atyp = bytes[index++].toInt() and 0xFF
        val host = when (atyp) {
            1 -> {
                if (length < index - offset + 6) return null
                val raw = bytes.copyOfRange(index, index + 4)
                index += 4
                InetAddress.getByAddress(raw).hostAddress
            }
            3 -> {
                if (length < index - offset + 1) return null
                val size = bytes[index++].toInt() and 0xFF
                if (length < index - offset + size + 2) return null
                val name = bytes.copyOfRange(index, index + size).toString(Charsets.UTF_8)
                index += size
                name
            }
            4 -> {
                if (length < index - offset + 18) return null
                val raw = bytes.copyOfRange(index, index + 16)
                index += 16
                InetAddress.getByAddress(raw).hostAddress
            }
            else -> return null
        }
        if (length < index - offset + 2) return null
        val port = ((bytes[index++].toInt() and 0xFF) shl 8) or (bytes[index++].toInt() and 0xFF)
        return UdpDestination(host, port) to bytes.copyOfRange(index, offset + length)
    }

    private fun encodeUdpResponse(from: InetSocketAddress, payload: ByteArray): ByteArray {
        val address = from.address.address
        val atyp = if (address.size == 4) 1 else 4
        return byteArrayOf(0, 0, 0, atyp.toByte()) + address +
            byteArrayOf((from.port shr 8).toByte(), from.port.toByte()) + payload
    }

    private fun readAddress(input: DataInputStream, atyp: Int): String? {
        return try {
            when (atyp) {
                1 -> {
                    val raw = ByteArray(4)
                    input.readFully(raw)
                    InetAddress.getByAddress(raw).hostAddress
                }
                3 -> {
                    val raw = ByteArray(input.readUnsignedByte())
                    input.readFully(raw)
                    raw.toString(Charsets.UTF_8)
                }
                4 -> {
                    val raw = ByteArray(16)
                    input.readFully(raw)
                    InetAddress.getByAddress(raw).hostAddress
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeReply(output: DataOutputStream, result: Int) {
        output.write(byteArrayOf(5, result.toByte(), 0, 1, 0, 0, 0, 0, 0, 0))
        output.flush()
    }

    fun stop() {
        stopped = true
        try { server?.close() } catch (_: Exception) { }
        server = null
        activeSockets.forEach { try { it.close() } catch (_: Exception) { } }
        activeSockets.clear()
        activeDatagrams.forEach { try { it.close() } catch (_: Exception) { } }
        activeDatagrams.clear()
        workers.shutdownNow()
    }
}
