package com.nuvio.tv.livetv.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.livetv.model.OwnBackups

/** The backup channels you added yourself, and the matches you said are wrong (see [OwnBackups]); every profile shares them. */
internal object BackupChoiceKeys {
    const val ADDED = "channel_backups"
    const val NOT_SAME = "channel_not_backups"
    val names = setOf(ADDED, NOT_SAME)
    val added = stringPreferencesKey(ADDED)
    val notSame = stringPreferencesKey(NOT_SAME)
}

internal fun LiveTvPreferences.ownBackupsIn(p: Preferences): OwnBackups =
    OwnBackups(decodeListMap(p[BackupChoiceKeys.added]), decodeListMap(p[BackupChoiceKeys.notSame]))

/** Saves [change] and returns what is kept now. */
internal suspend fun LiveTvPreferences.changeOwnBackups(change: (OwnBackups) -> OwnBackups): OwnBackups {
    var now = OwnBackups()
    store.edit { p ->
        now = change(ownBackupsIn(p))
        p[BackupChoiceKeys.added] = encodeListMap(now.added)
        p[BackupChoiceKeys.notSame] = encodeListMap(now.notSame)
    }
    return now
}
