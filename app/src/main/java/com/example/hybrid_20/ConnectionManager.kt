package com.example.hybrid_20

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import java.net.Inet4Address
import java.net.NetworkInterface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
object ConnectionManager {

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private const val SERVICE_TYPE = "_audio-sync._tcp"
    private const val SERVICE_NAME = "AudioSyncReceiver"


    /**
     * Starts broadcasting this phone's presence on the network.
     */
    fun registerAudioService(context: Context, port: Int,audioStats: AudioStats) {
        // --- MULTICAST LOCK ---
        // This ensures the phone's Wi-Fi chip actually listens for mDNS "shouts"
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wifi.createMulticastLock("audio_sync_lock").apply {
            setReferenceCounted(true)
            acquire()
        }

        // --- NSD REGISTRATION ---
        nsdManager = (context.getSystemService(Context.NSD_SERVICE) as NsdManager)

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = SERVICE_NAME
            serviceType = SERVICE_TYPE
            setPort(port)
        }

        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(NsdServiceInfo: NsdServiceInfo) {
//                isServiceRegistered = true
                audioStats.isserviceregisterd=true
                Log.d("NSD", "Successfully registered: ${NsdServiceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e("NSD", "Registration failed: Error code $errorCode")
            }

            override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                audioStats.isserviceregisterd=false
                Log.d("NSD", "Service stopped.")
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e("NSD", "Unregistration failed.")
            }
        }

        try {
            nsdManager?.registerService(
                serviceInfo,
                NsdManager.PROTOCOL_DNS_SD,
                registrationListener
            )
        } catch (e: Exception) {
            Log.e("NSD", "Critical failure during registration: ${e.message}")
        }
    }

    /**
     * Stop broadcasting and release hardware locks.
     */
    fun unregisterAudioService() {
        // Release NSD
        registrationListener?.let {
            try {
                nsdManager?.unregisterService(it)
            } catch (e: Exception) {
                Log.e("NSD", "Error unregistering: ${e.message}")
            }
            registrationListener = null
        }

        // Release Multicast Lock to save battery
        if (multicastLock?.isHeld == true) {
            multicastLock?.release()
        }
        multicastLock = null
    }

    // ... (getLocalIpAddress and getCurrentSsid stay exactly as they were)
    fun getLocalIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && address is Inet4Address) {
                        return address.hostAddress
                    }
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
        return null
    }

    fun getCurrentSsid(context: Context): String {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return "No Connection"
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return "No Network"

        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val info = wifiManager.connectionInfo
                val ssid = info.ssid.removeSurrounding("\"")
                if (ssid == "<unknown ssid>") "Connected (Grant Location Access)" else ssid
            }
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            else -> "Other Connection"
        }
    }
}