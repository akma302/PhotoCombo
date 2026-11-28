package com.combo.feature.library.catalogs

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.combo.domain.Catalog
import com.combo.domain.CatalogItemRef
import com.combo.ui.common.RegisterBackHandler
import com.combo.ui.common.SavedComboPreview
import com.combo.ui.common.designsystem.components.PcActionGroup
import com.combo.ui.common.designsystem.components.PcButton
import com.combo.ui.common.designsystem.components.PcButtonVariant
import com.combo.ui.common.designsystem.components.PcIconButton
import com.combo.ui.common.designsystem.components.PcOption
import com.combo.ui.common.designsystem.components.PcSegmentedControl
import com.combo.ui.common.designsystem.icons.PcIcons
import com.combo.ui.common.designsystem.primitives.PcIcon
import com.combo.ui.common.designsystem.primitives.PcSurface
import com.combo.ui.common.designsystem.primitives.PcText
import com.combo.ui.common.designsystem.theme.PcTheme
import org.koin.compose.viewmodel.koinViewModel

internal enum class CatalogFilter(val label: String) {
    All("All"), Photos("Photos"), Combos("Combos");

    fun includes(item: CatalogMedia): Boolean = when (this) {
        All -> true
        Photos -> item is CatalogMedia.Photo
        Combos -> item is CatalogMedia.Combo
    }
}

private enum class CatalogDialog { New, Rename, Add, Delete }

