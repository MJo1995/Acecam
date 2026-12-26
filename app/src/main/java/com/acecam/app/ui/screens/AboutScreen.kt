package com.acecam.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.BuildConfig
import com.acecam.app.R
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalAceStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
    ) {
        // Top bar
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
                text = s.aboutTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = AceColors.TextPrimary,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // App Identity Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AceCam",
                            style = MaterialTheme.typography.headlineLarge,
                            color = AceColors.TextPrimary
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AceColors.SurfaceElevated,
                            border = BorderStroke(1.dp, AceColors.Border)
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = AceColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = s.aboutDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AceColors.TextSecondary,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AceColors.Background,
                        border = BorderStroke(1.dp, AceColors.Border)
                    ) {
                        Text(
                            text = s.offlineBadge,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = AceColors.SuccessGreen,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Key Highlights Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = s.aboutHighlightsHeader,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = AceColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = s.aboutHighlightsBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextSecondary,
                        lineHeight = 20.sp
                    )
                }
            }

            // Developer Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = s.developerHeader,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = AceColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Mohammed Youssuf",
                        style = MaterialTheme.typography.titleMedium,
                        color = AceColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "@MJo1995",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = AceColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = s.developerBio,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                }
            }

            // Links Card (opened in user's browser via ACTION_VIEW — zero INTERNET permission)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    AboutLinkRow(
                        title = s.aboutCheckUpdatesTitle,
                        subtitle = s.aboutCheckUpdatesSubtitle(BuildConfig.VERSION_NAME),
                        onClick = { onOpenUrl(com.acecam.app.data.UpdateReminderPolicy.LATEST_RELEASE_URL) }
                    )
                    HorizontalDivider(
                        color = AceColors.Border,
                        thickness = 1.dp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    AboutLinkRow(
                        title = s.githubProfileTitle,
                        subtitle = "github.com/MJo1995",
                        onClick = { onOpenUrl("https://github.com/MJo1995") }
                    )
                    HorizontalDivider(
                        color = AceColors.Border,
                        thickness = 1.dp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    AboutLinkRow(
                        title = s.sourceCodeTitle,
                        subtitle = "github.com/MJo1995/Acecam",
                        onClick = { onOpenUrl("https://github.com/MJo1995/Acecam") }
                    )
                    HorizontalDivider(
                        color = AceColors.Border,
                        thickness = 1.dp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    AboutLinkRow(
                        title = s.reportIssueTitle,
                        subtitle = s.reportIssueSubtitle,
                        onClick = { onOpenUrl("https://github.com/MJo1995/Acecam/issues") }
                    )
                }
            }

            // License & Open-Source Credits Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = s.privacySectionHeader,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = AceColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = s.privacySectionBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                }
            }

            // Google Play Protect Sideload Transparency Note
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = s.playProtectNoteHeader,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = AceColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = s.playProtectNoteBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = AceColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = AceColors.TextMuted
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_open_external),
            contentDescription = title,
            tint = AceColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}
