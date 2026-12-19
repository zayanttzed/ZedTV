package com.zedtv.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.zedtv.protocol.ProtocolConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

data class DiscoveredTv(
  val serviceName: String,
  val tvName: String,
  val host: String,
  val port: Int,
  val tvId: String = "",
  val discoveredAtMs: Long = System.currentTimeMillis()
)

class NsdAdvertiser(context: Context) {
  private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private var registrationListener: NsdManager.RegistrationListener? = null

  private val _isAdvertising = MutableStateFlow(false)
  val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

  private val _lastError = MutableStateFlow<String?>(null)
  val lastError: StateFlow<String?> = _lastError.asStateFlow()

  fun start(tvId: String, tvName: String, port: Int) {
    stop()
    val manager = nsdManager ?: run {
      _lastError.value = "NSD service unavailable on this device"
      return
    }
    val serviceInfo = NsdServiceInfo().apply {
      serviceName = "${ProtocolConstants.NSD_SERVICE_NAME_PREFIX}${tvName.take(24)}"
      serviceType = ProtocolConstants.NSD_SERVICE_TYPE
      setPort(port)
      setAttribute("tvId", tvId)
      setAttribute("tvName", tvName.take(40))
      setAttribute("proto", ProtocolConstants.PROTOCOL_VERSION.toString())
    }
    val listener = object : NsdManager.RegistrationListener {
      override fun onServiceRegistered(info: NsdServiceInfo) {
        _isAdvertising.value = true
        _lastError.value = null
      }

      override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
        _isAdvertising.value = false
        _lastError.value = "mDNS registration failed (code $errorCode)"
      }

      override fun onServiceUnregistered(info: NsdServiceInfo) {
        _isAdvertising.value = false
      }

      override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
        _isAdvertising.value = false
      }
    }
    registrationListener = listener
    runCatching {
      manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
    }.onFailure { err ->
      _lastError.value = err.message ?: "Failed to start mDNS advertisement"
      registrationListener = null
    }
  }

  fun stop() {
    val listener = registrationListener ?: return
    registrationListener = null
    runCatching { nsdManager?.unregisterService(listener) }
    _isAdvertising.value = false
  }
}

class NsdBrowser(context: Context) {
  private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private val callbackExecutor = Executors.newSingleThreadExecutor()
  private var discoveryListener: NsdManager.DiscoveryListener? = null
  private val activeServiceCallbacks = mutableMapOf<String, NsdManager.ServiceInfoCallback>()

  private val _devices = MutableStateFlow<List<DiscoveredTv>>(emptyList())
  val devices: StateFlow<List<DiscoveredTv>> = _devices.asStateFlow()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private val _error = MutableStateFlow<String?>(null)
  val error: StateFlow<String?> = _error.asStateFlow()

  fun startDiscovery() {
    stopDiscovery()
    val manager = nsdManager ?: run {
      _error.value = "NSD discovery unavailable on this device"
      return
    }
    _error.value = null
    val listener = object : NsdManager.DiscoveryListener {
      override fun onDiscoveryStarted(regType: String) {
        _isScanning.value = true
      }

      override fun onServiceFound(serviceInfo: NsdServiceInfo) {
        if (!serviceInfo.serviceType.contains("_zedtv")) return
        resolve(manager, serviceInfo)
      }

      override fun onServiceLost(serviceInfo: NsdServiceInfo) {
        _devices.update { list -> list.filterNot { it.serviceName == serviceInfo.serviceName } }
      }

      override fun onDiscoveryStopped(serviceType: String) {
        _isScanning.value = false
      }

      override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
        _isScanning.value = false
        _error.value = "Discovery failed (code $errorCode)"
      }

      override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
        _isScanning.value = false
      }
    }
    discoveryListener = listener
    runCatching {
      manager.discoverServices(
        ProtocolConstants.NSD_SERVICE_TYPE,
        NsdManager.PROTOCOL_DNS_SD,
        listener
      )
    }.onFailure { err ->
      _error.value = err.message ?: "Unable to start discovery"
      discoveryListener = null
    }
  }

  private fun resolve(manager: NsdManager, info: NsdServiceInfo) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val cb = object : NsdManager.ServiceInfoCallback {
        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
        override fun onServiceUpdated(updated: NsdServiceInfo) {
          val host = updated.hostAddresses.firstOrNull { !it.isLoopbackAddress }?.hostAddress
            ?: return
          upsertDiscovered(updated, host)
        }
        override fun onServiceLost() = Unit
        override fun onServiceInfoCallbackUnregistered() = Unit
      }
      activeServiceCallbacks[info.serviceName] = cb
      runCatching { manager.registerServiceInfoCallback(info, callbackExecutor, cb) }
    } else {
      @Suppress("DEPRECATION")
      runCatching {
        manager.resolveService(info, object : NsdManager.ResolveListener {
          override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
          override fun onServiceResolved(resolved: NsdServiceInfo) {
            val host = resolved.host?.hostAddress ?: return
            upsertDiscovered(resolved, host)
          }
        })
      }
    }
  }

  private fun upsertDiscovered(info: NsdServiceInfo, host: String) {
    val tvIdAttr = info.attributes["tvId"]?.decodeToString().orEmpty()
    val tvNameAttr = info.attributes["tvName"]?.decodeToString()
      ?.takeIf { it.isNotBlank() }
      ?: info.serviceName.removePrefix(ProtocolConstants.NSD_SERVICE_NAME_PREFIX)
    val item = DiscoveredTv(
      serviceName = info.serviceName,
      tvName = tvNameAttr,
      host = host,
      port = info.port,
      tvId = tvIdAttr
    )
    _devices.update { current ->
      val filtered = current.filterNot {
        it.serviceName == item.serviceName || (it.tvId.isNotBlank() && it.tvId == item.tvId)
      }
      filtered + item
    }
  }

  fun clearDevices() {
    _devices.value = emptyList()
  }

  fun stopDiscovery() {
    val manager = nsdManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && manager != null) {
      activeServiceCallbacks.values.forEach { cb ->
        runCatching { manager.unregisterServiceInfoCallback(cb) }
      }
      activeServiceCallbacks.clear()
    }
    val listener = discoveryListener ?: return
    discoveryListener = null
    runCatching { manager?.stopServiceDiscovery(listener) }
    _isScanning.value = false
  }
}
