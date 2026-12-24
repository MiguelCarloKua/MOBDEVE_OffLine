package com.kua.miguel.mobdeve.s11.argamosakuamp.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network as SystemNetwork
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface Network {
    val online: StateFlow<Boolean>
    /** Wi-Fi, or anything else that does not count towards a data limit. */
    val unmetered: StateFlow<Boolean>
}

class PhoneNetwork(context: Context) : Network {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val _online = MutableStateFlow(false)
    private val _unmetered = MutableStateFlow(false)
    override val online: StateFlow<Boolean> = _online
    override val unmetered: StateFlow<Boolean> = _unmetered

    init {
        manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }?.let(::read)
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: SystemNetwork, caps: NetworkCapabilities) = read(caps)
            override fun onLost(network: SystemNetwork) { _online.value = false; _unmetered.value = false }
        })
    }

    private fun read(c: NetworkCapabilities) {
        _online.value = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        _unmetered.value = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
