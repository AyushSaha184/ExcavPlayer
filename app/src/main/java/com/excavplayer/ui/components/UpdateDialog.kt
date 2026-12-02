package com.excavplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.excavplayer.ui.theme.rememberSystemReducedMotion
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.excavplayer.ui.theme.ExcavPalette
import com.excavplayer.ui.theme.ExcavShapes
import com.excavplayer.update.GitHubAsset
import com.excavplayer.update.UpdateState
import java.io.File

@Composable
fun UpdateDialog(
    updateState: UpdateState,
    onDownload: (GitHubAsset) -> Unit,
    onInstall: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val isBusy = updateState is UpdateState.Downloading || updateState is UpdateState.Installing
    val isVisible = updateState is UpdateState.UpdateAvailable ||
        updateState is UpdateState.Downloading ||
        updateState is UpdateState.Installing ||
        updateState is UpdateState.ReadyToInstall

    BackHandler(enabled = isVisible) {
        if (updateState !is UpdateState.Installing) {
            onDismiss()
        }
    }

    val reducedMotion = rememberSystemReducedMotion()

    AnimatedVisibility(
        visible = isVisible,
        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(140)),
        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(100)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // Semi-transparent scrim backdrop (lighter during update so background skeleton stays legible)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isBusy) 0.40f else 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (!isBusy) {
                                onDismiss()
                            }
                        }
                    )
            )

            val dialogShape = remember { RoundedCornerShape(26.dp) }

            // In-window Liquid Glass Dialog Card (shares exact same window and backdrop layer as BottomNav)
            AnimatedDialogContainer(
                modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .wrapContentHeight()
                    .shadow(elevation = 24.dp, shape = dialogShape, spotColor = Color.Black.copy(alpha = 0.5f))
                    .glassDialogSurface(shape = dialogShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {} // Consume clicks inside the dialog card
                    )
                    .padding(22.dp)
            ) {
                when (updateState) {
                    is UpdateState.UpdateAvailable -> {
                        UpdateAvailableContent(
                            updateState = updateState,
                            onDownload = onDownload,
                            onDismiss = onDismiss
                        )
                    }

                    is UpdateState.Downloading -> {
                        DownloadingContent(
                            updateState = updateState,
                            onCancel = onDismiss
                        )
                    }

                    is UpdateState.Installing -> {
                        InstallingContent()
                    }

                    is UpdateState.ReadyToInstall -> {
                        ReadyToInstallContent(
                            updateState = updateState,
                            onInstall = onInstall,
                            onDismiss = onDismiss
                        )
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableContent(
    updateState: UpdateState.UpdateAvailable,
    onDownload: (GitHubAsset) -> Unit,
    onDismiss: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Header with Icon, Title, and Pill Version Badge (matching UI monochrome glass palette)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = ExcavPalette.Text,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Update Available",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = ExcavShapes.Pill,
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                    ) {
                        Text(
                            text = "v${updateState.currentVersion} → v${updateState.newVersion}",
                            color = ExcavPalette.TextSecondary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.5.dp)
                        )
                    }

                    updateState.apkAsset?.let { asset ->
                        Surface(
                            shape = ExcavShapes.Pill,
                            color = Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                        ) {
                            Text(
                                text = formatFileSize(asset.size),
                                color = ExcavPalette.TextMuted,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Release Notes Section
        Text(
            text = "What's New",
            color = ExcavPalette.TextSecondary,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
        )
        Spacer(Modifier.height(8.dp))

        val isGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
                .then(if (isGlass) Modifier.liquidGlassRim(RoundedCornerShape(16.dp)) else Modifier)
                .darkUltraThinBlur(
                    shape = RoundedCornerShape(16.dp),
                    backgroundColor = Color(0x66161920),
                    strokeColor = Color.White.copy(alpha = 0.08f)
                )
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                val bodyText = updateState.release.body?.trim()?.ifEmpty { "Performance improvements and bug fixes." }
                    ?: "Performance improvements and bug fixes."
                Text(
                    text = bodyText,
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Perfectly Aligned Pill Action Buttons (Monochrome Glass & Titanium CTA)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Secondary "Later" Pill Button
            LiquidGlassButton(
                onClick = onDismiss
            ) {
                Text(
                    text = "Later",
                    color = ExcavPalette.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                )
            }

            Spacer(Modifier.width(10.dp))

            val context = androidx.compose.ui.platform.LocalContext.current
            // Primary "Update" Pill Button
            LiquidGlassButton(
                onClick = {
                    val asset = updateState.apkAsset
                    if (asset != null) {
                        onDownload(asset)
                    } else {
                        val url = updateState.release.htmlUrl.ifEmpty { "https://github.com/AyushSaha184/ExcavPlayer/releases" }
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                        onDismiss()
                    }
                },
                isPrimary = true
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Update",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun DownloadingContent(
    updateState: UpdateState.Downloading,
    onCancel: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = ExcavPalette.Silver,
                    strokeWidth = 2.5.dp
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Downloading Update",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${formatFileSize(updateState.bytesDownloaded)} / ${formatFileSize(updateState.totalBytes)}",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Linear progress bar
        LinearProgressIndicator(
            progress = { updateState.progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(ExcavShapes.Pill),
            color = ExcavPalette.Silver,
            trackColor = ExcavPalette.Line
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = ExcavShapes.Pill,
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Text(
                    text = "${(updateState.progress * 100).toInt()}%",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            LiquidGlassButton(
                onClick = onCancel,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Cancel",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun InstallingContent() {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = ExcavPalette.Silver,
                    strokeWidth = 2.5.dp
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Installing Update",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Applying package update…",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(ExcavShapes.Pill),
            color = ExcavPalette.Silver,
            trackColor = ExcavPalette.Line
        )
    }
}

@Composable
private fun ReadyToInstallContent(
    updateState: UpdateState.ReadyToInstall,
    onInstall: (File) -> Unit,
    onDismiss: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.InstallMobile,
                    contentDescription = null,
                    tint = ExcavPalette.Text,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Ready to Install",
                    color = ExcavPalette.Text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Update downloaded successfully",
                    color = ExcavPalette.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassButton(
                onClick = onDismiss
            ) {
                Text(
                    text = "Later",
                    color = ExcavPalette.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    )
                )
            }

            Spacer(Modifier.width(10.dp))

            LiquidGlassButton(
                onClick = { onInstall(updateState.apkFile) },
                isPrimary = true
            ) {
                Icon(
                    imageVector = Icons.Default.InstallMobile,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Install",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                )
            }
        }
    }
}
