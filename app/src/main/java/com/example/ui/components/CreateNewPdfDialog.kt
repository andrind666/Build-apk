package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CropLandscape
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.NoteAdd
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.CustomSizeUnit
import com.example.pdf.PageOrientation
import com.example.pdf.PaperCategory
import com.example.pdf.PaperSizePreset
import com.example.pdf.PdfUnits
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dialog/Bottom Sheet modern "Buat PDF Baru" dengan semua ukuran kertas umum:
 * Seri A (A0-A6), Seri B (B4-B5), Standar Amerika/Internasional (Letter, Legal, Tabloid/Ledger, Executive),
 * F4/Folio (210x330 mm), dan Custom Size (mm / cm), plus pilihan orientasi & jumlah halaman awal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateNewPdfDialog(
    onCreatePdf: (fileName: String, widthPt: Float, heightPt: Float, pageCount: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedPreset by remember { mutableStateOf(PaperSizePreset.A4) }
    var orientation by remember { mutableStateOf(PageOrientation.PORTRAIT) }
    var pageCount by remember { mutableIntStateOf(1) }
    var customUnit by remember { mutableStateOf(CustomSizeUnit.MM) }
    var customWidthText by remember { mutableStateOf("210") }
    var customHeightText by remember { mutableStateOf("297") }
    var fileNameInput by remember { mutableStateOf("Dokumen_A4") }
    var fileNameManuallyEdited by remember { mutableStateOf(false) }

    val resolvedDimensionsPt: Pair<Float, Float>? = remember(
        selectedPreset, orientation, customUnit, customWidthText, customHeightText
    ) {
        if (selectedPreset.isCustom) {
            val w = customWidthText.replace(',', '.').toFloatOrNull() ?: return@remember null
            val h = customHeightText.replace(',', '.').toFloatOrNull() ?: return@remember null
            if (w <= 0f || h <= 0f) return@remember null
            val rawW = if (customUnit == CustomSizeUnit.CM) PdfUnits.cmToPt(w) else PdfUnits.mmToPt(w)
            val rawH = if (customUnit == CustomSizeUnit.CM) PdfUnits.cmToPt(h) else PdfUnits.mmToPt(h)
            // Enforce PDF spec reasonable range (10 mm .. 5000 mm)
            if (rawW !in 28f..14400f || rawH !in 28f..14400f) return@remember null
            val s = min(rawW, rawH)
            val l = max(rawW, rawH)
            if (orientation == PageOrientation.PORTRAIT) s to l else l to s
        } else {
            selectedPreset.resolveDimensionsPt(orientation)
        }
    }

    val isValid = resolvedDimensionsPt != null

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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NoteAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.create_pdf_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = stringResource(R.string.create_pdf_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live proportional page preview card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val previewAspect = resolvedDimensionsPt?.let { (w, h) ->
                        (w / h).coerceIn(0.45f, 2.2f)
                    } ?: 0.707f

                    val boxMaxW = 64f
                    val boxMaxH = 64f
                    val (paperW, paperH) = if (previewAspect >= 1f) {
                        boxMaxW to (boxMaxW / previewAspect)
                    } else {
                        (boxMaxH * previewAspect) to boxMaxH
                    }

                    Box(
                        modifier = Modifier.size(68.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = paperW.dp, height = paperH.dp)
                                .shadow(3.dp, RoundedCornerShape(3.dp))
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (selectedPreset.isCustom) {
                                stringResource(R.string.paper_custom_label)
                            } else {
                                selectedPreset.label
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (resolvedDimensionsPt != null) {
                            val (wPt, hPt) = resolvedDimensionsPt
                            val wMm = PdfUnits.ptToMm(wPt).roundToInt()
                            val hMm = PdfUnits.ptToMm(hPt).roundToInt()
                            Text(
                                text = "$wMm × $hMm mm • ${wPt.roundToInt()} × ${hPt.roundToInt()} pt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.create_pdf_invalid_size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        val orientLabel = stringResource(
                            if (orientation == PageOrientation.PORTRAIT) R.string.orientation_portrait
                            else R.string.orientation_landscape
                        )
                        Text(
                            text = stringResource(R.string.create_pdf_preview_meta, orientLabel, pageCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Document Name
            OutlinedTextField(
                value = fileNameInput,
                onValueChange = {
                    fileNameInput = it
                    fileNameManuallyEdited = true
                },
                label = { Text(stringResource(R.string.create_pdf_name_label)) },
                suffix = { Text(".pdf", style = MaterialTheme.typography.bodyMedium) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_pdf_filename_input")
            )

            // Paper Size Selection grouped clearly
            val selectPreset: (PaperSizePreset) -> Unit = { preset ->
                selectedPreset = preset
                if (!fileNameManuallyEdited) {
                    val clean = preset.label.replace(" / ", "_").replace(" ", "_")
                    fileNameInput = "Dokumen_$clean"
                }
            }

            PaperCategoryGroup(
                title = stringResource(R.string.paper_cat_series_a),
                presets = PaperSizePreset.ALL_PRESETS.filter { it.category == PaperCategory.SERIES_A },
                selectedId = selectedPreset.id,
                onSelect = selectPreset
            )

            PaperCategoryGroup(
                title = stringResource(R.string.paper_cat_series_b),
                presets = PaperSizePreset.ALL_PRESETS.filter { it.category == PaperCategory.SERIES_B },
                selectedId = selectedPreset.id,
                onSelect = selectPreset
            )

            PaperCategoryGroup(
                title = stringResource(R.string.paper_cat_us_intl),
                presets = PaperSizePreset.ALL_PRESETS.filter { it.category == PaperCategory.US_INTL },
                selectedId = selectedPreset.id,
                onSelect = selectPreset
            )

            // Indonesia F4/Folio + Custom Size row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.paper_cat_special),
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaperPresetChip(
                        preset = PaperSizePreset.F4_FOLIO,
                        labelOverride = "F4 / Folio",
                        isSelected = selectedPreset.id == PaperSizePreset.F4_FOLIO.id,
                        onClick = { selectPreset(PaperSizePreset.F4_FOLIO) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperPresetChip(
                        preset = PaperSizePreset.CUSTOM,
                        labelOverride = stringResource(R.string.paper_custom_label),
                        isSelected = selectedPreset.isCustom,
                        onClick = { selectPreset(PaperSizePreset.CUSTOM) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Custom Size Input Panel (mm / cm)
            if (selectedPreset.isCustom) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.custom_size_unit_label),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CustomSizeUnit.entries.forEach { unit ->
                                    FilterChip(
                                        selected = customUnit == unit,
                                        onClick = {
                                            if (customUnit != unit) {
                                                val w = customWidthText.replace(',', '.').toFloatOrNull()
                                                val h = customHeightText.replace(',', '.').toFloatOrNull()
                                                if (w != null && h != null) {
                                                    val factor = if (unit == CustomSizeUnit.CM) 0.1f else 10f
                                                    customWidthText = formatCompactNum(w * factor)
                                                    customHeightText = formatCompactNum(h * factor)
                                                }
                                                customUnit = unit
                                            }
                                        },
                                        label = { Text(unit.symbol) },
                                        modifier = Modifier.testTag("custom_unit_${unit.symbol}")
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = customWidthText,
                                onValueChange = { customWidthText = it },
                                label = { Text("${stringResource(R.string.custom_width_label)} (${customUnit.symbol})") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("custom_width_input")
                            )
                            OutlinedTextField(
                                value = customHeightText,
                                onValueChange = { customHeightText = it },
                                label = { Text("${stringResource(R.string.custom_height_label)} (${customUnit.symbol})") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("custom_height_input")
                            )
                        }
                    }
                }
            }

            // Orientation & Page Count Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1.25f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.orientation_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OrientationOptionButton(
                            label = stringResource(R.string.orientation_portrait),
                            icon = Icons.Rounded.CropPortrait,
                            selected = orientation == PageOrientation.PORTRAIT,
                            onClick = { orientation = PageOrientation.PORTRAIT },
                            testTag = "orientation_portrait_button",
                            modifier = Modifier.weight(1f)
                        )
                        OrientationOptionButton(
                            label = stringResource(R.string.orientation_landscape),
                            icon = Icons.Rounded.CropLandscape,
                            selected = orientation == PageOrientation.LANDSCAPE,
                            onClick = { orientation = PageOrientation.LANDSCAPE },
                            testTag = "orientation_landscape_button",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(0.9f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.page_count_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = { if (pageCount > 1) pageCount-- },
                                enabled = pageCount > 1,
                                modifier = Modifier.testTag("page_count_minus_button")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = pageCount.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { if (pageCount < 50) pageCount++ },
                                enabled = pageCount < 50,
                                modifier = Modifier.testTag("page_count_plus_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Footer Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val (wPt, hPt) = resolvedDimensionsPt ?: return@Button
                        onCreatePdf(fileNameInput, wPt, hPt, pageCount)
                    },
                    enabled = isValid,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("confirm_create_pdf_button")
                ) {
                    Icon(Icons.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.create_pdf_confirm))
                }
            }
        }
    }
}

@Composable
private fun PaperCategoryGroup(
    title: String,
    presets: List<PaperSizePreset>,
    selectedId: String,
    onSelect: (PaperSizePreset) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                PaperPresetChip(
                    preset = preset,
                    labelOverride = preset.label,
                    isSelected = selectedId == preset.id,
                    onClick = { onSelect(preset) }
                )
            }
        }
    }
}

@Composable
private fun PaperPresetChip(
    preset: PaperSizePreset,
    labelOverride: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val labelColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("paper_size_${preset.id}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = labelOverride,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preset.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) labelColor.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OrientationOptionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatCompactNum(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return if (rounded == rounded.toInt().toFloat()) {
        rounded.toInt().toString()
    } else {
        rounded.toString()
    }
}
