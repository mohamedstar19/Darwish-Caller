package com.darwishtech.caller

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup

/** Reads the phone's address book. Without permission it is simply empty. */
class Contacts(private val context: Context) {
    val allowed get() = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun nameOf(phone: String): String? {
        if (!allowed) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone))
        return context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    fun all(): List<PhoneName> {
        if (!allowed) return emptyList()
        return context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER, Phone.DISPLAY_NAME), null, null, Phone.DISPLAY_NAME)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(PhoneName(c.getString(0) ?: continue, c.getString(1) ?: continue))
                }
            }
        }.orEmpty()
    }
}
