package com.myjarvis.assistant.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.myjarvis.assistant.ui.theme.MotionSpecs

@Composable
fun StatusPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = dotColor.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun ActiveIndicatorsRow(
    micActive: Boolean,
    accessibilityActive: Boolean,
    appBlocked: Boolean,
    restFallbackActive: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = micActive,
            enter = fadeIn(MotionSpecs.snappySpring()) + scaleIn(MotionSpecs.bouncySpring()),
            exit = fadeOut() + scaleOut()
        ) {
            StatusPill(label = "Mic Active", dotColor = Color(0xFF34D399))
        }
        AnimatedVisibility(
            visible = accessibilityActive,
            enter = fadeIn(MotionSpecs.snappySpring()) + scaleIn(MotionSpecs.bouncySpring()),
            exit = fadeOut() + scaleOut()
        ) {
            StatusPill(
                label = if (appBlocked) "Shielded App" else "Screen Ready",
                dotColor = if (appBlocked) Color(0xFFFB7185) else Color(0xFF38BDF8)
            )
        }
        AnimatedVisibility(
            visible = restFallbackActive,
            enter = fadeIn(MotionSpecs.snappySpring()) + scaleIn(MotionSpecs.bouncySpring()),
            exit = fadeOut() + scaleOut()
        ) {
            StatusPill(label = "REST Fallback", dotColor = Color(0xFFFBBF24))
        }
    }
}
