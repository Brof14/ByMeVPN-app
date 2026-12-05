package com.example.bymevpn.vpn

/**
 * Local virtual connection profiles. The selected profile is independent of the
 * backend API version: /servers continues to provide physical nodes and metadata.
 */
enum class VpnProfileMode(val storageId: String) {
    FASTEST("fastest"),
    MOBILE("mobile"),
    AD_FREE("ad_free");

    companion object {
        fun fromStorageId(value: String?): VpnProfileMode =
            values().firstOrNull { it.storageId == value?.trim()?.lowercase() } ?: FASTEST
    }
}
