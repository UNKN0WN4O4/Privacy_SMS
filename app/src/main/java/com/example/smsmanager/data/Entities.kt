package com.example.smsmanager.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "hidden_contacts")
data class HiddenContact(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val systemContactId: Long,
    val name: String,
    val phoneNumber: String,
    val rawDataJson: String // Serialized details (emails, notes, etc.)
)

@Entity(tableName = "whitelisted_numbers")
data class WhitelistedNumber(
    @PrimaryKey val phoneNumber: String,
    val name: String? = null,
    val keyword: String? = null
)
