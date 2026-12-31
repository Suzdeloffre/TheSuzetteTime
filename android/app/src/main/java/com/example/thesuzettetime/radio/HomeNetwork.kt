package com.example.thesuzettetime.radio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat

/**
 * Name of the Wi-Fi the phone is connected to. Home is recognised on the local network, never through Tailscale
 * (the server also answers from far away). Android gives the name only with the fine location permission.
 */
object HomeNetwork {
    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Null without the permission, without Wi-Fi, or with the location service switched off. */
    @Suppress("DEPRECATION") // The only synchronous way; still the Wi-Fi one when a VPN is the active network.
    fun ssid(context: Context): String? {
        if (!hasPermission(context)) return null
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java) ?: return null
        return clean(runCatching { wifi.connectionInfo?.ssid }.getOrNull())
    }

    fun clean(raw: String?): String? =
        raw?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != WifiManager.UNKNOWN_SSID }
}
