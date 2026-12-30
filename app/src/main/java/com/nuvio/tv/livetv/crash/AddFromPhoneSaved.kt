package com.nuvio.tv.livetv.crash

import com.nuvio.tv.livetv.data.GuideUploads
import com.nuvio.tv.livetv.model.EpgSource
import com.nuvio.tv.livetv.model.PlaylistSource

/**
 * A playlist, login, portal or guide already on this TV, as [AddFromPhoneServer]'s page may see it.
 * [values]: what the form is filled in with, by field. [hidden]: fields that hold a login (passwords,
 * links, a portal's MAC address). Those never leave the TV: the page shows them empty, and left
 * empty they stay as they are.
 */
internal data class SavedOnTv(
    val id: String,
    val kind: String,
    val name: String,
    val values: Map<String, String>,
    val hidden: Set<String>,
    val live: Boolean = true,
    val sports: Boolean = false,
    val guide: Boolean = true,
    val vod: Boolean = true
)

/** What the phone can edit: everything the TV has its own form for (not add-on lists or uploaded guide files). */
internal fun savedOnTv(playlists: List<PlaylistSource>, guides: List<EpgSource>): List<SavedOnTv> =
    playlists.filterNot { it.isAddon }.map { p ->
        val stalker = p.stalkerConfig
        val (kind, values, logins) = when {
            p.isStalker -> Triple(
                "stalker",
                mapOf("portal" to stalker?.portalUrl.orEmpty(), "suser" to stalker?.username.orEmpty(),
                    "tz" to stalker?.timezone.orEmpty(), "lang" to stalker?.language.orEmpty()),
                mapOf("mac" to stalker?.mac, "spass" to stalker?.password, "serial" to stalker?.serialNumber,
                    "devid" to stalker?.deviceId, "devid2" to stalker?.deviceId2, "sig" to stalker?.signature)
            )
            p.isXtream -> Triple(
                "xtream",
                mapOf("server" to p.xtreamServer, "user" to p.xtreamUsername, "ua" to p.userAgent,
                    "backup" to p.xtreamBackupHosts.joinToString(",\n")),
                mapOf("pass" to p.xtreamPassword)
            )
            else -> Triple("m3u", mapOf("ua" to p.userAgent), mapOf("url" to p.url))
        }
        SavedOnTv(p.id, kind, p.name, values, logins.filterValues { !it.isNullOrBlank() }.keys,
            live = p.importLive, sports = p.sportsOnly, guide = p.useEmbeddedEpg, vod = p.importVod)
    } + guides.filterNot { GuideUploads.isUpload(it.url) }.map {
        SavedOnTv(it.id, "epg", it.name, mapOf("ua" to it.userAgent), setOf("url"))
    }

/** This playlist with the phone's changes, like the TV's own edit form saves them. Fields left empty that hold a login keep it. */
internal fun PlaylistSource.editedFromPhone(e: AddFromPhoneServer.Entry): PlaylistSource {
    val changed = copy(name = e.name.ifBlank { name }, useEmbeddedEpg = e.useGuide, importVod = e.includeVod, sportsOnly = e.sportsOnly)
    return when {
        isStalker -> {
            val old = stalkerConfig
            val new = e.stalker ?: return this
            changed.copy(sourceType = "stalker", importLive = e.includeLive, stalkerConfig = new.copy(
                mac = new.mac.ifBlank { old?.mac.orEmpty() },
                password = new.password.ifBlank { old?.password.orEmpty() },
                serialNumber = new.serialNumber.ifBlank { old?.serialNumber.orEmpty() },
                deviceId = new.deviceId.ifBlank { old?.deviceId.orEmpty() },
                deviceId2 = new.deviceId2.ifBlank { old?.deviceId2.orEmpty() },
                signature = new.signature.ifBlank { old?.signature.orEmpty() }
            ))
        }
        isXtream -> changed.copy(
            importLive = e.includeLive, xtreamServer = e.server, xtreamUsername = e.username,
            xtreamPassword = e.password.ifBlank { xtreamPassword }, userAgent = e.userAgent, xtreamBackupHosts = e.backupHosts
        )
        else -> changed.copy(
            url = e.url.ifBlank { url }, userAgent = e.userAgent, vodSwitchSet = vodSwitchSet || e.includeVod != importVod
        )
    }
}

/** This guide with the phone's changes; a link left empty stays as it is. */
internal fun EpgSource.editedFromPhone(e: AddFromPhoneServer.Entry): EpgSource =
    copy(name = e.name.ifBlank { name }, url = e.url.ifBlank { url }, userAgent = e.userAgent)
