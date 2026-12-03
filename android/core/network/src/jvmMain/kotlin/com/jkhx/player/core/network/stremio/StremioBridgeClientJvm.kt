package com.jkhx.player.core.network.stremio

import com.jkhx.player.core.network.createKtorClientFromOkHttp
import okhttp3.OkHttpClient

fun StremioBridgeClient(client: OkHttpClient): StremioBridgeClient =
    StremioBridgeClient(createKtorClientFromOkHttp(client))
