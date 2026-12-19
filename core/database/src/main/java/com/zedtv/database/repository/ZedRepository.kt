package com.zedtv.database.repository

import com.zedtv.database.ZedTvDatabase
import com.zedtv.database.entities.PlaylistEntity
import com.zedtv.database.entities.PlaylistItemEntity
import com.zedtv.database.entities.SavedTvEntity
import com.zedtv.database.entities.SessionLogEntity
import com.zedtv.database.entities.TransferRecordEntity
import com.zedtv.database.entities.TrustedPhoneEntity
import kotlinx.coroutines.flow.Flow

class ZedRepository(private val db: ZedTvDatabase) {
  // Saved TVs (Phone side)
  val savedTvs: Flow<List<SavedTvEntity>> = db.savedTvDao().observeAll()
  suspend fun getSavedTv(tvId: String): SavedTvEntity? = db.savedTvDao().getById(tvId)
  suspend fun saveTv(tv: SavedTvEntity) = db.savedTvDao().upsert(tv)
  suspend fun touchTv(tvId: String, host: String, port: Int) =
    db.savedTvDao().touch(tvId, host, port, System.currentTimeMillis())
  suspend fun setTvAutoReconnect(tvId: String, enabled: Boolean) =
    db.savedTvDao().setAutoReconnect(tvId, enabled)
  suspend fun removeTv(tvId: String) = db.savedTvDao().deleteById(tvId)

  // Trusted phones (TV side)
  val trustedPhones: Flow<List<TrustedPhoneEntity>> = db.trustedPhoneDao().observeAll()
  suspend fun getTrustedPhone(deviceId: String): TrustedPhoneEntity? =
    db.trustedPhoneDao().getById(deviceId)
  suspend fun saveTrustedPhone(phone: TrustedPhoneEntity) = db.trustedPhoneDao().upsert(phone)
  suspend fun touchPhone(deviceId: String) =
    db.trustedPhoneDao().touch(deviceId, System.currentTimeMillis())
  suspend fun setPhoneBlocked(deviceId: String, blocked: Boolean) =
    db.trustedPhoneDao().setBlocked(deviceId, blocked)
  suspend fun removeTrustedPhone(deviceId: String) = db.trustedPhoneDao().deleteById(deviceId)
  suspend fun clearTrustedPhones() = db.trustedPhoneDao().deleteAll()

  // Transfer history
  val transfers: Flow<List<TransferRecordEntity>> = db.transferRecordDao().observeAll()
  suspend fun recordTransfer(record: TransferRecordEntity) = db.transferRecordDao().upsert(record)
  suspend fun updateTransferProgress(id: String, bytes: Long, status: String = "ACTIVE") =
    db.transferRecordDao().updateProgress(id, bytes, status)
  suspend fun finishTransfer(id: String, status: String, bytes: Long, error: String? = null) =
    db.transferRecordDao().finish(id, status, bytes, error, System.currentTimeMillis())
  suspend fun deleteTransfer(id: String) = db.transferRecordDao().deleteById(id)
  suspend fun clearTransfers() = db.transferRecordDao().clearAll()

  // Session logs
  val sessionLogs: Flow<List<SessionLogEntity>> = db.sessionLogDao().observeRecent()
  suspend fun logEvent(peerId: String, peerName: String, eventType: String, detail: String) =
    db.sessionLogDao().insert(
      SessionLogEntity(
        peerId = peerId,
        peerName = peerName,
        eventType = eventType,
        detail = detail
      )
    )
  suspend fun clearLogs() = db.sessionLogDao().clearAll()

  // Playlists
  val playlists: Flow<List<PlaylistEntity>> = db.playlistDao().observePlaylists()
  fun observePlaylistItems(playlistId: String): Flow<List<PlaylistItemEntity>> =
    db.playlistDao().observeItems(playlistId)
  suspend fun savePlaylist(playlist: PlaylistEntity) = db.playlistDao().upsertPlaylist(playlist)
  suspend fun addPlaylistItem(item: PlaylistItemEntity) = db.playlistDao().upsertItem(item)
  suspend fun deletePlaylist(playlistId: String) {
    db.playlistDao().deleteItemsByPlaylist(playlistId)
    db.playlistDao().deletePlaylist(playlistId)
  }
  suspend fun deletePlaylistItem(itemId: String) = db.playlistDao().deleteItem(itemId)
}
