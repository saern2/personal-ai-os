package com.personalaios.app.data.profile

import android.content.Context
import com.personalaios.app.data.remote.OsJson

object ProfileLoader {
    private const val ASSET = "operating_profile.json"

    /** Reads the bundled profile; falls back to built-in defaults if the asset is unreadable. */
    fun load(context: Context): OperatingProfile = runCatching {
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        parse(text)
    }.getOrElse { OperatingProfile() }

    fun parse(text: String): OperatingProfile = OsJson.decodeFromString(OperatingProfile.serializer(), text)
}
