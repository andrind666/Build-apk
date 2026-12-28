package com.example.ui.components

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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.TextFields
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.fonts.FontManager
import com.example.pdf.HighlightPresets
import com.example.pdf.PdfFontItem
import com.example.pdf.TableCell
import com.example.pdf.TextAlignMode
import com.example.pdf.UnderlineStyle
import kotlin.math.roundToInt

private val CELL_TEXT_COLORS = listOf(
    0xFF101522.toInt(),
    0xFFD9383A.toInt(),
    0xFF2563EB.toInt(),
    0xFF059669.toInt(),
    0xFFD97706.toInt(),
    0xFFFFFFFF.toInt()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableCellEditorSheet(
    cell: TableCell,
    fonts: List<PdfFontItem>,
    fontManager: FontManager,
    onSaveCell: (TableCell) -> Unit,
    onPickImageForCell: () -> Unit,
    onClearImage: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember(cell.row, cell.col, cell.text) { mutableStateOf(cell.text) }
    var fontSize by remember(cell.row, cell.col) { mutableFloatStateOf(cell.fontSizePt) }
    var colorArgb by remember(cell.row, cell.col) { mutableIntStateOf(cell.colorArgb) }
    var selectedFontId by remember(cell.row, cell.col) { mutableStateOf(cell.fontId) }
    var isBold by remember(cell.row, cell.col) { mutableStateOf(cell.isBold) }
    var isItalic by remember(cell.row, cell.col) { mutableStateOf(cell.isItalic) }
    var alignment by remember(cell.row, cell.col) { mutableStateOf(cell.alignment) }
    var underlineStyle by remember(cell.row, cell.col) { mutableStateOf(cell.underlineStyle) }
    var isStrikethrough by remember(cell.row, cell.col) { mutableStateOf(cell.isStrikethrough) }
    var highlightColor by remember(cell.row, cell.col) { mutableStateOf(cell.highlightColorArgb) }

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
            Text(
                text = stringResource(R.string.table_cell_title, cell.row + 1, cell.col + 1),
                style = MaterialTheme.typography.titleLarge
            )

            // Dual action switcher: Fill with Image OR Text
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickImageForCell,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("cell_pick_image_button")
                ) {
                    Icon(Icons.Rounded.Image, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.table_cell_fill_image))
                }
                if (!cell.imageFilePath.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onClearImage,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("cell_clear_image_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }

            if (cell.imageFilePath.isNullOrBlank()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.TextFields, null, modifier = Modifier.size(15.dp))
                            Text(stringResource(R.string.table_cell_fill_text))
                        }
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("cell_text_input")
                )

                // Style & alignment row
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = isBold,
                        onClick = { isBold = !isBold },
                        label = { Icon(Icons.Rounded.FormatBold, null, modifier = Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = isItalic,
                        onClick = { isItalic = !isItalic },
                        label = { Icon(Icons.Rounded.FormatItalic, null, modifier = Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = underlineStyle == UnderlineStyle.SOLID,
                        onClick = {
                            underlineStyle = if (underlineStyle == UnderlineStyle.SOLID) UnderlineStyle.NONE else UnderlineStyle.SOLID
                        },
                        label = { Icon(Icons.Rounded.FormatUnderlined, null, modifier = Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = isStrikethrough,
                        onClick = { isStrikethrough = !isStrikethrough },
                        label = { Icon(Icons.Rounded.FormatStrikethrough, null, modifier = Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = alignment == TextAlignMode.LEFT,
                        onClick = { alignment = TextAlignMode.LEFT },
                        label = { Icon(Icons.AutoMirrored.Rounded.FormatAlignLeft, null, modifier = Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = alignment == TextAlignMode.CENTER,
                        onClick = { alignment = TextAlignMode.CENTER },
                        label = { Icon(Icons.Rounded.FormatAlignCenter, null, modifier = Modifier.size(18.dp)) }
                    )
                    FilterChip(
                        selected = alignment == TextAlignMode.RIGHT,
                        onClick = { alignment = TextAlignMode.RIGHT },
                        label = { Icon(Icons.AutoMirrored.Rounded.FormatAlignRight, null, modifier = Modifier.size(18.dp)) }
                    )
                }

                // Size slider
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.text_size_label), style = MaterialTheme.typography.labelLarge)
                    Text("${fontSize.roundToInt()} pt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 6f..36f)

                // Color & highlight presets
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CELL_TEXT_COLORS.forEach { preset ->
                        val selected = colorArgb == preset
                        val swatch = Color(preset)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { colorArgb = preset }
                                .background(swatch)
                                .border(
                                    if (selected) 2.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) Icon(Icons.Rounded.Check, null, tint = if (swatch.luminance() > 0.55f) Color.Black else Color.White, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.fmt_highlight_label), style = MaterialTheme.typography.labelMedium)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { highlightColor = null }
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, if (highlightColor == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Block, null, modifier = Modifier.size(14.dp)) }
                    HighlightPresets.ALL.forEach { hl ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { highlightColor = hl }
                                .background(Color(hl).copy(alpha = 0.65f))
                                .border(if (highlightColor == hl) 2.5.dp else 1.dp, MaterialTheme.colorScheme.primary.takeIf { highlightColor == hl } ?: MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        )
                    }
                }

                // Font chips
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fonts.forEach { f ->
                        FilterChip(
                            selected = selectedFontId == f.id,
                            onClick = { selectedFontId = f.id },
                            label = { Text(f.displayName, fontFamily = FontFamily(fontManager.getTypeface(f.id))) }
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val chosenFont = fonts.firstOrNull { it.id == selectedFontId }
                        onSaveCell(
                            cell.copy(
                                text = text,
                                fontId = selectedFontId,
                                fontName = chosenFont?.displayName ?: cell.fontName,
                                fontSizePt = fontSize,
                                colorArgb = colorArgb,
                                isBold = isBold,
                                isItalic = isItalic,
                                alignment = alignment,
                                underlineStyle = underlineStyle,
                                isStrikethrough = isStrikethrough,
                                highlightColorArgb = highlightColor
                            )
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f).testTag("save_cell_button")
                ) {
                    Text(stringResource(R.string.action_apply))
                }
            }
        }
    }
}
