package com.jkhx.player.shared.diagnostics

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.database.entity.FavoriteEntity
import com.jkhx.player.core.model.PluginManifest
import com.jkhx.player.core.network.stremio.StremioBridgeClient
import com.jkhx.player.plugin.manager.stremio.StremioPluginWrapper
import com.jkhx.player.plugin.runtime.QuickJsRuntime
import com.jkhx.player.plugin.runtime.createDefaultWebviewSniffer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

expect fun getPlatformDatabase(): AppDatabase?

data class SelfTestReport(
    val passed: Boolean,
    val summary: String
)

object CoreSelfTestRunner {
    suspend fun runAll(): SelfTestReport = withContext(Dispatchers.IO) {
        val results = mutableListOf<String>()
        var allPassed = true
        var cinemetaManifest: com.jkhx.player.core.model.stremio.StremioManifest? = null
        val stremioClient = StremioBridgeClient()

        // 1. SettingsStore (NSUserDefaults / SharedPreferences)
        runCatching {
            val testKey = "jkhx_phase1_selftest_key"
            val testVal = "ok_phase1"
            SettingsStore.putString(testKey, testVal)
            val readBack = SettingsStore.getString(testKey, "")
            SettingsStore.remove(testKey)
            check(readBack == testVal) { "Expected '$testVal', got '$readBack'" }
            JkhxLogger.info("App", "[SelfTest 1/6] SettingsStore PASS")
            results.add("1. SettingsStore: PASS")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("App", "[SelfTest 1/6] SettingsStore FAIL: ${err.message}")
            results.add("1. SettingsStore: FAIL (${err.message})")
        }

        // 2. Ktor Network (Cinemeta Manifest)
        runCatching {
            val manifest = stremioClient.fetchManifest(StremioBridgeClient.OFFICIAL_CINEMETA_URL)
            check(manifest.id.isNotBlank() && manifest.name.isNotBlank()) { "Invalid manifest" }
            cinemetaManifest = manifest
            JkhxLogger.info("Network", "[SelfTest 2/6] Ktor Cinemeta PASS: ${manifest.name} v${manifest.version}")
            results.add("2. Ktor Network: PASS (${manifest.name} v${manifest.version})")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("Network", "[SelfTest 2/6] Ktor Network FAIL: ${err.message}")
            results.add("2. Ktor Network: FAIL (${err.message})")
        }

        // 3. Room KMP SQLite (Insert -> Read -> Delete)
        runCatching {
            val db = requireNotNull(getPlatformDatabase()) { "Platform AppDatabase unavailable" }
            val testId = "selftest:phase1"
            val entity = FavoriteEntity(
                id = testId,
                providerId = "selftest",
                movieSlug = "phase1",
                movieName = "Phase 1 Self-Test"
            )
            val favDao = db.favoriteDao()
            favDao.insert(entity)
            val list = favDao.getAllFavoritesSync()
            check(list.any { it.id == testId }) { "Inserted FavoriteEntity not found" }
            favDao.delete(testId)
            JkhxLogger.info("App", "[SelfTest 3/6] Room KMP SQLite PASS")
            results.add("3. Room KMP SQLite: PASS")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("App", "[SelfTest 3/6] Room KMP SQLite FAIL: ${err.message}")
            results.add("3. Room KMP SQLite: FAIL (${err.message})")
        }

        // 4. QuickJS-NG C99 Sandbox (ES2023 + extractors.unpack + context.fetch)
        runCatching {
            val runtime = QuickJsRuntime()
            try {
                val manifest = PluginManifest(
                    id = "qjs_selftest",
                    name = "QuickJS SelfTest",
                    version = "1.0.0",
                    defaultDomain = "https://v3-cinemeta.strem.io"
                )
                val jsScript = """
                    export default {
                        getHome: async function() {
                            const unpacked = globalThis.extractors.unpack("eval(function(p,a,c,k,e,r){return p}('0 1',2,2,'hello|qjs'.split('|')))");
                            const resp = await fetch("https://v3-cinemeta.strem.io/manifest.json");
                            const data = await resp.json();
                            return {
                                sections: [{
                                    title: unpacked + ":" + (data.name || ""),
                                    type: "movie",
                                    slug: "test",
                                    items: []
                                }]
                            };
                        }
                    };
                """.trimIndent()
                val loaded = runtime.loadPlugin(manifest, jsScript)
                val home = loaded.getHome()
                val title = home.sections.firstOrNull()?.title.orEmpty()
                check(title.contains("hello qjs") && title.contains("Cinemeta")) {
                    "Unexpected QuickJS result: $title"
                }
                loaded.close()
                JkhxLogger.info("QuickJS", "[SelfTest 4/6] QuickJS-NG C99 PASS: $title")
                results.add("4. QuickJS-NG C99: PASS ($title)")
            } finally {
                runtime.close()
            }
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("QuickJS", "[SelfTest 4/6] QuickJS-NG C99 FAIL: ${err.message}")
            results.add("4. QuickJS-NG C99: FAIL (${err.message})")
        }

        // 5. Headless WebView Sniffer (1x1 alpha=0.01 + __sniffer_bridge shim)
        runCatching {
            val sniffer = requireNotNull(createDefaultWebviewSniffer()) { "Headless sniffer unavailable" }
            val sniffRes = sniffer.sniff(
                url = "data:text/html;charset=utf-8,%3Chtml%3E%3Cbody%3Esniffer_ok%3C/body%3E%3C/html%3E",
                injectJs = """
                    setTimeout(function() {
                        if (window.__sniffer_bridge) {
                            window.__sniffer_bridge.postMessage(JSON.stringify({ ok: true, href: location.href }));
                        }
                    }, 150);
                """.trimIndent(),
                timeoutMs = 8000L
            )
            check(!sniffRes.isNullOrBlank() && sniffRes.contains("\"ok\":true")) {
                "Unexpected sniff result: $sniffRes"
            }
            JkhxLogger.info("Sniffer", "[SelfTest 5/6] Headless WebView Sniffer PASS")
            results.add("5. Headless Sniffer: PASS")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("Sniffer", "[SelfTest 5/6] Headless WebView Sniffer FAIL: ${err.message}")
            results.add("5. Headless Sniffer: FAIL (${err.message})")
        }

        // 6. StremioPluginWrapper (Catalogs getHome via PluginManager layer)
        runCatching {
            val manifest = cinemetaManifest ?: stremioClient.fetchManifest(StremioBridgeClient.OFFICIAL_CINEMETA_URL)
            val wrapper = StremioPluginWrapper(
                manifest = manifest,
                manifestUrl = StremioBridgeClient.OFFICIAL_CINEMETA_URL,
                client = stremioClient
            )
            val home = wrapper.getHome()
            check(home.sections.isNotEmpty() && home.sections.any { it.items.isNotEmpty() }) {
                "Empty Cinemeta home sections"
            }
            JkhxLogger.info("QuickJS", "[SelfTest 6/6] StremioPluginWrapper PASS (${home.sections.size} sections)")
            results.add("6. StremioWrapper: PASS (${home.sections.size} sections)")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("QuickJS", "[SelfTest 6/6] StremioPluginWrapper FAIL: ${err.message}")
            results.add("6. StremioWrapper: FAIL (${err.message})")
        }

        SelfTestReport(
            passed = allPassed,
            summary = results.joinToString("\n")
        )
    }
}
