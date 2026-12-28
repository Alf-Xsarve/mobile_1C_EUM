package kg.euromashina.mobile.common.connection

import android.content.SharedPreferences

data class ConnectionSettings(val url: String = "", val username: String = "")

/** An address saved before the built-in one was set or changed is replaced once; later choices are kept. */
fun savedUrl(preferences: SharedPreferences): String {
    val builtIn = AccountIdentity.DEVELOPMENT_URL
    if (preferences.getString("built_in_url", null) != builtIn) {
        preferences.edit().putString("built_in_url", builtIn).putString("url", builtIn).apply()
    }
    return preferences.getString("url", builtIn).orEmpty()
}
