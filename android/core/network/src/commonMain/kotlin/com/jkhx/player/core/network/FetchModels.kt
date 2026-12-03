package com.jkhx.player.core.network

data class FetchRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val timeoutMs: Long = 15000L
)

data class FetchResponse(
    val status: Int,
    val ok: Boolean,
    val statusText: String,
    val headers: Map<String, String>,
    val body: String
)
