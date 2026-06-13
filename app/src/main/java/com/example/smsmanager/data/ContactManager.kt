package com.example.smsmanager.data

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import com.example.smsmanager.data.HiddenContact
import org.json.JSONObject

class ContactManager(private val context: Context) {

    private val db = AppDatabase.getDatabase(context).smsDao()

    suspend fun hideContact(contactId: Long) {
        val resolver = context.contentResolver
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?"
        val selectionArgs = arrayOf(contactId.toString())

        resolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                val number = cursor.getString(1)

                // For simplicity, we just save name and number. 
                // In a production app, you'd iterate through all Data rows (Email, Note, etc.)
                val json = JSONObject().apply {
                    put("name", name)
                    put("number", number)
                }

                val hiddenContact = HiddenContact(
                    systemContactId = contactId,
                    name = name,
                    phoneNumber = number,
                    rawDataJson = json.toString()
                )

                // 1. Save to private DB
                db.addHiddenContact(hiddenContact)

                // 2. Delete from system
                val deleteUri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, contactId.toString())
                // Note: Deleting by ID is safer with Lookup URI or Specific URI
                resolver.delete(ContactsContract.RawContacts.CONTENT_URI, 
                    "${ContactsContract.RawContacts.CONTACT_ID} = ?", arrayOf(contactId.toString()))
                
                Log.d("ContactManager", "Hidden contact: $name")
            }
        }
    }

    suspend fun restoreContact(hiddenContact: HiddenContact) {
        val ops = ArrayList<ContentProviderOperation>()

        ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .build())

        ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, hiddenContact.name)
            .build())

        ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, hiddenContact.phoneNumber)
            .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
            .build())

        try {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            // Remove from private DB
            db.deleteHiddenContact(hiddenContact.id)
            Log.d("ContactManager", "Restored contact: ${hiddenContact.name}")
        } catch (e: Exception) {
            Log.e("ContactManager", "Failed to restore contact", e)
        }
    }
}
