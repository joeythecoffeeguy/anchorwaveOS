package com.prism.music.data.anchorwave

import com.prism.music.data.prefs.MenuAction

/**
 * Prism's features that Anchorwave does not use. Nothing was deleted: each one is switched off here, and its code is
 * still in the app. To bring one back, change its line to `true` (and see HIDDEN.md for where each one shows up).
 */
object Features {
    /** Prism's welcome tour, "What's new" pager and Guide. */
    const val PRISM_TOUR = false
    /** Prism's donation asks ("Support", "I've supported", Supporters). */
    const val DONATION_ASKS = false
    /** "Check for updates", which asks GitHub about Prism's releases. */
    const val UPDATE_CHECK = false
    /** The design gallery (a developer page). */
    const val DESIGN_GALLERY = false
    /** The "Is playback working?" self-test and the playback diagnostics log (written for YouTube errors). */
    const val PLAYBACK_DIAGNOSTICS = false
    /** Lyrics, Sing, translation and the lyric styles. */
    const val LYRICS = false
    /** Music videos and Canvas (animated covers). */
    const val VIDEO_AND_CANVAS = false
    /** DJ mode and radio / automatic similar-song playback. */
    const val DJ_AND_RADIO = false
    /** Playing on a speaker or TV (cast). */
    const val CAST = false

    /** What the ⋯ menu of a talk offers. Everything else is hidden for talks; see PlayerOptions.kt. */
    val TALK_MENU: Set<MenuAction> = setOf(
        MenuAction.NOTE_HERE, MenuAction.ADD_TO_PLAYLIST, MenuAction.TALK_SUMMARY, MenuAction.DOWNLOAD, MenuAction.SLEEP, MenuAction.SPEED_PITCH, MenuAction.OPEN_QUEUE,
    )
}
