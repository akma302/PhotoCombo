package com.combo.feature.library.catalogs

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.combo.domain.Catalog
import com.combo.domain.CatalogItemRef
import com.combo.ui.common.GalleryGrid
import com.combo.ui.common.designsystem.components.PcButton
import com.combo.ui.common.designsystem.components.PcButtonVariant
import com.combo.ui.common.designsystem.components.PcCheckbox
import com.combo.ui.common.designsystem.components.PcDialog
import com.combo.ui.common.designsystem.components.PcTextField
import com.combo.ui.common.designsystem.icons.PcIcons
import com.combo.ui.common.designsystem.primitives.PcIcon
import com.combo.ui.common.designsystem.primitives.PcSurface
import com.combo.ui.common.designsystem.primitives.PcText
import com.combo.ui.common.designsystem.primitives.pcControlSurface
import com.combo.ui.common.designsystem.theme.PcTheme
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun CatalogNameDialog(
    title: String,
    action: String,
    initialName: String,
    busy: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    PcDialog(
        title, { if (!busy) onDismiss() },
        actions = {
            PcButton("Cancel", onDismiss, enabled = !busy, variant = PcButtonVariant.Ghost)
            PcButton(action, { onSubmit(name) }, variant = PcButtonVariant.Primary, enabled = name.isNotBlank(), busy = busy)
        },
    ) {
        PcTextField(name, { name = it }, label = "Name", modifier = Modifier.fillMaxWidth(), enabled = !busy, error = message)
    }
}

@Composable
internal fun CatalogConfirm(
    title: String,
    detail: String,
    action: String? = null,
    busy: Boolean = false,
    message: String? = null,
    onDismiss: () -> Unit,
    preview: @Composable () -> Unit = {},
    onConfirm: () -> Unit = {},
) {
    PcDialog(
        title, { if (!busy) onDismiss() },
        dismissOnClickOutside = false,
        actions = {
            PcButton(if (action == null) "Close" else "Cancel", onDismiss, enabled = !busy, variant = PcButtonVariant.Ghost)
            if (action != null) PcButton(action, onConfirm, variant = PcButtonVariant.DangerFilled, busy = busy)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.sm)) {
            preview()
            PcText(detail)
            CatalogError(message)
        }
    }
}

@Composable
internal fun CatalogPicker(
    library: CatalogLibrary,
    catalog: Catalog,
    busy: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    returnFocus: FocusRequester,
    thumbnail: suspend (String) -> ImageBitmap?,
    onSubmit: (Set<CatalogItemRef>) -> Unit,
) {
    var filter by remember { mutableStateOf(CatalogFilter.Photos) }
    var picked by remember { mutableStateOf(setOf<CatalogItemRef>()) }
    val pending = picked.intersect(library.byRef.keys) - catalog.items
    val visible = remember(library.media, filter) { library.media.filter(filter::includes) }
    PcDialog(
        "Add to ${catalog.name}", { if (!busy) onDismiss() }, returnFocus = returnFocus,
        actions = {
            PcButton("Cancel", onDismiss, enabled = !busy, variant = PcButtonVariant.Ghost)
            PcButton("Add items", { onSubmit(pending) }, variant = PcButtonVariant.Primary, enabled = pending.isNotEmpty(), busy = busy)
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.sm)) {
            CatalogFilters(listOf(CatalogFilter.Photos, CatalogFilter.Combos), filter) { filter = it }
            if (visible.isEmpty()) {
                PcText("No ${filter.label.lowercase()} in your library.", color = PcTheme.colors.textSecondary)
            } else {
                val indexed = remember(visible) { visible.withIndex().toList() }
                GalleryGrid(
                    items = indexed,
                    key = { it.value.ref.stableKey() },
                    referenceItemWidth = 110.dp,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 288.dp).testTag("catalog_picker_grid"),
                    horizontalGap = PcTheme.spacing.sm,
                    previewAspectRatio = { 1.4f },
                    fillHeight = false,
                ) { (index, item), geometry ->
                    CatalogPickerTile(
                        item, index, library, thumbnail, geometry.previewHeight,
                        item.ref in pending, item.ref in catalog.items, busy,
                    ) { picked = if (it) picked + item.ref else picked - item.ref }
                }
            }
            PcText("${pending.size} selected", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = PcTheme.colors.textSecondary)
            CatalogError(message)
        }
    }
}

