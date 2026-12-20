package com.jkhx.player.plugin.cloudstream

import kotlinx.serialization.Serializable

@Serializable
data class Cs3RepoManifest(
    val name: String,
    val description: String? = null,
    val iconUrl: String? = null,
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList()
)

@Serializable
data class Cs3SitePlugin(
    val url: String,
    val status: Int = 1,
    val version: Int = 1,
    val apiVersion: Int = 1,
    val name: String,
    val internalName: String,
    val authors: List<String> = emptyList(),
    val description: String? = null,
    val repositoryUrl: String? = null,
    val tvTypes: List<String>? = null,
    val language: String? = null,
    val iconUrl: String? = null,
    val fileSize: Long? = null,
    val fileHash: String? = null
) {
    val isUtilityPlugin: Boolean
        get() = tvTypes?.all { it.equals("Others", ignoreCase = true) } == true &&
            (internalName.equals("1DPI", ignoreCase = true) || internalName.equals("1Sync", ignoreCase = true))
}

@Serializable
data class SavedCs3Repo(
    val url: String,
    val name: String,
    val iconUrl: String? = null,
    val description: String? = null
)

@Serializable
data class InstalledCs3Plugin(
    val internalName: String,
    val name: String,
    val repoUrl: String,
    val pluginUrl: String,
    val version: Int,
    val filePath: String,
    val iconUrl: String? = null,
    val language: String? = null,
    val isEnabled: Boolean = true
)
