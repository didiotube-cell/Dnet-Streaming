package br.com.dnet.tv.data

import android.content.Context

/** Último canal, rota preferida por canal e favoritos — separados por perfil. */
class ProfilePrefs(ctx: Context, private val profileId: String) {
    private val sp = ctx.applicationContext.getSharedPreferences("profile_$profileId", Context.MODE_PRIVATE)

    var lastChannelKey: String?
        get() = sp.getString("last", null)
        set(v) = sp.edit().putString("last", v).apply()

    fun preferredRoute(groupKey: String): Int = sp.getInt("route.$groupKey", -1)
    fun savePreferredRoute(groupKey: String, index: Int) = sp.edit().putInt("route.$groupKey", index).apply()

    fun favorites(): Set<String> = sp.getStringSet("fav", emptySet()).orEmpty().toSet()
    fun toggleFavorite(groupKey: String): Boolean {
        val set = favorites().toMutableSet()          // cópia: nunca mutar o Set devolvido pelo SharedPreferences
        val nowFavorite = if (groupKey in set) { set.remove(groupKey); false } else { set.add(groupKey); true }
        sp.edit().putStringSet("fav", set).apply()
        return nowFavorite
    }
}
