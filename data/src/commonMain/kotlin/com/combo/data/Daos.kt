package com.combo.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pending_photo_deletions")
data class PendingPhotoDeletion(@PrimaryKey val photoId: String, val fileName: String)

@Dao
interface PhotoDao {
    @Query("SELECT * FROM photos ORDER BY importedAt DESC")
    fun all(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun get(id: String): PhotoEntity?

    @Query("SELECT * FROM photos WHERE sha256 = :hash LIMIT 1")
    suspend fun findByHash(hash: String): PhotoEntity?

    @Insert
    suspend fun insert(p: PhotoEntity)

    @Delete
    suspend fun delete(p: PhotoEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM combo_items WHERE photoId = :photoId)")
    suspend fun isUsedInCombo(photoId: String): Boolean

    @Insert
    suspend fun enqueueDeletion(deletion: PendingPhotoDeletion)

    @Query("SELECT * FROM pending_photo_deletions")
    suspend fun pendingDeletions(): List<PendingPhotoDeletion>

    @Query("DELETE FROM pending_photo_deletions WHERE photoId = :photoId")
    suspend fun finishDeletion(photoId: String)

    /** Commit the file cleanup record together with removal of the original and its links. */
    @Transaction
    suspend fun deleteOriginal(id: String): Boolean {
        val photo = get(id) ?: return true
        if (isUsedInCombo(id)) return false
        enqueueDeletion(PendingPhotoDeletion(id, photo.fileName))
        delete(photo)
        return true
    }
}

@Dao
interface ComboDao {
    @Transaction
    @Query("SELECT * FROM combos ORDER BY updatedAt DESC")
    fun all(): Flow<List<ComboWithItems>>

    @Transaction
    @Query("SELECT * FROM combos WHERE id = :id")
    suspend fun get(id: String): ComboWithItems?

    @Upsert
    suspend fun upsert(combo: ComboEntity)

    @Query("DELETE FROM combo_items WHERE comboId = :comboId")
    suspend fun deleteItems(comboId: String)

    @Insert
    suspend fun insertItems(items: List<ComboItemEntity>)

    @Query("DELETE FROM combos WHERE id = :comboId")
    suspend fun delete(comboId: String)
}
