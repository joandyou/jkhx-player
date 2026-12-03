package com.jkhx.player.shared.diagnostics

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.database.entity.FavoriteEntity
import com.jkhx.player.core.network.stremio.StremioBridgeClient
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

        // 1. SettingsStore (NSUserDefaults / SharedPreferences)
        runCatching {
            val testKey = "jkhx_phase1_selftest_key"
            val testVal = "ok_phase1"
            SettingsStore.putString(testKey, testVal)
            val readBack = SettingsStore.getString(testKey, "")
            SettingsStore.remove(testKey)
            check(readBack == testVal) { "Expected '$testVal', got '$readBack'" }
            JkhxLogger.info("App", "[SelfTest 1/3] SettingsStore PASS")
            results.add("1. SettingsStore: PASS")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("App", "[SelfTest 1/3] SettingsStore FAIL: ${err.message}")
            results.add("1. SettingsStore: FAIL (${err.message})")
        }

        // 2. Ktor Network (Cinemeta Manifest)
        runCatching {
            val client = StremioBridgeClient()
            val manifest = client.fetchManifest(StremioBridgeClient.OFFICIAL_CINEMETA_URL)
            check(manifest.id.isNotBlank() && manifest.name.isNotBlank()) { "Invalid manifest" }
            JkhxLogger.info("Network", "[SelfTest 2/3] Ktor Cinemeta PASS: ${manifest.name} v${manifest.version}")
            results.add("2. Ktor Network: PASS (${manifest.name} v${manifest.version})")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("Network", "[SelfTest 2/3] Ktor Network FAIL: ${err.message}")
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
            JkhxLogger.info("App", "[SelfTest 3/3] Room KMP SQLite PASS")
            results.add("3. Room KMP SQLite: PASS")
        }.onFailure { err ->
            allPassed = false
            JkhxLogger.error("App", "[SelfTest 3/3] Room KMP SQLite FAIL: ${err.message}")
            results.add("3. Room KMP SQLite: FAIL (${err.message})")
        }

        SelfTestReport(
            passed = allPassed,
            summary = results.joinToString("\n")
        )
    }
}
