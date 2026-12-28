package com.expensetracker.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.expensetracker.app.R
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.AppType
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

data class BottomTab(
    val route: String,
    val label: String,
    val iconRes: Int,
)

val appTabs = listOf(
    BottomTab("home", "Home", R.drawable.ic_tab_home),
    BottomTab("transactions", "Activity", R.drawable.ic_tab_activity),
    BottomTab("agent", "Agent", R.drawable.ic_tab_agent),
    BottomTab("settings", "Settings", R.drawable.ic_sliders_filled),
)

/** Floating Liquid Glass pill navbar with live backdrop blur. */
@Composable
fun AppBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    onAddClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val c = AppTheme.colors
    val pill = RoundedCornerShape(999.dp)
    val glassStyle = HazeStyle(
        backgroundColor = Color(0xFF14110E),
        tints = listOf(HazeTint(Color(0xCC1B1612))),
        blurRadius = 28.dp,
        noiseFactor = 0.08f,
        fallbackTint = HazeTint(Color(0xE61B1612)),
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(
                    elevation = 20.dp,
                    shape = pill,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.65f),
                )
                .clip(pill)
                .then(
                    if (hazeState != null) {
                        Modifier.hazeEffect(state = hazeState, style = glassStyle)
                    } else {
                        Modifier.background(Color(0xE61B1612), pill)
                    }
                )
                .drawWithCache {
                    val h = size.height
                    val inset = 0.5.dp.toPx()
                    val corner = CornerRadius(h / 2f, h / 2f)
                    val rim = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f),
                        ),
                        startY = 0f,
                        endY = h,
                    )
                    onDrawBehind {
                        drawRoundRect(
                            brush = rim,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2, size.height - inset * 2),
                            cornerRadius = corner,
                            style = Stroke(0.8.dp.toPx()),
                        )
                    }
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                appTabs.take(2).forEach { tab ->
                    BottomTabItem(tab = tab, active = currentRoute == tab.route, onNavigate = onNavigate)
                }
            }

            AddButton(onClick = onAddClick)

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                appTabs.drop(2).forEach { tab ->
                    BottomTabItem(tab = tab, active = currentRoute == tab.route, onNavigate = onNavigate)
                }
            }
        }
    }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "addScale",
    )
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(46.dp)
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                ambientColor = c.gold.copy(alpha = 0.35f),
                spotColor = c.gold.copy(alpha = 0.35f),
            )
            .clip(CircleShape)
            .background(c.gold)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = "Add transaction",
            tint = Color(0xFF231B10),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun BottomTabItem(
    tab: BottomTab,
    active: Boolean,
    onNavigate: (String) -> Unit,
) {
    val c = AppTheme.colors
    val activeFraction by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "tabActive",
    )
    val tint by animateColorAsState(
        targetValue = if (active) c.gold else c.textMuted.copy(alpha = 0.75f),
        animationSpec = tween(220),
        label = "tabTint",
    )
    val activeBg by animateColorAsState(
        targetValue = if (active) Color.White.copy(alpha = 0.10f) else Color.Transparent,
        animationSpec = tween(220),
        label = "tabBg",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .graphicsLayer {
                val s = 0.96f + 0.04f * activeFraction
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(999.dp))
            .background(activeBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onNavigate(tab.route) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = AppType.groupLabel.copy(
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.2.sp,
            ),
            color = tint,
        )
    }
}
