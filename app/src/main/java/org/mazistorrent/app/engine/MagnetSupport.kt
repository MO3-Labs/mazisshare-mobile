package org.mazistorrent.app.engine

object MagnetSupport {
    val DEFAULT_TRACKERS: List<String> = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://tracker.moeking.me:6969/announce",
        "udp://tracker.tiny-vps.com:6969/announce",
        "udp://open.demonii.com:1337/announce",
        "http://tracker.openbittorrent.com:80/announce"
    )

    const val DHT_BOOTSTRAP_NODES =
        "router.bittorrent.com:6881,dht.transmissionbt.com:6881,router.utorrent.com:6881,dht.libtorrent.org:25401"

    fun listenInterfaces(port: Int): String {
        val p = if (port in 1..65535) port else 6881
        return "0.0.0.0:$p,[::]:$p,0.0.0.0:0,[::]:0"
    }

    fun isMagnetUri(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.startsWith("magnet:", ignoreCase = true)
    }

    fun mergeTrackers(existing: Collection<String>, extras: Collection<String> = DEFAULT_TRACKERS): List<String> {
        val seen = linkedSetOf<String>()
        existing.forEach { url ->
            val clean = url.trim()
            if (clean.isNotEmpty()) seen.add(clean)
        }
        extras.forEach { url ->
            val clean = url.trim()
            if (clean.isNotEmpty()) seen.add(clean)
        }
        return seen.toList()
    }
}
