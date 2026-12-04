package com.bymevpn.trafficprobe

/**
 * Runs in a fresh process so Android resolves the app UID's default Network
 * after VPN establishment, rather than reusing a process started beforehand.
 */
class FreshProbeActivity : ProbeActivity()