@Composable
fun CatalogsScreen(
    onOpen: (CatalogItemRef) -> Unit,
    vm: CatalogsViewModel = koinViewModel(),
) {
    val library by vm.library.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val message by vm.message.collectAsState()
    val busy by vm.busy.collectAsState()
    val catalog = library?.catalogs?.find { it.id == selectedId }
    var filter by remember(selectedId) { mutableStateOf(CatalogFilter.All) }
    var dialog by remember { mutableStateOf<CatalogDialog?>(null) }
    var assignment by remember { mutableStateOf<CatalogItemRef?>(null) }
    var deleting by remember { mutableStateOf<CatalogMedia?>(null) }
    val addFocus = remember { FocusRequester() }
    val closeDialog = { dialog = null }
    RegisterBackHandler(enabled = catalog != null && dialog == null && assignment == null && deleting == null) {
        vm.select(null)
    }

    PcSurface(Modifier.fillMaxSize().testTag("catalogs_screen"), color = PcTheme.colors.workspace) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().padding(PcTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.sm),
            ) {
                if (catalog != null) {
                    PcButton("Catalogs", { vm.select(null) }, variant = PcButtonVariant.Ghost, icon = PcIcons.Back)
                }
                val heading: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.xs)) {
                        PcText(catalog?.name ?: "Catalogs", style = PcTheme.typography.title)
                        val detail = catalog?.summary() ?: library?.let { quantity(it.catalogs.size, "catalog") }
                        if (detail != null) PcText(detail, color = PcTheme.colors.textSecondary)
                    }
                }
                val actions: @Composable () -> Unit = {
                    PcActionGroup {
                        if (catalog == null) {
                            PcButton(
                                "New catalog", { vm.dismissMessage(); dialog = CatalogDialog.New },
                                variant = PcButtonVariant.Primary, icon = PcIcons.Add, enabled = library != null && !busy,
                            )
                        } else {
                            PcButton(
                                "Add items", { vm.dismissMessage(); dialog = CatalogDialog.Add },
                                Modifier.focusRequester(addFocus), variant = PcButtonVariant.Primary,
                                icon = PcIcons.Add, enabled = !busy,
                            )
                            CatalogMenu("Catalog actions", !busy) { close ->
                                CatalogMenuAction("Rename catalog…", close) { vm.dismissMessage(); dialog = CatalogDialog.Rename }
                                CatalogMenuAction("Delete catalog…", close, danger = true) {
                                    vm.dismissMessage()
                                    dialog = CatalogDialog.Delete
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 600.dp) {
                        Row(
                            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PcTheme.spacing.md),
                        ) {
                            Box(Modifier.weight(1f)) { heading() }
                            actions()
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.sm)) {
                            heading()
                            actions()
                        }
                    }
                }
                if (catalog != null && catalog.items.isNotEmpty()) {
                    CatalogFilters(CatalogFilter.entries, filter, { filter = it })
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val content = library
                when {
                    content == null -> CatalogEmpty("Loading catalogs…")
                    catalog == null -> CatalogOverview(content, vm::select, vm::thumbnail)
                    else -> CatalogContents(
                        content, catalog, filter, busy, vm::thumbnail, onOpen,
                        onAssign = { vm.dismissMessage(); assignment = it },
                        onUnlink = { vm.unlink(catalog.id, it) },
                        onDelete = { vm.dismissMessage(); deleting = it },
                    )
                }
            }
            if (message != null && dialog == null && assignment == null && deleting == null) {
                PcText(
                    message.orEmpty(),
                    Modifier.padding(PcTheme.spacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }

    val currentLibrary = library ?: return
    when (dialog) {
        CatalogDialog.New -> CatalogNameDialog(
            "New catalog", "Create catalog", "", busy, message, closeDialog,
        ) { vm.create(it, emptySet(), open = true, onDone = closeDialog) }
        CatalogDialog.Rename -> if (catalog != null) CatalogNameDialog(
            "Rename catalog", "Save name", catalog.name, busy, message, closeDialog,
        ) { vm.rename(catalog.id, it, closeDialog) }
        CatalogDialog.Add -> if (catalog != null) CatalogPicker(
            currentLibrary, catalog, busy, message, closeDialog, addFocus, vm::thumbnail,
        ) { vm.link(setOf(catalog.id), it, closeDialog) }
        CatalogDialog.Delete -> if (catalog != null) CatalogConfirm(
            title = "Delete catalog?",
            detail = "“${catalog.name}” and its links will be removed. Your photos and combos will stay in the library.",
            action = "Delete catalog",
            busy = busy,
            message = message,
            onDismiss = closeDialog,
        ) { vm.deleteCatalog(catalog.id, closeDialog) }
        null -> Unit
    }
    assignment?.let { ref -> AssignToCatalogsDialog(setOf(ref), { assignment = null }, vm) }
    deleting?.let { item ->
        val using = (item.ref as? CatalogItemRef.Photo)?.let(currentLibrary::combosUsing).orEmpty()
        val count = currentLibrary.linkedCatalogs(item.ref)
        val preview: @Composable () -> Unit = {
            CatalogPreview(item, currentLibrary, vm::thumbnail, Modifier.fillMaxWidth().aspectRatio(1.9f))
        }
        if (using.isNotEmpty()) {
            CatalogConfirm(
                "This photo is used in a combo",
                "Replace or remove this photo in ${using.joinToString { "“$it”" }} before deleting the original.",
                onDismiss = { deleting = null },
                preview = preview,
            )
        } else {
            CatalogConfirm(
                "Delete original?",
                "This ${item.typeLabel().lowercase()} will be permanently deleted. Its links in ${quantity(count, "catalog")} will also be removed.",
                "Delete original", busy, message, { deleting = null },
                preview = preview,
            ) {
                vm.deleteOriginal(item.ref) { deleting = null }
            }
        }
    }
}

@Composable
private fun CatalogOverview(
    library: CatalogLibrary,
    onOpen: (String) -> Unit,
    thumbnail: suspend (String) -> ImageBitmap?,
) {
    if (library.catalogs.isEmpty()) {
        CatalogEmpty("No catalogs yet", "Create a catalog to organize your photos and combos.")
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(184.dp),
        Modifier.fillMaxWidth().testTag("catalog_overview"),
        contentPadding = PaddingValues(PcTheme.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(PcTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.md),
    ) {
        items(library.catalogs, key = Catalog::id) { catalog ->
            val covers = remember(catalog, library.byRef) { library.contents(catalog).take(2) }
            PcSurface(
                Modifier.fillMaxWidth().clip(PcTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = "Open catalog") { onOpen(catalog.id) }
                    .testTag("catalog_card_${catalog.id}"),
                shape = PcTheme.shapes.small,
                borderColor = PcTheme.colors.border,
                borderWidth = PcTheme.strokes.border,
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().aspectRatio(1.9f).background(PcTheme.colors.workspace),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (covers.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                PcIcon(PcIcons.Folder, tint = PcTheme.colors.textSecondary)
                            }
                        }
                        for (item in covers) {
                            CatalogPreview(item, library, thumbnail, Modifier.weight(1f).fillMaxSize(), cropPhoto = true)
                        }
                    }
                    Column(Modifier.padding(PcTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.xs)) {
                        PcText(catalog.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        PcText(catalog.summary(), color = PcTheme.colors.textSecondary, style = PcTheme.typography.label)
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogContents(
    library: CatalogLibrary,
    catalog: Catalog,
    filter: CatalogFilter,
    busy: Boolean,
    thumbnail: suspend (String) -> ImageBitmap?,
    onOpen: (CatalogItemRef) -> Unit,
    onAssign: (CatalogItemRef) -> Unit,
    onUnlink: (CatalogItemRef) -> Unit,
    onDelete: (CatalogMedia) -> Unit,
) {
    val contents = remember(catalog, filter, library.byRef) { library.contents(catalog).filter(filter::includes) }
    if (contents.isEmpty()) {
        if (catalog.items.isEmpty() || filter == CatalogFilter.All) {
            CatalogEmpty("This catalog is empty", "Add photos or combos from your library.")
        } else {
            CatalogEmpty("No ${filter.label.lowercase()} in this catalog")
        }
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(176.dp),
        Modifier.fillMaxWidth().testTag("catalog_contents"),
        contentPadding = PaddingValues(PcTheme.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(PcTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.lg),
    ) {
        itemsIndexed(contents, key = { _, item -> item.ref.stableKey() }) { index, item ->
            val type = item.typeLabel()
            val accessibilityLabel = "$type ${index + 1}"
            Column(Modifier.fillMaxWidth()) {
                CatalogPreview(
                    item, library, thumbnail,
                    Modifier.fillMaxWidth().aspectRatio(1.6f).clip(PcTheme.shapes.small)
                        .clickable(role = Role.Button, onClickLabel = "View $type") { onOpen(item.ref) }
                        .semantics { contentDescription = accessibilityLabel }
                        .testTag("catalog_preview_${item.ref.stableKey()}"),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = PcTheme.spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(PcTheme.spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PcIcon(
                            if (item is CatalogMedia.Photo) PcIcons.Photo else PcIcons.Frame,
                            contentDescription = type, tint = PcTheme.colors.textSecondary,
                        )
                        if (item is CatalogMedia.Combo) {
                            val combo = item.combo.combo
                            PcText(
                                "${combo.canvasWidth} × ${combo.canvasHeight}",
                                color = PcTheme.colors.textSecondary, style = PcTheme.typography.label,
                            )
                        }
                    }
                    CatalogMenu(
                        "Actions for ${accessibilityLabel.lowercase()}", !busy,
                        Modifier.testTag("catalog_actions_${item.ref.stableKey()}"),
                    ) { close ->
                        CatalogMenuAction("Add to catalogs…", close) { onAssign(item.ref) }
                        CatalogMenuAction("Remove from this catalog", close) { onUnlink(item.ref) }
                        CatalogMenuAction("Delete original…", close, danger = true) { onDelete(item) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogPreview(
    item: CatalogMedia,
    library: CatalogLibrary,
    thumbnail: suspend (String) -> ImageBitmap?,
    modifier: Modifier,
    cropPhoto: Boolean = false,
) {
    Box(modifier.background(PcTheme.colors.app), contentAlignment = Alignment.Center) {
        when (item) {
            is CatalogMedia.Photo -> {
                val bitmap = catalogThumbnail(item.photo.id, thumbnail)
                if (bitmap != null) {
                    Image(bitmap, null, Modifier.fillMaxSize(), contentScale = if (cropPhoto) ContentScale.Crop else ContentScale.Fit)
                } else {
                    PcIcon(PcIcons.Photo, tint = PcTheme.colors.textSecondary)
                }
            }
            is CatalogMedia.Combo -> {
                val images = buildMap {
                    for (id in item.combo.items.map { it.photoId }.distinct()) {
                        val bitmap = key(id) { catalogThumbnail(id, thumbnail) }
                        if (bitmap != null) put(id, bitmap)
                    }
                }
                SavedComboPreview(item.combo, library.photos, images, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun catalogThumbnail(id: String, thumbnail: suspend (String) -> ImageBitmap?): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, id) {
        value = thumbnail(id)
    }
    return bitmap
}

@Composable
internal fun CatalogFilters(options: List<CatalogFilter>, selected: CatalogFilter, onSelected: (CatalogFilter) -> Unit) {
    PcSegmentedControl(options.map { PcOption(it, it.label) }, selected, onSelected, Modifier.widthIn(max = 330.dp))
}

@Composable
private fun CatalogEmpty(title: String, detail: String? = null) {
    Column(Modifier.fillMaxWidth().padding(PcTheme.spacing.xl), verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.sm)) {
        PcText(title, style = PcTheme.typography.title)
        if (detail != null) PcText(detail, color = PcTheme.colors.textSecondary)
    }
}

@Composable
private fun CatalogMenu(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    actions: @Composable (() -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = remember { FocusRequester() }
    val menu = remember { FocusRequester() }
    val close = {
        expanded = false
        anchor.requestFocus()
        Unit
    }
    Box {
        PcIconButton(PcIcons.More, label, { expanded = true }, modifier.focusRequester(anchor), enabled = enabled)
        if (expanded) Popup(
            alignment = Alignment.BottomEnd,
            onDismissRequest = close,
            properties = PopupProperties(focusable = true),
        ) {
            PcSurface(
                Modifier.width(238.dp),
                shape = PcTheme.shapes.control,
                borderColor = PcTheme.colors.border,
                borderWidth = PcTheme.strokes.border,
            ) {
                Column(Modifier.padding(PcTheme.spacing.xs).focusRequester(menu).focusGroup()) { actions(close) }
            }
            LaunchedEffect(Unit) { menu.requestFocus() }
        }
    }
}

@Composable
private fun CatalogMenuAction(label: String, close: () -> Unit, danger: Boolean = false, action: () -> Unit) {
    PcButton(
        label, { close(); action() }, Modifier.fillMaxWidth(),
        variant = if (danger) PcButtonVariant.Danger else PcButtonVariant.Ghost,
    )
}

internal fun CatalogItemRef.stableKey(): String = when (this) {
    is CatalogItemRef.Photo -> "photo:$photoId"
    is CatalogItemRef.Combo -> "combo:$comboId"
}

internal fun CatalogMedia.typeLabel(): String = if (this is CatalogMedia.Photo) "Photo" else "Combo"

private fun Catalog.summary(): String =
    "${quantity(items.count { it is CatalogItemRef.Photo }, "photo")} · ${quantity(items.count { it is CatalogItemRef.Combo }, "combo")}"

internal fun quantity(count: Int, singular: String): String = "$count $singular" + if (count == 1) "" else "s"
