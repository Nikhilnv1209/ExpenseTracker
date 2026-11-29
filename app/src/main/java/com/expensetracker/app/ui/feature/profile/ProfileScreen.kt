package com.expensetracker.app.ui.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.expensetracker.app.ui.components.WarmBackdrop
import com.expensetracker.app.ui.theme.AppTheme

@Composable
fun ProfileScreen(onBack: () -> Unit, onOpenSettings: () -> Unit, onManageAccounts: () -> Unit) {
    val c = AppTheme.colors
    Box(Modifier.fillMaxSize()) {
        WarmBackdrop()
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = c.gold)
                }
                Text("Profile", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            }
            Spacer(Modifier.height(24.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(80.dp).clip(CircleShape).background(c.cardRaised), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = c.gold, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Personal profile", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Local vault", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
            }
            Spacer(Modifier.height(32.dp))
            Text("ACCOUNT & PREFERENCES", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.cardRaised.copy(alpha = 0.6f))) {
                ProfileRow(Icons.Rounded.AccountBalance, "Linked accounts", onManageAccounts)
                ProfileRow(Icons.Rounded.Settings, "Settings", onOpenSettings)
            }
        }
    }
}

@Composable
private fun ProfileRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = AppTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = c.gold, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.textMuted)
    }
}
