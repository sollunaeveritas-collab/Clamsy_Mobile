package com.clumsy.mobile

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

enum class VpnStatus { STOPPED, STARTING, RUNNING, ERROR }

data class TrafficStats(
    val txBytes: Long = 0,
    val rxBytes: Long = 0,
    val txChunks: Long = 0,
    val rxChunks: Long = 0,
    val droppedUdp: Long = 0,
    val simulatedTcpLoss: Long = 0,
    val duplicatedUdp: Long = 0,
    val reorderedUdp: Long = 0
) {
    val totalBytes: Long get() = txBytes + rxBytes
}

object RuntimeState {
    private val txBytes = AtomicLong()
    private val rxBytes = AtomicLong()
    private val txChunks = AtomicLong()
    private val rxChunks = AtomicLong()
    private val droppedUdp = AtomicLong()
    private val simulatedTcpLoss = AtomicLong()
    private val duplicatedUdp = AtomicLong()
    private val reorderedUdp = AtomicLong()

    private val _status = MutableStateFlow(VpnStatus.STOPPED)
    val status: StateFlow<VpnStatus> = _status.asStateFlow()
    private val _message = MutableStateFlow("Готов к запуску")
    val message: StateFlow<String> = _message.asStateFlow()
    private val _stats = MutableStateFlow(TrafficStats())
    val stats: StateFlow<TrafficStats> = _stats.asStateFlow()

    fun setStatus(status: VpnStatus, message: String) {
        _status.value = status
        _message.value = message
    }

    fun resetStats() {
        txBytes.set(0); rxBytes.set(0); txChunks.set(0); rxChunks.set(0)
        droppedUdp.set(0); simulatedTcpLoss.set(0); duplicatedUdp.set(0); reorderedUdp.set(0)
        publish()
    }

    fun recordTx(bytes: Int) { txBytes.addAndGet(bytes.toLong()); txChunks.incrementAndGet(); publish() }
    fun recordRx(bytes: Int) { rxBytes.addAndGet(bytes.toLong()); rxChunks.incrementAndGet(); publish() }
    fun recordUdpDrop() { droppedUdp.incrementAndGet(); publish() }
    fun recordTcpLossSimulation() { simulatedTcpLoss.incrementAndGet(); publish() }
    fun recordUdpDuplicate() { duplicatedUdp.incrementAndGet(); publish() }
    fun recordUdpReorder() { reorderedUdp.incrementAndGet(); publish() }

    private fun publish() {
        _stats.value = TrafficStats(
            txBytes.get(), rxBytes.get(), txChunks.get(), rxChunks.get(),
            droppedUdp.get(), simulatedTcpLoss.get(), duplicatedUdp.get(), reorderedUdp.get()
        )
    }
}
