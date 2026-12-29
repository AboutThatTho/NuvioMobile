package com.nuvio.tv.livetv.data

import com.nuvio.tv.core.network.SharedHttp
import okhttp3.OkHttpClient

/**
 * [SharedHttp] with the DNS chosen in the Live TV settings: what Live TV, On Demand, Sports, Calendar and both syncs
 * build their own clients from. A connection is only shared between clients with the same settings for that address
 * (DNS, TLS), so the playlist client's relaxed TLS ([ForgivingTls]) stays with that client.
 * Playback (the VPN client, the player's own connections) is not part of this.
 */
internal object ForkHttp {
    /** Provider clients swap in [ForkDns.provider]. */
    val base: OkHttpClient by lazy { SharedHttp.builder().dns(ForkDns.app).build() }

    /** A client for one feature: the shared connections and threads, with that feature's own settings and queue. */
    fun builder(): OkHttpClient.Builder = base.newBuilder().dispatcher(SharedHttp.queue())
}
