package com.clumsy.mobile

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Shapes the userspace SOCKS bridge:
 * TCP stays an ordered byte stream, so a "loss" event delays a chunk to imitate
 * retransmission instead of deleting bytes. UDP datagrams support real drop,
 * duplicate, delay and reorder operations.
 */
class NetworkShaper {
    private val scheduler: ScheduledExecutorService = Executors.newScheduledThreadPool(2)
    private val throttleLock = Any()
    private var nextAvailableNanos = 0L

    private data class PendingUdp(val bytes: ByteArray, val send: (ByteArray) -> Unit)
    private val reorderLock = Any()
    private var pendingUdp: PendingUdp? = null
    private var pendingFlush: java.util.concurrent.ScheduledFuture<*>? = null

    fun shapeTcp(bytes: ByteArray, settings: NetworkSettings) {
        val s = settings.normalized()
        val delay = randomDelay(s)
        val simulatedLoss = s.packetLossPercent > 0 && Random.nextInt(100) < s.packetLossPercent
        if (simulatedLoss) RuntimeState.recordTcpLossSimulation()
        val retransmitPause = if (simulatedLoss) maxOf(100, s.lagMs * 2 + 50) else 0
        val totalDelay = delay + retransmitPause
        if (totalDelay > 0) Thread.sleep(totalDelay.toLong())
        throttle(bytes.size, s.throttleKbps)
    }

    fun shapeUdp(bytes: ByteArray, settings: NetworkSettings, send: (ByteArray) -> Unit) {
        val s = settings.normalized()
        if (s.packetLossPercent > 0 && Random.nextInt(100) < s.packetLossPercent) {
            RuntimeState.recordUdpDrop()
            return
        }
        val copies = if (s.duplicatePercent > 0 && Random.nextInt(100) < s.duplicatePercent) 2 else 1
        if (copies == 2) RuntimeState.recordUdpDuplicate()
        repeat(copies) { enqueueUdp(bytes.copyOf(), s, send) }
    }

    private fun enqueueUdp(bytes: ByteArray, settings: NetworkSettings, send: (ByteArray) -> Unit) {
        val reorder = settings.reorderPercent > 0 && Random.nextInt(100) < settings.reorderPercent
        if (reorder) {
            synchronized(reorderLock) {
                val previous = pendingUdp
                if (previous == null) {
                    pendingUdp = PendingUdp(bytes, send)
                    pendingFlush?.cancel(false)
                    pendingFlush = scheduler.schedule({
                        val held = synchronized(reorderLock) {
                            val value = pendingUdp
                            pendingUdp = null
                            value
                        }
                        if (held != null) scheduleSend(held.bytes, held.send, settings, 0)
                    }, maxOf(80, settings.lagMs + 30).toLong(), TimeUnit.MILLISECONDS)
                    return
                }
                pendingUdp = null
                pendingFlush?.cancel(false)
                RuntimeState.recordUdpReorder()
                scheduleSend(bytes, send, settings, 0)
                scheduleSend(previous.bytes, previous.send, settings, 35)
                return
            }
        }

        val previous = synchronized(reorderLock) {
            val value = pendingUdp
            pendingUdp = null
            pendingFlush?.cancel(false)
            value
        }
        if (previous != null) scheduleSend(previous.bytes, previous.send, settings, 0)
        scheduleSend(bytes, send, settings, 0)
    }

    private fun scheduleSend(bytes: ByteArray, send: (ByteArray) -> Unit, settings: NetworkSettings, extraDelayMs: Int) {
        val delay = randomDelay(settings) + extraDelayMs
        scheduler.schedule({
            try {
                throttle(bytes.size, settings.throttleKbps)
                send(bytes)
            } catch (_: Exception) {
                RuntimeState.recordUdpDrop()
            }
        }, delay.toLong(), TimeUnit.MILLISECONDS)
    }

    private fun randomDelay(settings: NetworkSettings): Int {
        val jitter = settings.jitterMs
        val variation = if (jitter == 0) 0 else Random.nextInt(-jitter, jitter + 1)
        return (settings.lagMs + variation).coerceAtLeast(0)
    }

    private fun throttle(byteCount: Int, kbps: Int) {
        if (kbps <= 0 || byteCount <= 0) return
        val bytesPerSecond = kbps * 125.0
        val waitNanos: Long
        synchronized(throttleLock) {
            val now = System.nanoTime()
            val start = maxOf(now, nextAvailableNanos)
            waitNanos = start - now
            val transmissionNanos = (byteCount / bytesPerSecond * 1_000_000_000.0).toLong().coerceAtLeast(1L)
            nextAvailableNanos = start + transmissionNanos
        }
        if (waitNanos > 0) TimeUnit.NANOSECONDS.sleep(waitNanos)
    }

    fun close() {
        synchronized(reorderLock) {
            pendingFlush?.cancel(false)
            pendingUdp = null
        }
        scheduler.shutdownNow()
    }
}
