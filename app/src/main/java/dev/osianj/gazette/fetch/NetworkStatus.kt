package dev.osianj.gazette.fetch

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Whether the current connection is unmetered (Wi-Fi, Ethernet), for optional background downloads. */
class NetworkStatus(private val context: Context) {
    fun isUnmetered(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
