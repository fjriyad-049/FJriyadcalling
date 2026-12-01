package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InternetStatus(
    val isOnline: Boolean = true,
    val transportLabel: String = "ইন্টারনেট যাচাই হচ্ছে..."
)

class NetworkMonitor(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<InternetStatus> = _status.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _status.value = readCurrentStatus()
        }

        override fun onLost(network: Network) {
            _status.value = readCurrentStatus()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            _status.value = readCurrentStatus()
        }
    }

    init {
        runCatching { cm.registerDefaultNetworkCallback(callback) }
    }

    fun refresh(): InternetStatus {
        val current = readCurrentStatus()
        _status.value = current
        return current
    }

    fun release() {
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    private fun readCurrentStatus(): InternetStatus = runCatching {
        val active = cm.activeNetwork ?: return@runCatching InternetStatus(false, "ইন্টারনেট সংযোগ নেই")
        val caps = cm.getNetworkCapabilities(active) ?: return@runCatching InternetStatus(false, "ইন্টারনেট সংযোগ নেই")
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!hasInternet) {
            return@runCatching InternetStatus(false, "ইন্টারনেট সংযোগ নেই")
        }
        val label = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi সংযুক্ত"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "মোবাইল ডেটা সংযুক্ত"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ইথারনেট সংযুক্ত"
            else -> "ইন্টারনেট সংযুক্ত"
        }
        InternetStatus(true, label)
    }.getOrDefault(InternetStatus(true, "ইন্টারনেট সংযুক্ত"))
}
