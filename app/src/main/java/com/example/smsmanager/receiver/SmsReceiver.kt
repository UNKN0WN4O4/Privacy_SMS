package com.example.smsmanager.receiver

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.smsmanager.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_DELIVER_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            val db = AppDatabase.getDatabase(context)
            
            CoroutineScope(Dispatchers.IO).launch {
                for (sms in messages) {
                    val sender = sms.displayOriginatingAddress ?: continue
                    val body = sms.displayMessageBody
                    
                    if (db.smsDao().isAllowed(sender, body)) {
                        Log.d("SmsReceiver", "Allowed message from $sender: $body")
                        // If whitelisted, we should save it to the system provider
                        // so it's visible in our app (and others if we aren't default anymore)
                        saveToSystemProvider(context, sender, body)
                    } else {
                        Log.d("SmsReceiver", "Blocked message from $sender")
                        // Do nothing, thus blocking the message
                    }
                }
            }
        }
    }

    private fun saveToSystemProvider(context: Context, sender: String, body: String) {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, sender)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 0) // 0 for unread
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
        }
        context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values)
    }
}
