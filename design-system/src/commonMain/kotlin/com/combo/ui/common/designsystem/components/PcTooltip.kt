package com.combo.ui.common.designsystem.components

import androidx.compose.foundation.BasicTooltipBox
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberBasicTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.combo.ui.common.designsystem.primitives.PcSurface
import com.combo.ui.common.designsystem.primitives.PcText
import com.combo.ui.common.designsystem.primitives.pcPopupAppearance
import com.combo.ui.common.designsystem.theme.PcTheme
import kotlinx.coroutines.delay

/** Подсказка не забирает фокус и не участвует в обработке клика инициатора. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun PcTooltip(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var hoverTookOver by remember { mutableStateOf(false) }
    var dismissedFromPopup by remember { mutableStateOf(false) }
    val keyboardFocus = focused && !hoverTookOver && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val showTooltip = enabled && !dismissedFromPopup && (hovered || keyboardFocus)
    val state = rememberBasicTooltipState()
    // Hover takes precedence over a tooltip left visible by keyboard focus.
    val priority = if (hovered) MutatePriority.UserInput else MutatePriority.Default
    val delayMillis = PcTheme.motion.tooltipDelayMillis
    val gap = with(LocalDensity.current) { PcTheme.spacing.sm.roundToPx() }
    LaunchedEffect(showTooltip, priority, delayMillis) {
        if (showTooltip) {
            delay(delayMillis.toLong())
            state.show(priority)
        }
    }
    BasicTooltipBox(
        positionProvider = remember(gap) { PcAnchorPosition(gap, above = true) },
        state = state,
        modifier = modifier.hoverable(interaction, enabled)
            .onPointerEvent(PointerEventType.Enter) {
                dismissedFromPopup = false
                hoverTookOver = focused
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    dismissedFromPopup = false
                    hoverTookOver = false
                }
                false
            }
            .onFocusChanged {
                if (it.hasFocus && !focused) dismissedFromPopup = false
                focused = it.hasFocus
                if (!focused) hoverTookOver = false
            }
            .focusGroup(),
        focusable = false,
        enableUserInput = false,
        tooltip = {
            PcSurface(
                modifier = Modifier.onPointerEvent(PointerEventType.Move) { event ->
                    if (event.changes.any { it.position != it.previousPosition }) dismissedFromPopup = true
                }
                    .pcPopupAppearance()
                    .dropShadow(PcTheme.shapes.small, Shadow(radius = 18.dp, color = PcTheme.colors.shadow, offset = DpOffset(0.dp, 4.dp))),
                shape = PcTheme.shapes.small, borderColor = PcTheme.colors.border,
                borderWidth = PcTheme.strokes.border,
            ) {
                PcText(text, Modifier.padding(horizontal = PcTheme.spacing.sm, vertical = PcTheme.spacing.xs),
                    style = PcTheme.typography.caption)
            }
        },
        content = content,
    )
}

/** Координаты остаются в окне, в RTL список выравнивается по правому краю. */
internal class PcAnchorPosition(private val gap: Int, private val above: Boolean = false) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val left = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left else anchorBounds.right - popupContentSize.width
        val upper = anchorBounds.top - popupContentSize.height - gap
        val lower = anchorBounds.bottom + gap
        val preferred = if (above && upper >= 0) upper else if (lower + popupContentSize.height <= windowSize.height) lower else upper
        return IntOffset(left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            preferred.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}
