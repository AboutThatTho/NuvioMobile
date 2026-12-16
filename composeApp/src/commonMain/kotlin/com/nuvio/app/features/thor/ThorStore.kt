package com.nuvio.app.features.thor

/** Small key/value storage for the Thor features, provided by the platform at startup. */
object ThorStore {
    interface Backend {
        fun get(key: String): String?
        fun put(key: String, value: String)
    }

    var backend: Backend? = null
        private set

    fun install(backend: Backend) {
        this.backend = backend
        DubPreference.load()
        MyChannels.load()
        Nuvitars.load()
        com.nuvio.app.features.radio.Radio.load()
    }

    fun get(key: String): String? = backend?.get(key)
    fun put(key: String, value: String) {
        backend?.put(key, value)
    }
}
