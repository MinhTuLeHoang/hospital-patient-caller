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
import kotlinx.coroutines.delay

/**
 * Giữ màn hình luôn sáng (FLAG_KEEP_SCREEN_ON) và tự động giảm độ sáng khi rảnh
 * theo cấu hình dimAfterIdleSeconds & dimBrightnessLevel trong AppSettings.
 */
@Composable
fun KeepScreenOnContainer(
    keepScreenOn: Boolean,
    dimAfterIdleSeconds: Int,
    dimBrightnessLevel: Float,
    isBusy: Boolean,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isDimmed by remember { mutableStateOf(false) }

    DisposableEffect(activity, keepScreenOn) {
        val window = activity?.window
        if (window != null && keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
                    .background(Color.Black.copy(alpha = 0.88f))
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
                        tint = Color(0xFF90CAF9)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Chế độ tiết kiệm pin — Chạm để sáng màn hình",
                        color = Color(0xFFB0BEC5),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
