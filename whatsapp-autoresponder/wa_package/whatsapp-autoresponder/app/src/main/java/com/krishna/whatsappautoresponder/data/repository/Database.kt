package com.krishna.whatsappautoresponder.data.repository

import androidx.room.*
import com.krishna.whatsappautoresponder.data.model.ReplyLog
import kotlinx.coroutines.flow.Flow

@Dao
interface ReplyLogDao {
    @Query("SELECT * FROM reply_logs ORDER BY timestamp DESC LIMIT 100")
    fun getAllLogs(): Flow<List<ReplyLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ReplyLog)

    @Query("DELETE FROM reply_logs")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM reply_logs WHERE skipped = 0")
    fun getRepliedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM reply_logs WHERE skipped = 1")
    fun getSkippedCount(): Flow<Int>
}

@Database(entities = [ReplyLog::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun replyLogDao(): ReplyLogDao
}
