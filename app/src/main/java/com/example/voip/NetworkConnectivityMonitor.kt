package com.example.voip

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object NetworkConnectivityMonitor {
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var onNetworkChangedListener: ((Boolean) -> Unit)? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Synchronized
    fun startMonitoring(context: Context, onNetworkChanged: (Boolean) -> Unit) {
        onNetworkChangedListener = onNetworkChanged
        if (networkCallback != null) return

        try {
            val appCtx = context.applicationContext ?: context
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch {
                        try {
                            onNetworkChangedListener?.invoke(true)
                        } catch (_: Throwable) {}
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch {
                        try {
                            onNetworkChangedListener?.invoke(false)
                        } catch (_: Throwable) {}
                    }
                }
            }

            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        } catch (_: Throwable) {
            networkCallback = null
        }
    }

    @Synchronized
    fun stopMonitoring() {
        try {
            networkCallback?.let {
                connectivityManager?.unregisterNetworkCallback(it)
            }
        } catch (_: Throwable) {}
        networkCallback = null
        connectivityManager = null
        onNetworkChangedListener = null
    }
}
