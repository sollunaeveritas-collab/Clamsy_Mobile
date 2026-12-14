package com.clumsy.mobile

import android.content.Intent
import android.net.VpnService
import android.util.Log

/**
 * Safe starter service. It deliberately does not establish a TUN/default route yet:
 * without a forwarding engine that would interrupt internet access on the device.
 */
class ClumsyVpnService : VpnService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> Log.i(TAG, "VPN permission flow completed; packet engine is not implemented yet.")
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_START = "com.clumsy.mobile.START"
        const val ACTION_STOP = "com.clumsy.mobile.STOP"
        private const val TAG = "ClumsyVpnService"
    }
}
