package pt.francisco.reelsblocker

import android.content.Context

/** Definições guardadas no telemóvel (nada sai do dispositivo). */
object Prefs {
    private const val FILE = "reels_blocker"

    const val INSTAGRAM = "block_instagram"
    const val YOUTUBE = "block_youtube"
    const val FACEBOOK = "block_facebook"
    const val TIKTOK = "block_tiktok"
    const val BLOCKED_COUNT = "blocked_count"

    private val defaults = mapOf(
        INSTAGRAM to true,
        YOUTUBE to true,
        FACEBOOK to true,
        TIKTOK to true,
    )

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isOn(ctx: Context, key: String) = sp(ctx).getBoolean(key, defaults[key] ?: true)

    fun set(ctx: Context, key: String, value: Boolean) =
        sp(ctx).edit().putBoolean(key, value).apply()

    fun blockedCount(ctx: Context) = sp(ctx).getInt(BLOCKED_COUNT, 0)

    fun incrementBlocked(ctx: Context) =
        sp(ctx).edit().putInt(BLOCKED_COUNT, blockedCount(ctx) + 1).apply()
}
