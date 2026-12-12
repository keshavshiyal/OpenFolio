package com.openfolio.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openfolio.R
import com.openfolio.core.ui.theme.LocalOpenFolioColors

/**
 * Computes consistent responsive horizontal padding across phones, compact screens, and tablets.
 */
fun responsiveHorizontalPadding(maxWidth: Dp): Dp = when {
    maxWidth >= 600.dp -> 24.dp
    maxWidth < 360.dp -> 16.dp
    else -> 20.dp
}

/**
 * Editorial brand header used on the primary Home dashboard.
 */
@Composable
fun OpenFolioBrandHeader(
    modifier: Modifier = Modifier,
    subtitle: String = "Your wealth, locally.",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalOpenFolioColors.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val horizontalPadding = responsiveHorizontalPadding(maxWidth)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_openfolio_logo),
                    contentDescription = "OpenFolio logo",
                    modifier = Modifier.size(34.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "OpenFolio",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

/**
 * Clean, spacious screen header used across Assets, Activity, Inbox, and Settings.
 */
@Composable
fun OpenFolioScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalOpenFolioColors.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val horizontalPadding = responsiveHorizontalPadding(maxWidth)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.brand),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

/**
 * Calm circular icon button used in top headers.
 */
@Composable
fun CircleHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    tint: Color? = null,
) {
    val colors = LocalOpenFolioColors.current
    val resolvedContainer by animateColorAsState(
        targetValue = if (isActive) colors.brandSubtle else colors.surface,
        animationSpec = tween(durationMillis = 180),
        label = "header_btn_container",
    )
    val resolvedBorder by animateColorAsState(
        targetValue = if (isActive) colors.brand.copy(alpha = 0.42f) else colors.border,
        animationSpec = tween(durationMillis = 180),
        label = "header_btn_border",
    )
    val resolvedTint by animateColorAsState(
        targetValue = tint ?: if (isActive) colors.brand else colors.content,
        animationSpec = tween(durationMillis = 180),
        label = "header_btn_tint",
    )

    Surface(
        onClick = onClick,
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        color = resolvedContainer,
        border = BorderStroke(1.dp, resolvedBorder),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Market price sync header button with minimal smooth rotation and border pulse while fetching.
 */
@Composable
fun MarketSyncHeaderButton(
    isSyncing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current

    val rotation: Float
    val borderAlpha: Float
    if (isSyncing) {
        val infiniteTransition = rememberInfiniteTransition(label = "market_sync_anim")
        rotation = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "market_sync_rotation",
        ).value
        borderAlpha = infiniteTransition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "market_sync_border_pulse",
        ).value
    } else {
        rotation = 0f
        borderAlpha = 1f
    }

    val containerColor by animateColorAsState(
        targetValue = if (isSyncing) colors.brandSubtle else colors.surface,
        animationSpec = tween(durationMillis = 200),
        label = "sync_container_color",
    )
    val iconColor by animateColorAsState(
        targetValue = if (isSyncing) colors.brand else colors.content,
        animationSpec = tween(durationMillis = 200),
        label = "sync_icon_color",
    )
    val borderColor = if (isSyncing) {
        colors.brand.copy(alpha = borderAlpha)
    } else {
        colors.border
    }

    Surface(
        onClick = { if (!isSyncing) onClick() },
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = if (isSyncing) "Syncing market prices" else "Refresh market prices",
                tint = iconColor,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = rotation },
            )
        }
    }
}
