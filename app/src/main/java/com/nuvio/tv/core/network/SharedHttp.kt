package com.nuvio.tv.core.network

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * The one client every ordinary request is built from: features share its connections, threads and security set-up
 * instead of each keeping their own, and keep their own time limits and settings.
 *
 * Each client waits in a queue of its own, so a service that doesn't answer never holds up another feature. Kept apart
 * on purpose: the players, the VPN's routing, pictures, and anything that runs a plugin's code.
 */
object SharedHttp {
    /** More than OkHttp's usual 5, because the whole app shares them. */
    private const val IDLE_CONNECTIONS = 12
    private const val KEEP_ALIVE_MINUTES = 5L

    private val base: OkHttpClient by lazy {
        OkHttpClient.Builder().connectionPool(ConnectionPool(IDLE_CONNECTIONS, KEEP_ALIVE_MINUTES, TimeUnit.MINUTES)).build()
    }

    /** Starts a feature's own client on the shared connections; use it instead of `OkHttpClient.Builder()`. */
    fun builder(): OkHttpClient.Builder = base.newBuilder().dispatcher(queue())

    /** A waiting line of its own on the shared threads, for a client made from another one that may be slow. */
    fun queue(): Dispatcher = Dispatcher(base.dispatcher.executorService)
}
