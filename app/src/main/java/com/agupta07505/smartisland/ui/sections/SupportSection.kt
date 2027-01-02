/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.R
import com.agupta07505.smartisland.ui.SettingsCard
import com.agupta07505.smartisland.ui.components.ClickableRowItem
import com.agupta07505.smartisland.util.runCatchingLogged

private const val TAG = "SupportSection"

@Composable
fun SupportSection() {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.support_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                ClickableRowItem(
                    label = stringResource(R.string.star_on_github),
                    subtitle = stringResource(R.string.star_on_github_desc),
                    icon = Icons.Rounded.Star,
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/agupta07505/SmartIsland"))
                        runCatchingLogged(TAG, "Failed to open Star on GitHub link") {
                            context.startActivity(intent)
                        } ?: context.showToast(context.getString(R.string.link_cannot_open))
                    }
                )
                SettingsDivider(0.25f)

                ClickableRowItem(
                    label = stringResource(R.string.join_telegram),
                    subtitle = stringResource(R.string.join_telegram_desc),
                    icon = Icons.Rounded.People,
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://telegram.me/SmartIslandApp"))
                        runCatchingLogged(TAG, "Failed to open Telegram Community link") {
                            context.startActivity(intent)
                        } ?: context.showToast(context.getString(R.string.link_cannot_open))
                    }
                )
                SettingsDivider(0.25f)

                ClickableRowItem(
                    label = stringResource(R.string.request_feature),
                    subtitle = stringResource(R.string.request_feature_desc),
                    icon = Icons.Rounded.Feedback,
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/agupta07505/SmartIsland/issues/new?template=feature_request.md"))
                        runCatchingLogged(TAG, "Failed to open Feature Request link") {
                            context.startActivity(intent)
                        } ?: context.showToast(context.getString(R.string.link_cannot_open))
                    }
                )
                SettingsDivider(0.25f)

                ClickableRowItem(
                    label = stringResource(R.string.report_bug),
                    subtitle = stringResource(R.string.report_bug_desc),
                    icon = Icons.Rounded.BugReport,
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/agupta07505/SmartIsland/issues/new?template=bug_report.md"))
                        runCatchingLogged(TAG, "Failed to open Bug Report link") {
                            context.startActivity(intent)
                        } ?: context.showToast(context.getString(R.string.link_cannot_open))
                    }
                )
                SettingsDivider(0.25f)

                ClickableRowItem(
                    label = stringResource(R.string.license_title),
                    subtitle = stringResource(R.string.license_desc),
                    icon = Icons.Rounded.Gavel,
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/agupta07505/SmartIsland/blob/main/LICENSE"))
                        runCatchingLogged(TAG, "Failed to open License link") {
                            context.startActivity(intent)
                        } ?: context.showToast(context.getString(R.string.link_cannot_open))
                    }
                )
            }
        }
    }
}
