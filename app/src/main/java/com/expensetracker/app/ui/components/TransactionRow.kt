package com.expensetracker.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.ui.feature.home.Currency
import com.expensetracker.app.ui.feature.home.categoryColor
import com.expensetracker.app.ui.feature.home.categoryIcon
import com.expensetracker.app.ui.feature.home.formatAmount
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.AppType
import com.expensetracker.app.ui.theme.Manrope
import androidx.compose.ui.graphics.painter.Painter
import java.time.format.DateTimeFormatter

private val rowDate = DateTimeFormatter.ofPattern("d MMM")

private val rowTitleStyle = TextStyle(
    fontFamily = Manrope,
    fontWeight = FontWeight.SemiBold,
    fontSize = 15.sp,
    lineHeight = 20.sp,
    letterSpacing = (-0.1).sp,
)

/** Shared transaction card used by Home "Recent activity" and the Activity ledger. */
@Composable
fun TransactionRow(
    transaction: Transaction,
    currency: Currency,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AppTheme.colors
    val catColor = if (transaction.isIncome) c.income else categoryColor(transaction.category)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
        label = "rowScale",
    )
    val glow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0.72f,
        animationSpec = tween(180),
        label = "rowGlow",
    )
    val bg by animateColorAsState(
        targetValue = if (pressed) c.cardRaised.copy(alpha = 0.88f) else c.card.copy(alpha = 0.58f),
        animationSpec = tween(140),
        label = "rowBg",
    )

    val meta = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append(transaction.category.displayName)
        }
        transaction.displayAccount?.takeIf { it.isNotBlank() }?.let {
            append("  ·  ")
            append(it)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .drawBehind {
                // Category-tinted ambient light on the leading edge.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            catColor.copy(alpha = 0.065f * glow),
                            Color.Transparent,
                        ),
                        center = Offset(0f, size.height * 0.5f),
                        radius = size.width * 0.52f,
                    )
                )
                // Soft top sheen so the card feels lit, not flat.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.03f * glow),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = size.height * 0.48f,
                    )
                )
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .drawBehind {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                catColor.copy(alpha = 0.16f * glow),
                                catColor.copy(alpha = 0.055f),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        )
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.07f),
                                Color.Transparent,
                            ),
                            endY = size.height * 0.55f,
                        )
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = categoryIcon(transaction.category),
                contentDescription = null,
                tint = lerp(catColor, Color.White, 0.20f),
                modifier = Modifier.size(25.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = transaction.displayTitle,
                style = rowTitleStyle,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = catColor.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatAmount(transaction.amount, currency),
                style = AppType.amount(15, FontWeight.SemiBold),
                color = if (transaction.isIncome) c.income else c.expense,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = relativeDayLabel(transaction.date),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = c.textFaint,
                maxLines = 1,
            )
        }
    }
}

private fun relativeDayLabel(date: java.time.LocalDate): String {
    val today = java.time.LocalDate.now()
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(rowDate)
    }
}
