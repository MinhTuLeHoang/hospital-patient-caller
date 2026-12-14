package com.hospital.patientcaller.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

/**
 * Giữ màn hình luôn sáng (FLAG_KEEP_SCREEN_ON) và tự giảm độ sáng khi rảnh.
 * Reset lại bộ đếm mỗi khi ON_RESUME (khi chuyển từ app khác quay lại) để không bị màn hình xám.
 */
@Composable
fun KeepScreenOnContainer(
    keepScreenOn: Boolean,
    dimAfterIdleSeconds: Int,
    dimBrightnessLevel: Float,
    isBusy: Boolean,
    onDimmedChanged: (Boolean) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isDimmed by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    lastInteractionMs = System.currentTimeMillis()
                    isDimmed = false
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isDimmed = false
                    activity?.window?.let { w ->
                        val lp = w.attributes
                        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        w.attributes = lp
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(activity, keepScreenOn) {
        val window = activity?.window
        if (window != null && keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
        }
    }

    LaunchedEffect(isBusy) {
        if (isBusy) {
            lastInteractionMs = System.currentTimeMillis()
            isDimmed = false
        }
    }

    LaunchedEffect(dimAfterIdleSeconds, lastInteractionMs, isBusy) {
        if (dimAfterIdleSeconds <= 0 || isBusy) {
            isDimmed = false
            return@LaunchedEffect
        }
        while (true) {
            val elapsedSec = (System.currentTimeMillis() - lastInteractionMs) / 1000L
            if (elapsedSec >= dimAfterIdleSeconds) {
                isDimmed = true
                break
            }
            delay(1000L)
        }
    }

    LaunchedEffect(isDimmed, dimBrightnessLevel) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        lp.screenBrightness = if (isDimmed) {
            dimBrightnessLevel.coerceIn(0.01f, 0.5f)
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = lp
    }

    LaunchedEffect(isDimmed) {
        onDimmedChanged(isDimmed)
    }

    DisposableEffect(Unit) {
        onDispose { onDimmedChanged(false) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            lastInteractionMs = System.currentTimeMillis()
                            if (isDimmed) isDimmed = false
                        }
                    }
                }
            }
    ) {
        content()

        AnimatedVisibility(
            visible = isDimmed,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .pointerInput(Unit) {
                        detectTapGestures {
                            lastInteractionMs = System.currentTimeMillis()
                            isDimmed = false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.BrightnessLow,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Chế độ tiết kiệm pin — Chạm để sáng lại",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
