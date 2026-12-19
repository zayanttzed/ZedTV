package com.zedtv.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.zedtv.database.entities.PlaylistEntity
import com.zedtv.database.entities.PlaylistItemEntity
import com.zedtv.database.entities.SavedTvEntity
import com.zedtv.database.entities.SessionLogEntity
import com.zedtv.database.entities.TransferRecordEntity
import com.zedtv.database.entities.TrustedPhoneEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedTvDao {
  @Query("SELECT * FROM saved_tvs ORDER BY lastConnectedMs DESC")
  fun observeAll(): Flow<List<SavedTvEntity>>

  @Query("SELECT * FROM saved_tvs WHERE tvId = :tvId LIMIT 1")
  suspend fun getById(tvId: String): SavedTvEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(tv: SavedTvEntity)

  @Query("UPDATE saved_tvs SET lastConnectedMs = :timestampMs, host = :host, port = :port WHERE tvId = :tvId")
  suspend fun touch(tvId: String, host: String, port: Int, timestampMs: Long)

  @Query("UPDATE saved_tvs SET autoReconnect = :enabled WHERE tvId = :tvId")
  suspend fun setAutoReconnect(tvId: String, enabled: Boolean)

  @Query("DELETE FROM saved_tvs WHERE tvId = :tvId")
  suspend fun deleteById(tvId: String)
}

@Dao
interface TrustedPhoneDao {
  @Query("SELECT * FROM trusted_phones ORDER BY lastSeenMs DESC")
  fun observeAll(): Flow<List<TrustedPhoneEntity>>

  @Query("SELECT * FROM trusted_phones WHERE deviceId = :deviceId LIMIT 1")
  suspend fun getById(deviceId: String): TrustedPhoneEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(phone: TrustedPhoneEntity)

  @Query("UPDATE trusted_phones SET lastSeenMs = :timestampMs WHERE deviceId = :deviceId")
  suspend fun touch(deviceId: String, timestampMs: Long)

  @Query("UPDATE trusted_phones SET blocked = :blocked WHERE deviceId = :deviceId")
  suspend fun setBlocked(deviceId: String, blocked: Boolean)

  @Query("DELETE FROM trusted_phones WHERE deviceId = :deviceId")
  suspend fun deleteById(deviceId: String)

  @Query("DELETE FROM trusted_phones")
  suspend fun deleteAll()
}

@Dao
interface TransferRecordDao {
  @Query("SELECT * FROM transfer_records ORDER BY createdAtMs DESC LIMIT 200")
  fun observeAll(): Flow<List<TransferRecordEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(record: TransferRecordEntity)

  @Query("UPDATE transfer_records SET bytesTransferred = :bytes, status = :status WHERE id = :id")
  suspend fun updateProgress(id: String, bytes: Long, status: String)

  @Query("UPDATE transfer_records SET status = :status, bytesTransferred = :bytes, errorMessage = :error, completedAtMs = :completedAtMs WHERE id = :id")
  suspend fun finish(id: String, status: String, bytes: Long, error: String?, completedAtMs: Long)

  @Query("DELETE FROM transfer_records WHERE id = :id")
  suspend fun deleteById(id: String)

  @Query("DELETE FROM transfer_records")
  suspend fun clearAll()
}

@Dao
interface SessionLogDao {
  @Query("SELECT * FROM session_logs ORDER BY timestampMs DESC LIMIT 150")
  fun observeRecent(): Flow<List<SessionLogEntity>>

  @Insert
  suspend fun insert(log: SessionLogEntity)

  @Query("DELETE FROM session_logs")
  suspend fun clearAll()
}

@Dao
interface PlaylistDao {
  @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
  fun observePlaylists(): Flow<List<PlaylistEntity>>

  @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY orderIndex ASC")
  fun observeItems(playlistId: String): Flow<List<PlaylistItemEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPlaylist(playlist: PlaylistEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertItem(item: PlaylistItemEntity)

  @Query("DELETE FROM playlists WHERE id = :playlistId")
  suspend fun deletePlaylist(playlistId: String)

  @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId")
  suspend fun deleteItemsByPlaylist(playlistId: String)

  @Query("DELETE FROM playlist_items WHERE id = :itemId")
  suspend fun deleteItem(itemId: String)
}
