/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/homelessbrian/NuvioPlusIPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.tv.settings.sharing

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.float
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Only persistent choices. The music file also contains a local download owner ID. */
internal object MediaSharing {
    const val MUSIC = "media:music"

    fun owns(owner: String) = owner == MUSIC

    private fun field(
        owner: String, key: String, label: String, section: String, type: String, performance: Boolean = false
    ) = SharingField(
        owner, key, label, SharingCategory.MUSIC,
        section, profiled = true, performance = performance, valueType = type
    )

    val fields = listOf(
        field(MUSIC, "audio_quality", "Audio quality", "Audio and playback", "str"),
        field(MUSIC, "autoplay", "Autoplay", "Audio and playback", "b"),
        field(MUSIC, "skip_silence", "Skip silence", "Audio and playback", "b"),
        field(MUSIC, "playback_speed", "Playback speed", "Audio and playback", "f"),
        field(MUSIC, "fade_seconds", "Track transition", "Audio and playback", "i"),
        field(MUSIC, "equalizer_preset", "Equalizer", "Audio and playback", "str", performance = true),
        field(MUSIC, "prefer_addon_sources", "Prefer add-on sources", "Audio and playback", "b"),
        field(MUSIC, "download_quality", "Download quality", "Downloads", "str"),
        field(MUSIC, "wifi_only_downloads", "Wi-Fi only", "Downloads", "b"),
    )

    /** Profile IDs start at 1. Slot 0 is the shared copy and participates in account cleanup. */
    fun file(owner: String, slot: Int): String = when (owner) {
        MUSIC -> "nuvio_music_settings_p$slot"
        else -> error("Unknown media settings owner")
    }

    fun slot(owner: String, key: String, profile: Int, rules: SharingRules): Int {
        require(profile != 0)
        if (profile < 0) return profile // Keep temporary profiles isolated.
        val field = SharingCatalog.byId["$owner/$key"] ?: return profile
        return if (rules.scope(field, profile) == SharingScope.ALL_PROFILES) 0 else profile
    }

    fun store(context: Context, owner: String, slot: Int): SharedPreferences =
        context.getSharedPreferences(file(owner, slot), Context.MODE_PRIVATE)

    fun preferences(context: Context, owner: String, key: String, profile: Int): SharedPreferences =
        store(context, owner, slot(owner, key, profile, SharingPolicy.current))

    private const val SLOWEST_SENT = 0.5f
    private fun speed(field: SharingField, value: JsonElement?) =
        if (field.owner == MUSIC && field.key == "playback_speed") value?.jsonObject?.get("v")?.jsonPrimitive?.floatOrNull else null

    /** [value] as sync sends it: 1.3.0-beta.3 stops syncing altogether when it reads a Music speed under 0.5x. */
    fun sent(field: SharingField, value: JsonElement?): JsonElement? =
        if ((speed(field, value) ?: 1f) < SLOWEST_SENT) SharingValue.encode(SLOWEST_SENT) else value

    /** Whether [incoming] is only how [sent] shows this device's slower Music speed, [here]. */
    fun isOwnSlower(field: SharingField, incoming: JsonElement?, here: JsonElement?): Boolean =
        speed(field, incoming) == SLOWEST_SENT && (speed(field, here) ?: 1f) < SLOWEST_SENT

    fun validate(field: SharingField, value: JsonElement) {
        if (field.key == "playback_speed" || field.key == "last_playback_speed") {
            val speed = value.jsonObject.getValue("v").jsonPrimitive.float
            require(speed in 0.25f..2f) { "Invalid playback speed" }
        }
    }
}
