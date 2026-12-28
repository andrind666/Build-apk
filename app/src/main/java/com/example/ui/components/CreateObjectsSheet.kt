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
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.ShapeElement
import com.example.pdf.ShapeType
import kotlin.math.roundToInt

private val SHAPE_COLORS = listOf(
    0xFFD9383A.toInt(),
    0xFF2563EB.toInt(),
    0xFF101522.toInt(),
    0xFF059669.toInt(),
    0xFFD97706.toInt(),
    0xFF7C3AED.toInt(),
    0xFF475569.toInt()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateObjectsSheet(
    pageIndex: Int,
    editingShape: ShapeElement? = null,
    onSaveShape: (ShapeElement) -> Unit,
    onOpenCreateTable: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedType by remember(editingShape?.id) { mutableStateOf(editingShape?.type ?: ShapeType.ARROW) }
    var strokeColor by remember(editingShape?.id) { mutableIntStateOf(editingShape?.strokeColorArgb ?: 0xFFD9383A.toInt()) }
    var strokeWidth by remember(editingShape?.id) { mutableFloatStateOf(editingShape?.strokeWidthPt ?: 2.5f) }
    var isDashed by remember(editingShape?.id) { mutableStateOf(editingShape?.isDashed ?: false) }
    var fillColor by remember(editingShape?.id) { mutableStateOf(editingShape?.fillColorArgb) }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(
                    if (editingShape != null) R.string.objects_edit_shape_title
                    else R.string.objects_sheet_title
                ),
                style = MaterialTheme.typography.titleLarge
            )

            // Quick "Buat Grid / Tabel" card (only when inserting new object)
            if (editingShape == null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onDismiss()
                            onOpenCreateTable()
                        }
                        .testTag("objects_create_table_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.GridOn, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.table_create_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.table_create_card_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // Shape type selector row
            Text(stringResource(R.string.objects_shape_type_label), style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedType == ShapeType.LINE,
                    onClick = { selectedType = ShapeType.LINE },
                    leadingIcon = { Icon(Icons.Rounded.HorizontalRule, null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.shape_line)) },
                    modifier = Modifier.testTag("shape_type_line")
                )
                FilterChip(
                    selected = selectedType == ShapeType.ARROW,
                    onClick = { selectedType = ShapeType.ARROW },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.TrendingFlat, null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.shape_arrow)) },
                    modifier = Modifier.testTag("shape_type_arrow")
                )
                FilterChip(
                    selected = selectedType == ShapeType.RECTANGLE,
                    onClick = { selectedType = ShapeType.RECTANGLE },
                    leadingIcon = { Icon(Icons.Rounded.CheckBoxOutlineBlank, null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.shape_rectangle)) },
                    modifier = Modifier.testTag("shape_type_rect")
                )
                FilterChip(
                    selected = selectedType == ShapeType.OVAL,
                    onClick = { selectedType = ShapeType.OVAL },
                    leadingIcon = { Icon(Icons.Rounded.Circle, null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.shape_oval)) },
                    modifier = Modifier.testTag("shape_type_oval")
                )
            }

            // Stroke thickness
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.shape_thickness_label), style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${strokeWidth.roundToInt()} pt",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = strokeWidth,
                    onValueChange = { strokeWidth = it },
                    valueRange = 1f..12f
                )
            }

            // Dashed toggle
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
                    Text(stringResource(R.string.shape_dashed_label), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isDashed, onCheckedChange = { isDashed = it })
                }
            }

            // Stroke color
            Text(stringResource(R.string.shape_stroke_color_label), style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SHAPE_COLORS.forEach { preset ->
                    val selected = strokeColor == preset
                    val swatch = Color(preset)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { strokeColor = preset }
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

            // Optional Fill Color for Rectangle & Oval
            if (selectedType == ShapeType.RECTANGLE || selectedType == ShapeType.OVAL) {
                Text(stringResource(R.string.shape_fill_color_label), style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { fillColor = null }
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                if (fillColor == null) 2.5.dp else 1.dp,
                                if (fillColor == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp))
                    }
                    SHAPE_COLORS.forEach { preset ->
                        val selected = fillColor == preset
                        val swatch = Color(preset)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { fillColor = preset }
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
            }

            // Action row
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
                        val shape = if (editingShape != null) {
                            editingShape.copy(
                                type = selectedType,
                                strokeColorArgb = strokeColor,
                                strokeWidthPt = strokeWidth,
                                isDashed = isDashed,
                                fillColorArgb = if (selectedType == ShapeType.RECTANGLE || selectedType == ShapeType.OVAL) fillColor else null
                            )
                        } else {
                            val defaultW = if (selectedType == ShapeType.LINE || selectedType == ShapeType.ARROW) 0.36f else 0.28f
                            val defaultH = when (selectedType) {
                                ShapeType.LINE, ShapeType.ARROW -> 0f
                                ShapeType.RECTANGLE -> 0.14f
                                ShapeType.OVAL -> 0.16f
                            }
                            ShapeElement(
                                pageIndex = pageIndex,
                                type = selectedType,
                                normX = 0.28f,
                                normY = 0.42f,
                                normWidth = defaultW,
                                normHeight = defaultH,
                                strokeColorArgb = strokeColor,
                                strokeWidthPt = strokeWidth,
                                isDashed = isDashed,
                                fillColorArgb = if (selectedType == ShapeType.RECTANGLE || selectedType == ShapeType.OVAL) fillColor else null
                            )
                        }
                        onSaveShape(shape)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("confirm_save_shape_button")
                ) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(
                            if (editingShape != null) R.string.action_apply else R.string.objects_insert_button
                        )
                    )
                }
            }
        }
    }
}
