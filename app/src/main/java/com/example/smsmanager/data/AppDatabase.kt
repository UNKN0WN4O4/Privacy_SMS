package com.example.smsmanager.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SmsDao {
    @Query("SELECT * FROM whitelisted_numbers")
    fun getWhitelistedNumbers(): Flow<List<WhitelistedNumber>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addWhitelistedNumber(number: WhitelistedNumber)

    @Delete
    suspend fun removeWhitelistedNumber(number: WhitelistedNumber)

    @Query("SELECT EXISTS(SELECT 1 FROM whitelisted_numbers WHERE phoneNumber = :number OR (keyword IS NOT NULL AND :message LIKE '%' || keyword || '%'))")
    suspend fun isAllowed(number: String, message: String): Boolean

    @Query("SELECT * FROM hidden_contacts")
    fun getHiddenContacts(): Flow<List<HiddenContact>>

    @Insert
    suspend fun addHiddenContact(contact: HiddenContact)

    @Query("DELETE FROM hidden_contacts WHERE id = :id")
    suspend fun deleteHiddenContact(id: Int)
}

@Database(entities = [HiddenContact::class, WhitelistedNumber::class], version = 2)
abstract class AppDatabase : RoomDatabase() {
    abstract fun smsDao(): SmsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "sms_manager_db"
                ).fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
