package com.excavplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.excavplayer.ui.theme.rememberSystemReducedMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex

data class InWindowDialogData(
    val onDismiss: () -> Unit,
    val content: @Composable () -> Unit
)

@Stable
class InWindowDialogHostState {
    var dialogData by mutableStateOf<InWindowDialogData?>(null)
        private set
    var isVisible by mutableStateOf(false)
        private set
    var activeKey by mutableStateOf<Any?>(null)
        private set
    var generation by mutableIntStateOf(0)
        private set

    fun show(key: Any, data: InWindowDialogData) {
        if (activeKey != key || !isVisible) {
            generation++
        }
        activeKey = key
        dialogData = data
        isVisible = true
    }

    fun updateIfKey(key: Any, data: InWindowDialogData) {
        if (activeKey == key && isVisible) {
            dialogData = data
        }
    }

    fun dismiss() {
        if (isVisible) {
            isVisible = false
            activeKey = null
            dialogData?.onDismiss?.invoke()
        }
    }

    fun hideIfKey(key: Any) {
        if (activeKey == key) {
            isVisible = false
            activeKey = null
        }
    }
}

val LocalInWindowDialogHost = staticCompositionLocalOf<InWindowDialogHostState?> { null }

@Composable
fun InWindowDialogHost(
    host: InWindowDialogHostState,
    modifier: Modifier = Modifier
) {
    val isVisible = host.isVisible
    val dialogData = host.dialogData

    BackHandler(enabled = isVisible) {
        host.dismiss()
    }

    val reducedMotion = rememberSystemReducedMotion()

    AnimatedVisibility(
        visible = isVisible,
        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(140)),
        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(100)),
        modifier = modifier
            .fillMaxSize()
            .zIndex(98f)
    ) {
        if (dialogData != null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { host.dismiss() }
                        )
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                    contentAlignment = Alignment.Center
                ) {
                    key(host.generation) {
                        Box(
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                        ) {
                            dialogData.content()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExcavDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    val host = LocalInWindowDialogHost.current
    if (host == null) {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            content = content
        )
        return
    }

    val dialogKey = remember { Any() }
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    val data = InWindowDialogData(
        onDismiss = { currentOnDismiss() },
        content = content
    )

    SideEffect {
        host.updateIfKey(dialogKey, data)
    }

    DisposableEffect(dialogKey) {
        host.show(dialogKey, data)
        onDispose {
            host.hideIfKey(dialogKey)
        }
    }
}

@Composable
fun ExcavGlassDialog(
    onDismissRequest: () -> Unit,
    widthFraction: Float = 0.90f,
    content: @Composable () -> Unit
) {
    ExcavDialog(onDismissRequest = onDismissRequest) {
        val dialogShape = remember { RoundedCornerShape(22.dp) }
        AnimatedDialogContainer(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .wrapContentHeight()
                .shadow(elevation = 24.dp, shape = dialogShape, spotColor = Color.Black.copy(alpha = 0.5f))
                .glassDialogSurface(shape = dialogShape)
                .padding(22.dp)
        ) {
            content()
        }
    }
}
