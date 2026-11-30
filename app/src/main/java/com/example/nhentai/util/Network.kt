package com.example.nhentai.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * True when the active network is Wi-Fi (or ethernet).
 *
 * Used to decide whether prefetching is acceptable. Deliberately treats
 * unmetered connections as Wi-Fi-like: a user on ethernet or an unmetered
 * hotspot should not be blocked by a "Wi-Fi only" switch.
 *
 * Returns `false` when nothing is connected, which makes the caller skip the
 * prefetch — the correct outcome, since there is nothing to download over.
 */
fun Context.isOnWifi(): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false

    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
        // Unmetered connections are as cheap as Wi-Fi from the user's perspective.
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}
