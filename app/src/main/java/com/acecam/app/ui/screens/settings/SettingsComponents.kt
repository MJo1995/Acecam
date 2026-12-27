package com.acecam.app.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.R
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors
import java.util.Locale

@Composable
internal fun SubPageContainer(
    title: String,
    onBack: () -> Unit,
    onOpenDrawer: () -> Unit,
    content: @Composable () -> Unit
) {
    val s = LocalAceStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = s.backDesc,
                    tint = AceColors.TextPrimary
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = AceColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    painter = painterResource(R.drawable.ic_menu),
                    contentDescription = s.menuDesc,
                    tint = AceColors.TextSecondary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            content()
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun DeveloperBadge(
    name: String,
    onClick: (() -> Unit)? = null
) {
    val badgeModifier = if (onClick != null) {
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    } else {
        Modifier
    }
    Surface(
        modifier = badgeModifier,
        shape = RoundedCornerShape(8.dp),
        color = AceColors.SurfaceElevated,
        border = BorderStroke(1.dp, AceColors.Border)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = AceColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun HubCategoryCard(
    title: String,
    subtitle: String,
    statusBadge: String?,
    statusColor: Color,
    needsAttention: Boolean,
    onClick: () -> Unit,
    @DrawableRes iconRes: Int? = null
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = AceColors.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (needsAttention) AceColors.AmberFlash.copy(alpha = 0.55f) else AceColors.Border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconRes != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (needsAttention) AceColors.AmberFlash.copy(alpha = 0.12f)
                            else AceColors.SurfaceElevated
                        )
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = if (needsAttention) AceColors.AmberFlash else AceColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = AceColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AceColors.TextMuted
                )
            }
            if (statusBadge != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = statusBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = statusColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.ic_chevron_end),
                contentDescription = null,
                tint = AceColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun PermissionActionCard(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    grantedLabel: String,
    missingLabel: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = AceColors.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isGranted) AceColors.SuccessGreen.copy(alpha = 0.35f)
            else AceColors.AmberFlash.copy(alpha = 0.6f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            StatusHeaderRow(
                title = title,
                badge = if (isGranted) grantedLabel else missingLabel,
                badgeColor = if (isGranted) AceColors.SuccessGreen else AceColors.AmberFlash
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AceColors.TextMuted,
                lineHeight = 18.sp
            )
            if (!isGranted) {
                Spacer(modifier = Modifier.height(10.dp))
                AmberActionButton(label = actionLabel, onClick = onAction)
            }
            if (secondaryLabel != null && onSecondaryAction != null) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onSecondaryAction,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AceColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
                ) {
                    Text(secondaryLabel)
                }
            }
        }
    }
}

@Composable
internal fun AmberActionButton(
    label: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.AmberFlash)
    ) {
        Text(label)
    }
}

@Composable
internal fun LightTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    keyboardType: KeyboardType
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AceColors.Background)
            .border(1.dp, AceColors.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = AceColors.TextMuted
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else 3,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(
                color = AceColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            cursorBrush = SolidColor(AceColors.TextPrimary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun StatusHeaderRow(
    title: String,
    badge: String,
    badgeColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = AceColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = badge,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = badgeColor
        )
    }
}

@Composable
internal fun SettingsCard(
    title: String,
    borderColor: Color = AceColors.Border,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = AceColors.Surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title.uppercase(Locale.US),
                style = MaterialTheme.typography.labelMedium,
                color = AceColors.TextMuted,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
internal fun SettingLabel(title: String, subtitle: String? = null) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = AceColors.TextPrimary
    )
    if (subtitle != null) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = AceColors.TextMuted,
            lineHeight = 18.sp
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
internal fun OptionRow(
    options: List<Triple<String, Boolean, Boolean>>,
    onSelectIndex: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEachIndexed { index, (label, selected, enabled) ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) AceColors.SurfaceElevated else Color.Transparent)
                    .border(
                        width = 1.dp,
                        color = if (selected) AceColors.TextPrimary.copy(alpha = 0.35f) else AceColors.Border,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable(enabled = enabled) { onSelectIndex(index) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color = when {
                        !enabled && !selected -> AceColors.TextMuted.copy(alpha = 0.45f)
                        selected -> AceColors.TextPrimary
                        else -> AceColors.TextSecondary
                    }
                )
            }
        }
    }
}
