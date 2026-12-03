package com.combo.domain

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.combo.core.platform.IdGenerator
import com.combo.data.AppDb
import com.combo.data.CatalogEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed interface CatalogItemRef {
    data class Photo(val photoId: String) : CatalogItemRef
    data class Combo(val comboId: String) : CatalogItemRef
}

data class Catalog(val id: String, val name: String, val items: Set<CatalogItemRef>)

class CatalogRepository(private val db: AppDb, private val ids: IdGenerator) {
    private val dao = db.catalogs()

    fun all(): Flow<List<Catalog>> = dao.all().map { rows ->
        rows.map { row ->
            Catalog(
                row.catalog.id,
                row.catalog.name,
                buildSet {
                    row.photoIds.mapTo(this, CatalogItemRef::Photo)
                    row.comboIds.mapTo(this, CatalogItemRef::Combo)
                },
            )
        }
    }

    suspend fun create(name: String, items: Set<CatalogItemRef> = emptySet()): String {
        val catalog = CatalogEntity(ids.newId(), checkedName(name))
        db.useWriterConnection { writer ->
            writer.immediateTransaction {
                dao.insert(catalog)
                insertLinks(catalog.id, items)
            }
        }
        return catalog.id
    }

    suspend fun rename(id: String, name: String) = dao.rename(id, checkedName(name))

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun link(catalogIds: Set<String>, items: Set<CatalogItemRef>) {
        db.useWriterConnection { writer ->
            writer.immediateTransaction {
                for (catalogId in catalogIds) insertLinks(catalogId, items)
            }
        }
    }

    suspend fun unlink(catalogId: String, item: CatalogItemRef) = when (item) {
        is CatalogItemRef.Photo -> dao.unlinkPhoto(catalogId, item.photoId)
        is CatalogItemRef.Combo -> dao.unlinkCombo(catalogId, item.comboId)
    }

    private suspend fun insertLinks(id: String, items: Set<CatalogItemRef>) {
        for (item in items) {
            when (item) {
                is CatalogItemRef.Photo -> dao.linkPhoto(id, item.photoId)
                is CatalogItemRef.Combo -> dao.linkCombo(id, item.comboId)
            }
        }
    }

    private fun checkedName(name: String): String = name.trim().also { require(it.isNotEmpty()) }
}
