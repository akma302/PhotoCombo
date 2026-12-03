package com.combo.feature.library.catalogs

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.combo.data.ComboWithItems
import com.combo.data.PhotoEntity
import com.combo.domain.Catalog
import com.combo.domain.CatalogItemRef
import com.combo.domain.CatalogRepository
import com.combo.domain.ComboRepository
import com.combo.domain.DeleteResult
import com.combo.domain.GalleryKind
import com.combo.domain.GallerySettingsRepository
import com.combo.domain.PhotoRepository
import com.combo.domain.image.ThumbnailSource
import com.combo.ui.common.GalleryScaleState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface CatalogMedia {
    val ref: CatalogItemRef
    val listedAt: Long

    data class Photo(val photo: PhotoEntity) : CatalogMedia {
        override val ref = CatalogItemRef.Photo(photo.id)
        override val listedAt = photo.importedAt
    }

    data class Combo(val combo: ComboWithItems) : CatalogMedia {
        override val ref = CatalogItemRef.Combo(combo.combo.id)
        override val listedAt = combo.combo.updatedAt
    }
}

internal data class CatalogLibrary(
    val catalogs: List<Catalog>,
    val photos: Map<String, PhotoEntity>,
    val media: List<CatalogMedia>,
    val byRef: Map<CatalogItemRef, CatalogMedia> = media.associateBy { it.ref },
) {
    fun contents(catalog: Catalog): List<CatalogMedia> =
        catalog.items.mapNotNull(byRef::get).sortedByDescending { it.listedAt }

    fun linkedCatalogs(ref: CatalogItemRef): Int = catalogs.count { ref in it.items }

    fun combosUsing(ref: CatalogItemRef.Photo): List<String> =
        media.filterIsInstance<CatalogMedia.Combo>()
            .filter { combo -> combo.combo.items.any { it.photoId == ref.photoId } }
            .map { it.combo.combo.name }
}

class CatalogsViewModel(
    private val catalogs: CatalogRepository,
    private val photoRepo: PhotoRepository,
    private val comboRepo: ComboRepository,
    private val thumbnails: ThumbnailSource,
    settingsRepository: GallerySettingsRepository,
) : ViewModel() {
    internal val galleryScale = GalleryScaleState(viewModelScope, settingsRepository, GalleryKind.Catalogs)

    internal val library = combine(catalogs.all(), photoRepo.all(), comboRepo.all()) { rows, photos, combos ->
        CatalogLibrary(rows, photos.associateBy { it.id }, photos.map(CatalogMedia::Photo) + combos.map(CatalogMedia::Combo))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _selectedId = MutableStateFlow<String?>(null)
    internal val selectedId = _selectedId.asStateFlow()
    private val _busy = MutableStateFlow(false)
    internal val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    internal val message = _message.asStateFlow()

    internal fun select(id: String?) {
        _selectedId.value = id
        dismissMessage()
    }

    internal fun dismissMessage() {
        _message.value = null
    }

    internal suspend fun thumbnail(id: String): ImageBitmap? = thumbnails.load(id)

    internal fun create(name: String, items: Set<CatalogItemRef>, open: Boolean, onDone: () -> Unit) = operation {
        val id = catalogs.create(name, items)
        if (open) select(id)
        onDone()
    }

    internal fun rename(id: String, name: String, onDone: () -> Unit) = operation {
        catalogs.rename(id, name)
        onDone()
    }

    internal fun deleteCatalog(id: String, onDone: () -> Unit) = operation {
        catalogs.delete(id)
        if (_selectedId.value == id) select(null)
        onDone()
    }

    internal fun link(ids: Set<String>, items: Set<CatalogItemRef>, onDone: () -> Unit) = operation {
        catalogs.link(ids, items)
        onDone()
    }

    internal fun unlink(id: String, ref: CatalogItemRef) = operation {
        catalogs.unlink(id, ref)
        _message.value = "Removed from this catalog."
    }

    internal fun deleteOriginal(ref: CatalogItemRef, onDone: () -> Unit) = operation {
        _message.value = when (ref) {
            is CatalogItemRef.Photo -> when (photoRepo.delete(ref.photoId)) {
                DeleteResult.DELETED -> "Original deleted."
                DeleteResult.BLOCKED_IF_USED_IN_COMBO -> "This photo is used in a combo and cannot be deleted."
                DeleteResult.FILE_CLEANUP_PENDING -> "Original removed from the library. File cleanup will be retried."
            }
            is CatalogItemRef.Combo -> {
                comboRepo.delete(ref.comboId)
                "Original deleted."
            }
        }
        onDone()
    }

    private fun operation(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        dismissMessage()
        viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _message.value = "Could not complete the catalog action. Try again."
            } finally {
                _busy.value = false
            }
        }
    }
}
