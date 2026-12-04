package com.shenal.studyyoubitch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.edit

/** The two call shortcuts on screen 1. */
enum class Parent(val key: String, val placeholder: String) {
    MOM("mom", "Mom"),
    DAD("dad", "Dad"),
}

/**
 * Remembers which contact is Mom and which is Dad.
 * It stores a "lookup link" to the contact, not the number, so if the number
 * changes in Contacts, the shortcut uses the new number automatically.
 */
class ParentStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("parents", Context.MODE_PRIVATE)

    fun lookupUri(p: Parent): Uri? = prefs.getString("${p.key}_uri", null)?.let(Uri::parse)

    fun displayName(p: Parent): String = prefs.getString("${p.key}_name", null) ?: p.placeholder

    /** Called with the contact picked in the Contacts picker. */
    fun save(p: Parent, pickedContact: Uri) {
        val resolver = context.contentResolver
        val lookup = ContactsContract.Contacts.getLookupUri(resolver, pickedContact) ?: return
        val name = resolver.query(
            pickedContact, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        prefs.edit {
            putString("${p.key}_uri", lookup.toString())
            putString("${p.key}_name", name ?: p.placeholder)
        }
    }

    /** Finds the contact's current number (default number first). Null if none. */
    fun currentNumber(p: Parent): String? {
        val resolver = context.contentResolver
        val lookup = lookupUri(p) ?: return null
        val contactUri = ContactsContract.Contacts.lookupContact(resolver, lookup) ?: return null
        val contactId = resolver.query(
            contactUri, arrayOf(ContactsContract.Contacts._ID), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return null

        return resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC, " +
                "${ContactsContract.CommonDataKinds.Phone.IS_PRIMARY} DESC",
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }
}

/** Starts the phone call straight away (no dialler screen to confirm). */
fun callNow(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
