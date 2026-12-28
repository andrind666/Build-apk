package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Indikator koordinat & ukuran langsung (dalam PDF point) di dekat elemen yang dipilih/digeser.
 */
@Composable
fun CoordinateSizeBadge(
    xPt: Float,
    yPt: Float,
    widthPt: Float,
    heightPt: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
        shadowElevation = 4.dp,
        modifier = modifier.testTag("coord_size_badge")
    ) {
        Text(
            text = "X: ${xPt.roundToInt()} pt | Y: ${yPt.roundToInt()} pt | W: ${widthPt.roundToInt()} pt | H: ${heightPt.roundToInt()} pt",
            color = MaterialTheme.colorScheme.inverseOnSurface,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/**
 * Pad panah arah presisi mini (D-Pad) dengan opsi langkah 0.5 pt / 1 pt
 * serta dukungan tekan-dan-tahan untuk menggeser cepat.
 */
@Composable
fun PrecisionNudgePad(
    stepPt: Float,
    onToggleStep: () -> Unit,
    onNudge: (dxPt: Float, dyPt: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestStep by rememberUpdatedState(stepPt)
    val latestOnNudge by rememberUpdatedState(onNudge)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag("precision_nudge_pad")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Step toggle chip (0.5 pt <-> 1 pt)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                onClick = onToggleStep,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("nudge_step_toggle")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.nudge_step_label),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = if (stepPt < 0.75f) "0.5pt" else "1pt",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Left
            NudgeArrowButton(
                icon = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = "Geser kiri",
                testTag = "nudge_left",
                onTrigger = { latestOnNudge(-latestStep, 0f) }
            )

            // Up & Down stacked neatly
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                NudgeArrowButton(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Geser atas",
                    testTag = "nudge_up",
                    onTrigger = { latestOnNudge(0f, -latestStep) }
                )
                NudgeArrowButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Geser bawah",
                    testTag = "nudge_down",
                    onTrigger = { latestOnNudge(0f, latestStep) }
                )
            }

            // Right
            NudgeArrowButton(
                icon = Icons.Rounded.KeyboardArrowRight,
                contentDescription = "Geser kanan",
                testTag = "nudge_right",
                onTrigger = { latestOnNudge(latestStep, 0f) }
            )
        }
    }
}

@Composable
private fun NudgeArrowButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onTrigger: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentOnTrigger by rememberUpdatedState(onTrigger)

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnTrigger() },
                    onPress = {
                        val repeatJob = scope.launch {
                            delay(340L)
                            while (isActive) {
                                currentOnTrigger()
                                delay(65L)
                            }
                        }
                        try {
                            awaitRelease()
                        } finally {
                            repeatJob.cancel()
                        }
                    }
                )
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
