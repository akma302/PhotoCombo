package com.combo.feature.library.catalogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.combo.domain.Catalog
import com.combo.ui.common.designsystem.icons.PcIcons
import com.combo.ui.common.designsystem.primitives.PcIcon
import com.combo.ui.common.designsystem.primitives.PcText
import com.combo.ui.common.designsystem.primitives.pcControlSurface
import com.combo.ui.common.designsystem.theme.PcTheme

@Composable
internal fun CatalogOverview(
    library: CatalogLibrary,
    sizeMultiplier: Float,
    onOpen: (String) -> Unit,
    thumbnail: suspend (String) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    if (library.catalogs.isEmpty()) {
        CatalogEmpty("No catalogs yet", "Create a catalog to organize your photos and combos.", modifier)
        return
    }
    LazyColumn(
        modifier.fillMaxSize().testTag("catalog_overview"),
        contentPadding = PaddingValues(horizontal = PcTheme.spacing.lg, vertical = PcTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.md),
    ) {
        items(library.catalogs, key = Catalog::id) { catalog ->
            val covers = remember(catalog, library.byRef) {
                library.contents(catalog).asSequence().flatMap { item ->
                    when (item) {
                        is CatalogMedia.Photo -> sequenceOf(item.photo.id)
                        is CatalogMedia.Combo -> item.combo.items.asSequence().map { it.photoId }
                    }
                }.distinct().take(3).toList()
            }
            CatalogFilmstrip(
                name = catalog.name,
                detail = catalog.summary(includeZeroCounts = false).ifEmpty { "Empty" },
                covers = covers,
                sizeMultiplier = sizeMultiplier,
                renderCover = { photoId, coverModifier -> CatalogPhotoPreview(photoId, thumbnail, coverModifier, crop = true) },
                onClick = { onOpen(catalog.id) },
                modifier = Modifier.testTag("catalog_card_${catalog.id}"),
            )
        }
    }
}

@Composable
private fun CatalogFilmstrip(
    name: String,
    detail: String,
    covers: List<String>,
    sizeMultiplier: Float,
    renderCover: @Composable (String, Modifier) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = PcTheme.shapes.control
    val background = when {
        pressed -> PcTheme.colors.pressed
        hovered -> PcTheme.colors.hover
        else -> PcTheme.colors.app
    }
    BoxWithConstraints(
        modifier.fillMaxWidth().clip(shape)
            .pcControlSurface(interaction, background, shape = shape)
            .border(PcTheme.strokes.border, PcTheme.colors.border, shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = "Open catalog", onClick = onClick),
    ) {
        val compact = maxWidth < 520.dp
        val infoWidth = maxWidth * if (compact) 0.39f else 0.23f
        val coversShown = if (compact) covers.take(2) else covers
        val minHeight = when {
            coversShown.isEmpty() -> 64.dp
            compact -> 84.dp
            else -> 102.dp
        } * sizeMultiplier
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.width(infoWidth).padding(PcTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(PcTheme.spacing.xs),
            ) {
                PcText(name, style = PcTheme.typography.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                PcText(detail, color = PcTheme.colors.textSecondary, style = PcTheme.typography.label)
            }
            Row(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = minHeight)
                    .background(if (coversShown.isEmpty()) background else PcTheme.colors.workspace),
                horizontalArrangement = Arrangement.spacedBy(PcTheme.spacing.xs),
            ) {
                if (coversShown.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        PcIcon(PcIcons.Folder, tint = PcTheme.colors.textSecondary, size = PcTheme.sizes.iconLarge)
                    }
                }
                coversShown.forEachIndexed { index, photoId ->
                    key(photoId) {
                        Box(Modifier.weight(if (index == 0) 1.45f else 1f).fillMaxHeight()) {
                            renderCover(photoId, Modifier.matchParentSize())
                        }
                    }
                }
            }
        }
    }
}
