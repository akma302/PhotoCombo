package com.combo.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "catalogs")
data class CatalogEntity(@PrimaryKey val id: String, val name: String)

@Entity(
    tableName = "catalog_photos",
    primaryKeys = ["catalogId", "photoId"],
    foreignKeys = [
        ForeignKey(CatalogEntity::class, ["id"], ["catalogId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PhotoEntity::class, ["id"], ["photoId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("photoId")],
)
data class CatalogPhotoLink(val catalogId: String, val photoId: String)

@Entity(
    tableName = "catalog_combos",
    primaryKeys = ["catalogId", "comboId"],
    foreignKeys = [
        ForeignKey(CatalogEntity::class, ["id"], ["catalogId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ComboEntity::class, ["id"], ["comboId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("comboId")],
)
data class CatalogComboLink(val catalogId: String, val comboId: String)

data class CatalogWithLinks(
    @Embedded val catalog: CatalogEntity,
    @Relation(
        parentColumn = "id", entityColumn = "catalogId",
        entity = CatalogPhotoLink::class, projection = ["photoId"],
    )
    val photoIds: List<String>,
    @Relation(
        parentColumn = "id", entityColumn = "catalogId",
        entity = CatalogComboLink::class, projection = ["comboId"],
    )
    val comboIds: List<String>,
)

@Dao
interface CatalogDao {
    @Transaction
    @Query("SELECT * FROM catalogs ORDER BY name COLLATE NOCASE, id")
    fun all(): Flow<List<CatalogWithLinks>>

    @Insert
    suspend fun insert(catalog: CatalogEntity)

    @Query("UPDATE catalogs SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM catalogs WHERE id = :id")
    suspend fun delete(id: String)

    // A picker can outlive an original or catalog. Insert only links that still resolve.
    @Query(
        """
        INSERT OR IGNORE INTO catalog_photos (catalogId, photoId)
        SELECT :catalogId, :photoId
        WHERE EXISTS (SELECT 1 FROM catalogs WHERE id = :catalogId)
          AND EXISTS (SELECT 1 FROM photos WHERE id = :photoId)
        """
    )
    suspend fun linkPhoto(catalogId: String, photoId: String)

    @Query(
        """
        INSERT OR IGNORE INTO catalog_combos (catalogId, comboId)
        SELECT :catalogId, :comboId
        WHERE EXISTS (SELECT 1 FROM catalogs WHERE id = :catalogId)
          AND EXISTS (SELECT 1 FROM combos WHERE id = :comboId)
        """
    )
    suspend fun linkCombo(catalogId: String, comboId: String)

    @Query("DELETE FROM catalog_photos WHERE catalogId = :catalogId AND photoId = :photoId")
    suspend fun unlinkPhoto(catalogId: String, photoId: String)

    @Query("DELETE FROM catalog_combos WHERE catalogId = :catalogId AND comboId = :comboId")
    suspend fun unlinkCombo(catalogId: String, comboId: String)
}
