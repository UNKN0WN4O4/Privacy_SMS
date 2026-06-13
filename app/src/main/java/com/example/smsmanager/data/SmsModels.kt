package com.example.smsmanager.data

data class SmsMessage(
    val id: String,
    val address: String,
    val body: String,
    val date: Long,
    val type: Int, // Telephony.Sms.MESSAGE_TYPE_INBOX or MESSAGE_TYPE_SENT
    val read: Int
)

data class Conversation(
    val address: String,
    val lastMessage: String,
    val date: Long,
    val snippet: String,
    val threadId: Long
)
