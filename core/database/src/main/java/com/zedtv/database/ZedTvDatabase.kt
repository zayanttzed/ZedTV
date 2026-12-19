package com.zedtv.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.zedtv.database.dao.PlaylistDao
import com.zedtv.database.dao.SavedTvDao
import com.zedtv.database.dao.SessionLogDao
import com.zedtv.database.dao.TransferRecordDao
import com.zedtv.database.dao.TrustedPhoneDao
import com.zedtv.database.entities.PlaylistEntity
import com.zedtv.database.entities.PlaylistItemEntity
import com.zedtv.database.entities.SavedTvEntity
import com.zedtv.database.entities.SessionLogEntity
import com.zedtv.database.entities.TransferRecordEntity
import com.zedtv.database.entities.TrustedPhoneEntity

@Database(
  entities = [
    SavedTvEntity::class,
    TrustedPhoneEntity::class,
    TransferRecordEntity::class,
    SessionLogEntity::class,
    PlaylistEntity::class,
    PlaylistItemEntity::class
  ],
  version = 1,
  exportSchema = false
)
abstract class ZedTvDatabase : RoomDatabase() {
  abstract fun savedTvDao(): SavedTvDao
  abstract fun trustedPhoneDao(): TrustedPhoneDao
  abstract fun transferRecordDao(): TransferRecordDao
  abstract fun sessionLogDao(): SessionLogDao
  abstract fun playlistDao(): PlaylistDao

  companion object {
    @Volatile
    private var instance: ZedTvDatabase? = null

    fun getInstance(context: Context, dbName: String = "zedtv_local.db"): ZedTvDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          ZedTvDatabase::class.java,
          dbName
        ).fallbackToDestructiveMigration(dropAllTables = false)
          .build()
          .also { instance = it }
      }
    }
  }
}
