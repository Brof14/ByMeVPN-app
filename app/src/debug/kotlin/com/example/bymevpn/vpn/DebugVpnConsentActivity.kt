package com.example.bymevpn.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle

/**
 * Debug-only bridge for instrumentation. VpnService.prepare() is intentionally
 * launched with startActivityForResult so the protected platform confirmation
 * activity receives the calling application package.
 */
class DebugVpnConsentActivity : Activity() {
    companion object {
        private const val REQUEST_VPN_CONSENT = 913
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val consent = VpnService.prepare(this)
        if (consent == null) {
            setResult(RESULT_OK)
            finish()
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(consent, REQUEST_VPN_CONSENT)
    }

    @Deprecated("Required for compatibility with the Android VPN confirmation result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VPN_CONSENT) {
            setResult(resultCode)
            finish()
        }
    }
}
