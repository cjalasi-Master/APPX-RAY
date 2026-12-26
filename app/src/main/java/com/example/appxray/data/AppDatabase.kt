package com.example.appxray.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "analysis_records")
data class AnalysisRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val sha256: String,
    val framework: String,
    val dexCount: Int,
    val classCount: Int,
    val endpointCount: Int,
    val sdkCount: Int,
    val findingCount: Int,
    val nativeLibCount: Int,
    val obfuscationPercent: Int,
    val sourceApkPath: String,
    val summaryJson: String,
    val analyzedAtMs: Long
)

@Entity(tableName = "network_events")
data class NetworkEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetPackage: String,
    val protocol: String,
    val destinationIp: String,
    val destinationPort: Int,
    val domain: String?,
    val bytesObserved: Long,
    val timestampMs: Long
)

@Dao
interface AnalysisDao {
    @Query("SELECT * FROM analysis_records ORDER BY analyzedAtMs DESC")
    fun observeAllRecords(): Flow<List<AnalysisRecordEntity>>

    @Query("SELECT * FROM analysis_records WHERE packageName = :pkg ORDER BY analyzedAtMs DESC")
    fun observeRecordsForPackage(pkg: String): Flow<List<AnalysisRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: AnalysisRecordEntity): Long

    @Query("DELETE FROM analysis_records WHERE id = :id")
    suspend fun deleteRecord(id: Long)

    @Query("DELETE FROM analysis_records")
    suspend fun clearAllRecords()

    @Query("SELECT * FROM network_events ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecentNetworkEvents(): Flow<List<NetworkEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNetworkEvent(event: NetworkEventEntity)

    @Query("DELETE FROM network_events")
    suspend fun clearNetworkEvents()
}

@Database(
    entities = [AnalysisRecordEntity::class, NetworkEventEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun analysisDao(): AnalysisDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "appxray_studio.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}

class AnalysisRepository(private val dao: AnalysisDao) {
    val allRecords: Flow<List<AnalysisRecordEntity>> = dao.observeAllRecords()
    val recentNetworkEvents: Flow<List<NetworkEventEntity>> = dao.observeRecentNetworkEvents()

    suspend fun saveRecord(record: AnalysisRecordEntity): Long = dao.insertRecord(record)
    suspend fun deleteRecord(id: Long) = dao.deleteRecord(id)
    suspend fun clearHistory() = dao.clearAllRecords()
    suspend fun logNetworkEvent(event: NetworkEventEntity) = dao.insertNetworkEvent(event)
    suspend fun clearNetworkEvents() = dao.clearNetworkEvents()
}
