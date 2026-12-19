package com.zedtv.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_tvs")
data class SavedTvEntity(
  @PrimaryKey val tvId: String,
  val name: String,
  val host: String,
  val port: Int,
  val authToken: String,
  val fingerprint: String,
  val model: String = "",
  val autoReconnect: Boolean = true,
  val lastConnectedMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "trusted_phones")
data class TrustedPhoneEntity(
  @PrimaryKey val deviceId: String,
  val deviceName: String,
  val model: String = "",
  val authToken: String,
  val fingerprint: String,
  val pairedAtMs: Long = System.currentTimeMillis(),
  val lastSeenMs: Long = System.currentTimeMillis(),
  val blocked: Boolean = false
)

@Entity(tableName = "transfer_records")
data class TransferRecordEntity(
  @PrimaryKey val id: String,
  val direction: String, // UPLOAD | DOWNLOAD
  val fileName: String,
  val mimeType: String,
  val category: String,
  val sizeBytes: Long,
  val bytesTransferred: Long = 0L,
  val status: String, // PENDING | ACTIVE | COMPLETED | FAILED | CANCELLED
  val peerName: String,
  val errorMessage: String? = null,
  val createdAtMs: Long = System.currentTimeMillis(),
  val completedAtMs: Long? = null
)

@Entity(tableName = "session_logs")
data class SessionLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val peerId: String,
  val peerName: String,
  val eventType: String,
  val detail: String,
  val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
  @PrimaryKey val id: String,
  val name: String,
  val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlist_items")
data class PlaylistItemEntity(
  @PrimaryKey val id: String,
  val playlistId: String,
  val title: String,
  val artist: String = "Unknown Artist",
  val album: String = "",
  val sourceUri: String,
  val mimeType: String = "audio/mpeg",
  val durationMs: Long = 0L,
  val orderIndex: Int = 0
)
