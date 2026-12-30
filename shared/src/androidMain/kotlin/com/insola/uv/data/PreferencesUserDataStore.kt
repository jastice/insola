package com.insola.uv.data

import android.content.Context

private const val KEY = "user_data"

/** Keeps the user's entries in the app's private preferences. */
fun preferencesUserDataStore(context: Context): UserDataStore {
    val preferences = context.applicationContext.getSharedPreferences("insola", Context.MODE_PRIVATE)
    return JsonUserDataStore(
        read = { preferences.getString(KEY, null) },
        write = { preferences.edit().putString(KEY, it).apply() },
    )
}
