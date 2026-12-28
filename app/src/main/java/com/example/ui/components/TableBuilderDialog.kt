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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.TableCell
import com.example.pdf.TableElement
import com.example.pdf.TableType
import com.example.pdf.TextAlignMode
import kotlin.math.roundToInt

private val BORDER_COLORS = listOf(
    0xFF334155.toInt(),
    0xFF101522.toInt(),
    0xFFD9383A.toInt(),
    0xFF2563EB.toInt(),
    0xFF059669.toInt()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableBuilderDialog(
    pageIndex: Int,
    pageWidthPt: Float,
    editingTable: TableElement? = null,
    onSaveTable: (TableElement) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var tableType by remember(editingTable?.id) { mutableStateOf(editingTable?.type ?: TableType.AUTO_NUMBERED) }
    var hasHeader by remember(editingTable?.id) { mutableStateOf(editingTable?.hasHeader ?: true) }
    var rows by remember(editingTable?.id) { mutableIntStateOf(editingTable?.rowCount ?: 4) }
    var cols by remember(editingTable?.id) { mutableIntStateOf(editingTable?.colCount ?: 3) }
    var borderColor by remember(editingTable?.id) { mutableIntStateOf(editingTable?.borderColorArgb ?: 0xFF334155.toInt()) }
    var borderWidth by remember(editingTable?.id) { mutableFloatStateOf(editingTable?.borderWidthPt ?: 0.8f) }

    val defaultTotalW = (pageWidthPt * 0.82f).coerceIn(180f, 520f)
    val colWidths = remember(editingTable?.id) {
        mutableStateListOf<Float>().apply {
            if (editingTable != null) {
                addAll(editingTable.columnWidthsPt)
            } else {
                val firstColW = 44f
                val remain = (defaultTotalW - firstColW) / 2f
                addAll(listOf(firstColW, remain, remain))
            }
        }
    }
    val rowHeights = remember(editingTable?.id) {
        mutableStateListOf<Float>().apply {
            if (editingTable != null) addAll(editingTable.rowHeightsPt)
            else repeat(4) { add(28f) }
        }
    }

    var totalWidthText by remember(editingTable?.id) { mutableStateOf(colWidths.sum().roundToInt().toString()) }
    var totalHeightText by remember(editingTable?.id) { mutableStateOf(rowHeights.sum().roundToInt().toString()) }
    var showIndividualSizes by remember { mutableStateOf(false) }

    fun syncColCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 8)
        if (clamped == cols) return
        val totalW = totalWidthText.toFloatOrNull()?.coerceIn(60f, pageWidthPt * 0.98f) ?: colWidths.sum()
        if (clamped > colWidths.size) {
            val avg = (totalW / clamped).coerceAtLeast(24f)
            while (colWidths.size < clamped) colWidths.add(avg)
        } else {
            while (colWidths.size > clamped) colWidths.removeAt(colWidths.lastIndex)
        }
        val currentSum = colWidths.sum().coerceAtLeast(1f)
        val scale = totalW / currentSum
        for (i in colWidths.indices) colWidths[i] = (colWidths[i] * scale).roundToInt().toFloat().coerceAtLeast(20f)
        cols = clamped
        totalWidthText = colWidths.sum().roundToInt().toString()
    }

    fun syncRowCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 14)
        if (clamped == rows) return
        if (clamped > rowHeights.size) {
            val avg = rowHeights.lastOrNull() ?: 28f
            while (rowHeights.size < clamped) rowHeights.add(avg)
        } else {
            while (rowHeights.size > clamped) rowHeights.removeAt(rowHeights.lastIndex)
        }
        rows = clamped
        totalHeightText = rowHeights.sum().roundToInt().toString()
    }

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
                text = stringResource(if (editingTable != null) R.string.table_edit_title else R.string.table_create_title),
                style = MaterialTheme.typography.titleLarge
            )

            // Type Selector: Auto-Numbered vs Blank
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = tableType == TableType.AUTO_NUMBERED,
                    onClick = { tableType = TableType.AUTO_NUMBERED },
                    label = { Text(stringResource(R.string.table_type_numbered)) },
                    modifier = Modifier.weight(1f).testTag("table_type_numbered")
                )
                FilterChip(
                    selected = tableType == TableType.BLANK,
                    onClick = { tableType = TableType.BLANK },
                    label = { Text(stringResource(R.string.table_type_blank)) },
                    modifier = Modifier.weight(1f).testTag("table_type_blank")
                )
            }

            // Optional Header toggle
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.table_header_toggle), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hasHeader, onCheckedChange = { hasHeader = it })
                }
            }

            // Rows & Columns Steppers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactStepper(
                    label = stringResource(R.string.table_rows_label),
                    value = rows,
                    onDecrement = { syncRowCount(rows - 1) },
                    onIncrement = { syncRowCount(rows + 1) },
                    testTagPrefix = "table_rows",
                    modifier = Modifier.weight(1f)
                )
                CompactStepper(
                    label = stringResource(R.string.table_cols_label),
                    value = cols,
                    onDecrement = { syncColCount(cols - 1) },
                    onIncrement = { syncColCount(cols + 1) },
                    testTagPrefix = "table_cols",
                    modifier = Modifier.weight(1f)
                )
            }

            // Total Width & Height inputs (pt)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = totalWidthText,
                    onValueChange = { raw ->
                        totalWidthText = raw
                        val parsed = raw.toFloatOrNull()
                        if (parsed != null && parsed >= 40f) {
                            val sum = colWidths.sum().coerceAtLeast(1f)
                            val scale = parsed.coerceAtMost(pageWidthPt * 0.98f) / sum
                            for (i in colWidths.indices) {
                                colWidths[i] = (colWidths[i] * scale).coerceAtLeast(18f)
                            }
                        }
                    },
                    label = { Text(stringResource(R.string.table_total_width_pt)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = totalHeightText,
                    onValueChange = { raw ->
                        totalHeightText = raw
                        val parsed = raw.toFloatOrNull()
                        if (parsed != null && parsed >= 24f) {
                            val sum = rowHeights.sum().coerceAtLeast(1f)
                            val scale = parsed.coerceAtMost(1000f) / sum
                            for (i in rowHeights.indices) {
                                rowHeights[i] = (rowHeights[i] * scale).coerceAtLeast(16f)
                            }
                        }
                    },
                    label = { Text(stringResource(R.string.table_total_height_pt)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            // Expandable Individual Column Widths & Row Heights
            TextButton(
                onClick = { showIndividualSizes = !showIndividualSizes },
                modifier = Modifier.align(Alignment.Start)
            ) {
                Icon(
                    if (showIndividualSizes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.table_individual_sizes))
            }

            if (showIndividualSizes) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.table_col_widths_hint), style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            colWidths.forEachIndexed { idx, w ->
                                OutlinedTextField(
                                    value = w.roundToInt().toString(),
                                    onValueChange = { txt ->
                                        txt.toFloatOrNull()?.let { v ->
                                            if (v in 16f..560f) {
                                                colWidths[idx] = v
                                                totalWidthText = colWidths.sum().roundToInt().toString()
                                            }
                                        }
                                    },
                                    label = { Text("C${idx + 1}") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.size(width = 76.dp, height = 58.dp)
                                )
                            }
                        }

                        Text(stringResource(R.string.table_row_heights_hint), style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowHeights.forEachIndexed { idx, h ->
                                OutlinedTextField(
                                    value = h.roundToInt().toString(),
                                    onValueChange = { txt ->
                                        txt.toFloatOrNull()?.let { v ->
                                            if (v in 16f..300f) {
                                                rowHeights[idx] = v
                                                totalHeightText = rowHeights.sum().roundToInt().toString()
                                            }
                                        }
                                    },
                                    label = { Text("R${idx + 1}") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.size(width = 76.dp, height = 58.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Border Color
            Text(stringResource(R.string.table_border_color_label), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BORDER_COLORS.forEach { preset ->
                    val selected = borderColor == preset
                    val swatch = Color(preset)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { borderColor = preset }
                            .background(swatch)
                            .border(
                                if (selected) 3.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Rounded.Check, null, tint = if (swatch.luminance() > 0.55f) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val existingCells = editingTable?.cells.orEmpty()
                        val rebuiltCells = mutableListOf<TableCell>()
                        for (r in 0 until rows) {
                            for (c in 0 until cols) {
                                val prev = existingCells.firstOrNull { it.row == r && it.col == c }
                                if (prev != null) {
                                    rebuiltCells.add(prev)
                                } else {
                                    val autoText = when {
                                        hasHeader && r == 0 && c == 0 && tableType == TableType.AUTO_NUMBERED -> "No"
                                        hasHeader && r == 0 -> "Kolom ${c + 1}"
                                        tableType == TableType.AUTO_NUMBERED && c == 0 -> {
                                            val num = if (hasHeader) r else r + 1
                                            num.toString()
                                        }
                                        else -> ""
                                    }
                                    rebuiltCells.add(
                                        TableCell(
                                            row = r,
                                            col = c,
                                            text = autoText,
                                            isBold = hasHeader && r == 0,
                                            alignment = if (c == 0 && tableType == TableType.AUTO_NUMBERED) TextAlignMode.CENTER else TextAlignMode.LEFT
                                        )
                                    )
                                }
                            }
                        }

                        val table = if (editingTable != null) {
                            editingTable.copy(
                                type = tableType,
                                hasHeader = hasHeader,
                                columnWidthsPt = colWidths.toList(),
                                rowHeightsPt = rowHeights.toList(),
                                borderColorArgb = borderColor,
                                borderWidthPt = borderWidth,
                                cells = rebuiltCells
                            )
                        } else {
                            TableElement(
                                pageIndex = pageIndex,
                                type = tableType,
                                normX = 0.09f,
                                normY = 0.28f,
                                hasHeader = hasHeader,
                                columnWidthsPt = colWidths.toList(),
                                rowHeightsPt = rowHeights.toList(),
                                borderColorArgb = borderColor,
                                borderWidthPt = borderWidth,
                                cells = rebuiltCells
                            )
                        }
                        onSaveTable(table)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("confirm_save_table_button")
                ) {
                    Text(stringResource(if (editingTable != null) R.string.action_apply else R.string.table_insert_button))
                }
            }
        }
    }
}

@Composable
private fun CompactStepper(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDecrement, modifier = Modifier.testTag("${testTagPrefix}_minus")) {
                    Icon(Icons.Rounded.Remove, null, modifier = Modifier.size(18.dp))
                }
                Text(value.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = onIncrement, modifier = Modifier.testTag("${testTagPrefix}_plus")) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
