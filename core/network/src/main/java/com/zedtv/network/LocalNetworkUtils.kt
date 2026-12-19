package com.zedtv.network

import com.zedtv.common.NetworkValidators
import java.net.Inet4Address
import java.net.NetworkInterface

data class LocalInterfaceInfo(
  val interfaceName: String,
  val ipAddress: String,
  val isPrivateLan: Boolean
)

object LocalNetworkUtils {
  fun getLocalIpv4Addresses(): List<LocalInterfaceInfo> {
    val results = mutableListOf<LocalInterfaceInfo>()
    runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
      while (interfaces.hasMoreElements()) {
        val ni = interfaces.nextElement()
        if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
        val addrs = ni.inetAddresses
        while (addrs.hasMoreElements()) {
          val addr = addrs.nextElement()
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            val host = addr.hostAddress ?: continue
            results.add(
              LocalInterfaceInfo(
                interfaceName = ni.name,
                ipAddress = host,
                isPrivateLan = NetworkValidators.isPrivateLanIpv4(host)
              )
            )
          }
        }
      }
    }
    return results.sortedByDescending {
      val name = it.interfaceName.lowercase()
      when {
        name.startsWith("wlan") || name.startsWith("wifi") -> 3
        name.startsWith("eth") || name.startsWith("en") -> 2
        it.isPrivateLan -> 1
        else -> 0
      }
    }
  }

  fun primaryLanIp(): String =
    getLocalIpv4Addresses().firstOrNull { it.isPrivateLan }?.ipAddress
      ?: getLocalIpv4Addresses().firstOrNull()?.ipAddress
      ?: "127.0.0.1"
}
