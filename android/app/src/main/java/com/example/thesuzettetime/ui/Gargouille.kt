package com.example.thesuzettetime.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.getValue
import com.example.thesuzettetime.R

/** Width / height of the Gargouille layers (2100 x 1646, shared with Satanael: projet/gargouille). */
const val GARGOUILLE_RATIO = 2100f / 1646f

// Bottom of the flame, where the wick is: the flame flickers around this point (fractions of the image).
private val WICK = TransformOrigin(1726f / 2100f, 956f / 1646f)

/**
 * Gargouille, the owl of The Suzette Time, reading behind her book. While [reading] her eyes are open and the
 * candle burns with a gentle flicker; otherwise her eyes are closed and the candle is out. The three layers
 * (body, eyelids, flame) have the same size, so they are simply stacked.
 */
@Composable
fun Gargouille(reading: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(GARGOUILLE_RATIO)) {
        Image(painterResource(R.drawable.gargouille_corps), null, Modifier.fillMaxSize())
        if (reading) {
            val flicker = rememberInfiniteTransition(label = "flame")
            val height by flicker.animateFloat(
                0.92f, 1.06f, infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "flame_height",
            )
            val sway by flicker.animateFloat(
                -2.5f, 2.5f, infiniteRepeatable(tween(690, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "flame_sway",
            )
            Image(
                painterResource(R.drawable.gargouille_flamme), null,
                Modifier.fillMaxSize().testTag("gargouille_flame").graphicsLayer {
                    transformOrigin = WICK
                    scaleY = height
                    rotationZ = sway
                    alpha = 0.85f + 0.15f * height
                },
            )
        } else {
            Image(painterResource(R.drawable.gargouille_paupieres), null, Modifier.fillMaxSize().testTag("gargouille_eyelids"))
        }
    }
}
