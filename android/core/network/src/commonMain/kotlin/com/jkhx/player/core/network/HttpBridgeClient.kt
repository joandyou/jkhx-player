package com.jkhx.player.core.network

expect class HttpBridgeClient() {
    fun cancelCalls(pluginId: String)
    fun cancelAllCalls()
    suspend fun execute(pluginId: String, request: FetchRequest): FetchResponse

    companion object {
        fun notifyProxyChanged()
    }
}
