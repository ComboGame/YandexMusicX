package ru.combogame.yamusicx.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.ui.theme.*
import ru.combogame.yamusicx.ui.components.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*

@Composable
fun Control(icon: ImageVector, label: String, size: Int = 26, action: (() -> Unit)? = null) {
    IconButton(onClick = { action?.invoke() }, enabled = action != null) {
        Icon(icon, label, Modifier.size(size.dp), tint = Color.White.copy(alpha = if (action == null) .53f else 1f))
    }
}

fun Modifier.swipeUp(action: () -> Unit) = pointerInput(action) {
    var distance = 0f
    detectVerticalDragGestures(
        onDragStart = { distance = 0f },
        onDragEnd = { if (-distance > 54.dp.toPx()) action() }
    ) { change, dy -> change.consume(); distance += dy }
}

@Composable
fun Cover(art: Art?, description: String?, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(4)).background(Panel)) {
        if (art != null) Image(art.cover, description, Modifier.fillMaxSize())
    }
}

