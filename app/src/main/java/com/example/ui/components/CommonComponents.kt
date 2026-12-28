package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.ExportResult
import com.example.ui.theme.FastPdfThemeExtras
import com.example.ui.theme.ThemeMode
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val df = DecimalFormat("#,##0.#")
    return when {
        bytes >= 1024L * 1024L -> "${df.format(bytes / (1024.0 * 1024.0))} MB"
        bytes >= 1024L -> "${df.format(bytes / 1024.0)} KB"
        else -> "$bytes B"
    }
}

@Composable
fun formatRelativeDate(millis: Long): String {
    if (millis <= 0L) return stringResource(R.string.time_just_now)
    val diff = System.currentTimeMillis() - millis
    val mins = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    val currentLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    return when {
        mins < 1 -> stringResource(R.string.time_just_now)
        mins < 60 -> stringResource(R.string.time_mins_ago, mins)
        hours < 24 -> stringResource(R.string.time_hours_ago, hours)
        days < 7 -> stringResource(R.string.time_days_ago, days)
        else -> SimpleDateFormat("dd MMM", currentLocale).format(Date(millis))
    }
}

@Composable
fun ThemeModeButton(
    themeMode: ThemeMode,
    onSelectTheme: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("theme_toggle_button")
        ) {
            Icon(
                imageVector = when (themeMode) {
                    ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                    ThemeMode.LIGHT -> Icons.Rounded.LightMode
                    ThemeMode.DARK -> Icons.Rounded.DarkMode
                },
                contentDescription = stringResource(R.string.cd_theme_toggle),
                modifier = Modifier.size(22.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.theme_mode_system)) },
                leadingIcon = { Icon(Icons.Rounded.BrightnessAuto, contentDescription = null) },
                onClick = {
                    onSelectTheme(ThemeMode.SYSTEM)
                    expanded = false
                },
                trailingIcon = {
                    if (themeMode == ThemeMode.SYSTEM) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.theme_mode_light)) },
                leadingIcon = { Icon(Icons.Rounded.LightMode, contentDescription = null) },
                onClick = {
                    onSelectTheme(ThemeMode.LIGHT)
                    expanded = false
                },
                trailingIcon = {
                    if (themeMode == ThemeMode.LIGHT) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.theme_mode_dark)) },
                leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null) },
                onClick = {
                    onSelectTheme(ThemeMode.DARK)
                    expanded = false
                },
                trailingIcon = {
                    if (themeMode == ThemeMode.DARK) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
        }
    }
}

@Composable
fun LoadingOverlay(
    message: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = message.ifBlank { stringResource(R.string.msg_processing) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun ExportSuccessDialog(
    result: ExportResult,
    onDismiss: () -> Unit,
    onShare: (ExportResult) -> Unit,
    onSaveAsCopy: () -> Unit
) {
    val extras = FastPdfThemeExtras.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(extras.successContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = extras.success,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.export_success_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = extras.successContainer
                ) {
                    Text(
                        text = stringResource(R.string.export_quality_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = extras.onSuccessContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SummaryRow(stringResource(R.string.summary_file), result.fileName)
                        SummaryRow(stringResource(R.string.summary_location), result.savedLocationDisplay)
                        SummaryRow(stringResource(R.string.summary_size), formatBytes(result.fileSizeBytes))
                        SummaryRow(
                            stringResource(R.string.summary_pages),
                            stringResource(R.string.summary_pages_value, result.pageCount)
                        )
                        if (result.addedTextsCount > 0) {
                            SummaryRow(
                                stringResource(R.string.summary_vector_text),
                                stringResource(R.string.summary_vector_text_value, result.addedTextsCount)
                            )
                        }
                        if (result.embeddedFontsCount > 0) {
                            SummaryRow(
                                stringResource(R.string.summary_embedded_fonts),
                                stringResource(R.string.summary_embedded_fonts_value, result.embeddedFontsCount)
                            )
                        }
                        if (result.replacedImagesCount > 0) {
                            val base = stringResource(R.string.summary_replaced_count, result.replacedImagesCount)
                            val jpgPart = if (result.directJpegCount > 0) {
                                stringResource(R.string.summary_direct_jpg, result.directJpegCount)
                            } else ""
                            val losslessPart = if (result.losslessImageCount > 0) {
                                stringResource(R.string.summary_lossless, result.losslessImageCount)
                            } else ""
                            SummaryRow(stringResource(R.string.summary_replaced_images), base + jpgPart + losslessPart)
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSaveAsCopy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_save_as_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_save_as))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onShare(result) },
                modifier = Modifier.testTag("export_share_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_share))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("export_done_button")
            ) {
                Text(stringResource(R.string.action_done))
            }
        }
    )
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
