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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.expensetracker.app.R
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.AppType
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassOptics
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass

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

/**
 * Floating liquid-glass tab bar.
 *
 * Material is Haze 2 refraction-driven glass: warm low-alpha tint, backdrop blur,
 * edge refraction and specular rim. Geometry is concentric: bar 60dp (r 30dp),
 * active item 44dp (r 22dp), add button 44dp (r 22dp).
 */
@Composable
fun AppBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    onAddClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val c = AppTheme.colors
    val pill = RoundedCornerShape(30.dp)
    val glassStyle = remember(c) {
        GlassStyle.clear.then {
            shape(pill)
            tint(Color(0xFF191612).copy(alpha = 0.28f))
            backgroundColor(Color.Transparent)
            optics(
                GlassOptics.clear.copy(
                    blurRadius = OpticalSizeValue.Fixed(18.dp),
                    refractionDisplacement = 32.dp,
                    refractionStrength = 0.85f,
                )
            )
            specularIntensity(0.42f)
            edgeShadow(Color.Black.copy(alpha = 0.22f))
            ambientResponse(0.14f)
            contrast(0.04f)
            whitePoint(-0.08f)
            chromaMultiplier(1.04f)
            rimHighlight(0.55f, 1.dp, 0f)
            edgeOutline(Color.Black.copy(alpha = 0.35f), 0.7.dp, 0f)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = pill,
                    ambientColor = Color.Black.copy(alpha = 0.26f),
                    spotColor = Color.Black.copy(alpha = 0.32f),
                )
                .then(
                    if (hazeState != null) {
                        Modifier.hazeGlass(
                            input = HazeInput.Backdrop(hazeState),
                            style = glassStyle,
                        )
                    } else {
                        Modifier
                            .clip(pill)
                            .background(Color(0xD91E1A16))
                    }
                )
                .padding(horizontal = 8.dp),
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
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 600f),
        label = "addScale",
    )
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(44.dp)
            .shadow(
                elevation = 4.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.25f),
                spotColor = Color.Black.copy(alpha = 0.30f),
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
            modifier = Modifier.size(22.dp),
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
    val tint by animateColorAsState(
        targetValue = if (active) c.textPrimary else c.textFaint,
        animationSpec = tween(200),
        label = "tabTint",
    )
    val activeBg by animateColorAsState(
        targetValue = if (active) Color(0xFFFAF7F2).copy(alpha = 0.09f) else Color.Transparent,
        animationSpec = tween(200),
        label = "tabBg",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(activeBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onNavigate(tab.route) }
            .padding(horizontal = 10.dp),
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = AppType.groupLabel.copy(
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.1.sp,
            ),
            color = tint,
        )
    }
}
