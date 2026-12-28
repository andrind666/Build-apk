package com.example.ui.components

import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.fonts.FontManager
import com.example.pdf.FontMatchResult
import com.example.pdf.FontMatchSource
import com.example.pdf.HighlightPresets
import com.example.pdf.PdfFontItem
import com.example.pdf.TextAlignMode
import com.example.pdf.TextOverlayEdit
import com.example.pdf.UnderlineStyle
import com.example.ui.theme.FastPdfThemeExtras

private val TEXT_COLOR_PRESETS = listOf(
    0xFF101522.toInt(),
    0xFFD9383A.toInt(),
    0xFF2563EB.toInt(),
    0xFF059669.toInt(),
    0xFFD97706.toInt(),
    0xFF7C3AED.toInt(),
    0xFF475569.toInt(),
    0xFFFFFFFF.toInt()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorSheet(
    draft: TextOverlayEdit,
    isExistingOverlay: Boolean,
    isEditingPdfText: Boolean = false,
    detectedFontMatch: FontMatchResult? = null,
    sampledBackgroundColorArgb: Int = android.graphics.Color.WHITE,
    fonts: List<PdfFontItem>,
    fontManager: FontManager,
    onImportFontClick: () -> Unit,
    onSave: (TextOverlayEdit) -> Unit,
    onDelete: (() -> Unit)?,
    onRestoreOriginal: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember(draft.id) { mutableStateOf(draft.text) }
    var fontSize by remember(draft.id) { mutableFloatStateOf(draft.fontSizePt) }
    var colorArgb by remember(draft.id) { mutableIntStateOf(draft.colorArgb) }
    var selectedFontId by remember(draft.id) { mutableStateOf(draft.fontId) }
    var isBold by remember(draft.id) { mutableStateOf(draft.isBold) }
    var isItalic by remember(draft.id) { mutableStateOf(draft.isItalic) }
    var alignment by remember(draft.id) { mutableStateOf(draft.alignment) }
    var underlineStyle by remember(draft.id) { mutableStateOf(draft.underlineStyle) }
    var isStrikethrough by remember(draft.id) { mutableStateOf(draft.isStrikethrough) }
    var highlightColorArgb by remember(draft.id) { mutableStateOf(draft.highlightColorArgb) }

    val availableFonts = remember(fonts, selectedFontId) {
        if (fonts.any { it.id == selectedFontId }) fonts
        else listOf(fontManager.findFontById(selectedFontId)) + fonts
    }

    val previewTypeface = remember(selectedFontId, isBold, isItalic) {
        val base = fontManager.getTypeface(selectedFontId)
        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        Typeface.create(base, style)
    }
    val previewFamily = remember(previewTypeface) { FontFamily(previewTypeface) }

    val extras = FastPdfThemeExtras.colors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        when {
                            isEditingPdfText -> R.string.text_sheet_edit_existing_title
                            isExistingOverlay -> R.string.text_sheet_edit_title
                            else -> R.string.text_sheet_add_title
                        }
                    ),
                    style = MaterialTheme.typography.titleLarge
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.text_badge_vector),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Auto-Match Font indicator
            if (isEditingPdfText && detectedFontMatch != null && detectedFontMatch.detectedCleanName.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extras.selectionContainer,
                    border = BorderStroke(1.dp, extras.selectionAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = extras.selectionAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.font_detected_auto, detectedFontMatch.detectedCleanName),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            val sourceLabel = stringResource(
                                when (detectedFontMatch.source) {
                                    FontMatchSource.IMPORTED_FILE -> R.string.font_match_imported
                                    FontMatchSource.STANDARD_PDF -> R.string.font_match_standard
                                    FontMatchSource.FALLBACK_DEFAULT -> R.string.font_match_default
                                }
                            )
                            Text(
                                text = "$sourceLabel → ${detectedFontMatch.fontItem.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // Live WYSIWYG Preview Box
            val previewBgColor = if (Color(colorArgb).luminance() > 0.7f && highlightColorArgb == null) {
                Color(0xFF1F2937)
            } else {
                Color(sampledBackgroundColorArgb).takeIf { isEditingPdfText } ?: Color.White
            }
            val composeAlign = when (alignment) {
                TextAlignMode.LEFT -> TextAlign.Start
                TextAlignMode.CENTER -> TextAlign.Center
                TextAlignMode.RIGHT -> TextAlign.End
                TextAlignMode.JUSTIFY -> TextAlign.Justify
            }
            val previewBoxAlign = when (alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY -> Alignment.CenterStart
                TextAlignMode.CENTER -> Alignment.Center
                TextAlignMode.RIGHT -> Alignment.CenterEnd
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = previewBgColor,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    contentAlignment = previewBoxAlign
                ) {
                    val dashPath = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f) }
                    val hlColor = highlightColorArgb?.let { Color(it).copy(alpha = 0.35f) }
                    val inkColor = if (text.isBlank()) Color(0xFF94A3B8) else Color(colorArgb)
                    val decoration = when {
                        isStrikethrough && underlineStyle == UnderlineStyle.SOLID ->
                            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                        isStrikethrough -> TextDecoration.LineThrough
                        underlineStyle == UnderlineStyle.SOLID -> TextDecoration.Underline
                        else -> TextDecoration.None
                    }

                    Text(
                        text = text.ifBlank { stringResource(R.string.text_preview_placeholder) },
                        fontFamily = previewFamily,
                        fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                        textAlign = composeAlign,
                        textDecoration = decoration,
                        fontSize = (fontSize.coerceIn(11f, 30f)).sp,
                        color = inkColor,
                        maxLines = 4,
                        modifier = Modifier
                            .then(
                                if (hlColor != null && text.isNotBlank()) {
                                    Modifier.background(hlColor, RoundedCornerShape(2.dp))
                                } else Modifier
                            )
                            .drawBehind {
                                if (underlineStyle == UnderlineStyle.DASHED && text.isNotBlank()) {
                                    drawLine(
                                        color = inkColor,
                                        start = Offset(0f, size.height + 1.dp.toPx()),
                                        end = Offset(size.width, size.height + 1.dp.toPx()),
                                        strokeWidth = 1.6.dp.toPx(),
                                        pathEffect = dashPath
                                    )
                                }
                            }
                            .padding(horizontal = if (hlColor != null) 3.dp else 0.dp)
                    )
                }
            }

            // Text Input
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.text_input_label)) },
                placeholder = { Text(stringResource(R.string.text_input_placeholder)) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("text_overlay_input")
            )

            // Formatting Bar: Bold / Italic / Alignment
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.fmt_style_align_label),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FormatToggleButton(
                        icon = Icons.Rounded.FormatBold,
                        contentDescription = stringResource(R.string.fmt_bold),
                        selected = isBold,
                        onClick = { isBold = !isBold },
                        testTag = "fmt_bold_button"
                    )
                    FormatToggleButton(
                        icon = Icons.Rounded.FormatItalic,
                        contentDescription = stringResource(R.string.fmt_italic),
                        selected = isItalic,
                        onClick = { isItalic = !isItalic },
                        testTag = "fmt_italic_button"
                    )

                    Spacer(Modifier.width(4.dp))

                    FormatToggleButton(
                        icon = Icons.AutoMirrored.Rounded.FormatAlignLeft,
                        contentDescription = stringResource(R.string.fmt_align_left),
                        selected = alignment == TextAlignMode.LEFT,
                        onClick = { alignment = TextAlignMode.LEFT },
                        testTag = "fmt_align_left"
                    )
                    FormatToggleButton(
                        icon = Icons.Rounded.FormatAlignCenter,
                        contentDescription = stringResource(R.string.fmt_align_center),
                        selected = alignment == TextAlignMode.CENTER,
                        onClick = { alignment = TextAlignMode.CENTER },
                        testTag = "fmt_align_center"
                    )
                    FormatToggleButton(
                        icon = Icons.AutoMirrored.Rounded.FormatAlignRight,
                        contentDescription = stringResource(R.string.fmt_align_right),
                        selected = alignment == TextAlignMode.RIGHT,
                        onClick = { alignment = TextAlignMode.RIGHT },
                        testTag = "fmt_align_right"
                    )
                    FormatToggleButton(
                        icon = Icons.Rounded.FormatAlignJustify,
                        contentDescription = stringResource(R.string.fmt_align_justify),
                        selected = alignment == TextAlignMode.JUSTIFY,
                        onClick = { alignment = TextAlignMode.JUSTIFY },
                        testTag = "fmt_align_justify"
                    )
                }
            }

            // Decorations: Underline Solid / Dashed / Strikethrough
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.fmt_decoration_label),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = underlineStyle == UnderlineStyle.SOLID,
                        onClick = {
                            underlineStyle = if (underlineStyle == UnderlineStyle.SOLID) UnderlineStyle.NONE
                            else UnderlineStyle.SOLID
                        },
                        leadingIcon = { Icon(Icons.Rounded.FormatUnderlined, null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.fmt_underline_solid)) },
                        modifier = Modifier.testTag("fmt_underline_solid")
                    )
                    FilterChip(
                        selected = underlineStyle == UnderlineStyle.DASHED,
                        onClick = {
                            underlineStyle = if (underlineStyle == UnderlineStyle.DASHED) UnderlineStyle.NONE
                            else UnderlineStyle.DASHED
                        },
                        label = { Text(stringResource(R.string.fmt_underline_dashed)) },
                        modifier = Modifier.testTag("fmt_underline_dashed")
                    )
                    FilterChip(
                        selected = isStrikethrough,
                        onClick = { isStrikethrough = !isStrikethrough },
                        leadingIcon = { Icon(Icons.Rounded.FormatStrikethrough, null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.fmt_strikethrough)) },
                        modifier = Modifier.testTag("fmt_strikethrough")
                    )
                }
            }

            // Stabilo / Highlight Marker (alpha 0.35f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.fmt_highlight_label),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // None / Off
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { highlightColorArgb = null }
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = if (highlightColorArgb == null) 2.5.dp else 1.dp,
                                color = if (highlightColorArgb == null) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                            .testTag("highlight_none"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Block,
                            contentDescription = stringResource(R.string.fmt_highlight_none),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HighlightPresets.ALL.forEachIndexed { idx, hlArgb ->
                        val selected = highlightColorArgb == hlArgb
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { highlightColorArgb = hlArgb }
                                .background(Color(hlArgb).copy(alpha = 0.65f))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .testTag("highlight_color_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Font size slider
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.text_size_label), style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = String.format(java.util.Locale.US, "%.1f pt", fontSize),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = fontSize,
                    onValueChange = { fontSize = it },
                    valueRange = 6f..72f,
                    modifier = Modifier.testTag("text_size_slider")
                )
            }

            // Color selector row
            val colorOptions = remember(draft.colorArgb) {
                if (TEXT_COLOR_PRESETS.contains(draft.colorArgb)) TEXT_COLOR_PRESETS
                else listOf(draft.colorArgb) + TEXT_COLOR_PRESETS
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.text_color_label), style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    colorOptions.forEach { preset ->
                        val isSelected = colorArgb == preset
                        val swatchColor = Color(preset)
                        val checkTint = if (swatchColor.luminance() > 0.55f) Color.Black else Color.White

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { colorArgb = preset }
                                .background(swatchColor)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, null, tint = checkTint, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }

            // Font picker chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.text_font_label), style = MaterialTheme.typography.labelLarge)
                    OutlinedButton(
                        onClick = onImportFontClick,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("text_sheet_import_font_button")
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.text_import_short))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableFonts.forEach { font ->
                        val selected = selectedFontId == font.id
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFontId = font.id },
                            label = {
                                Text(
                                    text = if (font.isBuiltIn) font.displayName else "${font.displayName} (${font.extension})",
                                    fontFamily = FontFamily(fontManager.getTypeface(font.id)),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
            }

            // Transparent indicator strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.LayersClear,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.text_transparent_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    isEditingPdfText && onRestoreOriginal != null -> {
                        OutlinedButton(
                            onClick = onRestoreOriginal,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("restore_original_text_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(stringResource(R.string.action_restore_original))
                        }
                    }
                    isExistingOverlay && onDelete != null -> {
                        OutlinedButton(
                            onClick = onDelete,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("delete_text_button")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    else -> {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }

                Button(
                    onClick = {
                        val chosenFont = availableFonts.firstOrNull { it.id == selectedFontId }
                        onSave(
                            draft.copy(
                                text = text.trimEnd(),
                                fontSizePt = fontSize,
                                colorArgb = colorArgb,
                                fontId = selectedFontId,
                                fontName = chosenFont?.displayName ?: draft.fontName,
                                coverBackground = false,
                                isBold = isBold,
                                isItalic = isItalic,
                                alignment = alignment,
                                underlineStyle = underlineStyle,
                                isStrikethrough = isStrikethrough,
                                highlightColorArgb = highlightColorArgb
                            )
                        )
                    },
                    enabled = isEditingPdfText || text.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("apply_text_button")
                ) {
                    Text(stringResource(R.string.action_apply))
                }
            }
        }
    }
}

@Composable
private fun FormatToggleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
