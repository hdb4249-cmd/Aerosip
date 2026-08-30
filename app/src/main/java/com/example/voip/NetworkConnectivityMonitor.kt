package com.example.voip

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object NetworkConnectivityMonitor {
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var onNetworkChangedListener: ((Boolean) -> Unit)? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    fun startMonitoring(context: Context, onNetworkChanged: (Boolean) -> Unit) {
        if (networkCallback != null) return
        onNetworkChangedListener = onNetworkChanged

        try {
            connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            networkCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch {
                        onNetworkChangedListener?.invoke(true)
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch {
                        onNetworkChangedListener?.invoke(false)
                    }
                }
            }

            connectivityManager?.registerNetworkCallback(request, networkCallback!!)
        } catch (_: Exception) {}
    }

    fun stopMonitoring() {
        try {
            networkCallback?.let {
                connectivityManager?.unregisterNetworkCallback(it)
            }
        } catch (_: Exception) {}
        networkCallback = null
        connectivityManager = null
        onNetworkChangedListener = null
    }
}