@Composable
private fun CatalogPickerTile(
    item: CatalogMedia,
    index: Int,
    library: CatalogLibrary,
    thumbnail: suspend (String) -> ImageBitmap?,
    height: Dp,
    selected: Boolean,
    linked: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = PcTheme.shapes.small
    val enabled = !linked && !busy
    Box(
        Modifier.fillMaxWidth().height(height).clip(shape)
            .pcControlSurface(interaction, PcTheme.colors.workspace, enabled = enabled)
            .toggleable(
                selected || linked, interaction, indication = null, enabled = enabled,
                role = Role.Checkbox, onValueChange = onToggle,
            )
            .semantics {
                contentDescription = "${item.typeLabel()} ${index + 1}"
                if (linked) stateDescription = "Already added"
            }
            .testTag("catalog_pick_${item.ref.stableKey()}"),
    ) {
        CatalogPreview(item, library, thumbnail, Modifier.matchParentSize(), cropPhoto = true)
        if (selected) {
            Box(Modifier.matchParentSize().border(PcTheme.strokes.selection, PcTheme.colors.accent, shape))
            PcSurface(
                Modifier.align(Alignment.TopEnd).padding(PcTheme.spacing.xs),
                color = PcTheme.colors.accent, contentColor = PcTheme.colors.onAccent, shape = shape,
            ) {
                PcIcon(PcIcons.Check, modifier = Modifier.padding(PcTheme.spacing.xs))
            }
        }
        if (linked) {
            PcSurface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clearAndSetSemantics {}) {
                PcText(
                    "Already added", Modifier.padding(horizontal = PcTheme.spacing.xs, vertical = PcTheme.spacing.xs),
                    style = PcTheme.typography.caption,
                )
            }
        }
    }
}

@Composable
fun AssignToCatalogsDialog(
    items: Set<CatalogItemRef>,
    onDismiss: () -> Unit,
    vm: CatalogsViewModel = koinViewModel(),
    onAssigned: () -> Unit = onDismiss,
) {
    val library by vm.library.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    var chosen by remember(items) { mutableStateOf(setOf<String>()) }
    var create by remember { mutableStateOf(false) }
    val available = library?.catalogs
    val existing = items.intersect(library?.byRef?.keys.orEmpty())
    val pending = available.orEmpty().filter { it.id in chosen && !it.items.containsAll(existing) }.map { it.id }.toSet()
    LaunchedEffect(items) { vm.dismissMessage() }
    if (create) {
        CatalogNameDialog(
            "New catalog", "Create catalog", "", busy, message, { create = false; vm.dismissMessage() },
        ) { vm.create(it, existing, open = false, onDone = onAssigned) }
        return
    }
    PcDialog(
        "Add to catalogs", { if (!busy) onDismiss() },
        actions = {
            PcButton("Cancel", onDismiss, enabled = !busy, variant = PcButtonVariant.Ghost)
            if (available.orEmpty().isEmpty()) {
                PcButton("New catalog", { create = true }, variant = PcButtonVariant.Primary, enabled = existing.isNotEmpty())
            } else {
                PcButton("New catalog…", { create = true }, variant = PcButtonVariant.Secondary, enabled = existing.isNotEmpty() && !busy)
                PcButton("Add links", { vm.link(pending, existing, onAssigned) }, variant = PcButtonVariant.Primary, enabled = pending.isNotEmpty(), busy = busy)
            }
        },
    ) {
        val detail = when {
            available == null -> "Loading catalogs…"
            existing.isEmpty() -> "These items are no longer in the library."
            available.isEmpty() -> "No catalogs yet."
            existing.size == 1 -> if (existing.single() is CatalogItemRef.Photo) "1 photo" else "1 combo"
            else -> quantity(existing.size, "item")
        }
        PcText(detail, Modifier.padding(bottom = PcTheme.spacing.sm), color = PcTheme.colors.textSecondary)
        if (!available.isNullOrEmpty() && existing.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
                items(available, key = Catalog::id) { catalog ->
                    val present = catalog.items.containsAll(existing)
                    PcCheckbox(
                        checked = present || catalog.id in chosen,
                        enabled = !present && !busy,
                        onCheckedChange = { chosen = if (it) chosen + catalog.id else chosen - catalog.id },
                        label = if (present) "${catalog.name} · Already added" else catalog.name,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        CatalogError(message)
    }
}

@Composable
private fun CatalogError(message: String?) {
    if (message != null) {
        Box(Modifier.padding(top = PcTheme.spacing.sm).semantics { liveRegion = LiveRegionMode.Polite }) {
            PcText(message, color = PcTheme.colors.danger)
        }
    }
}
