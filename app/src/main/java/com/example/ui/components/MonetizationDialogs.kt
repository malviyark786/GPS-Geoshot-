package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalGeoLensColors

/**
 * Transparent pre-ad confirmation dialog for voluntary Rewarded Video Ads.
 * Clearly explains the exact reward and that the reward is granted only upon completion.
 */
@Composable
fun RewardedOfferDialog(
    title: String,
    rewardDescription: String,
    onWatchAd: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WorkspacePremium,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = rewardDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(
                        text = stringResource(R.string.rewarded_completion_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onWatchAd,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("rewarded_offer_watch_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.rewarded_watch_ad_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("rewarded_offer_dismiss_button"),
            ) {
                Text(text = stringResource(R.string.rewarded_not_now_action))
            }
        },
    )
}

/**
 * Accessible in-app Privacy Policy dialog available from AuthScreen and Stamp Studio,
 * matching the hosted Google Play Privacy Policy (`docs/privacy-policy.html`).
 */
@Composable
fun PrivacyPolicyDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val extended = LocalGeoLensColors.current
    val effectiveDate = stringResource(R.string.privacy_policy_effective_date)
    val contactEmail = stringResource(R.string.privacy_policy_contact_email)
    val hostedUrl = stringResource(R.string.privacy_policy_url).trim()
    val hasValidHostedUrl = hostedUrl.startsWith("https://") || hostedUrl.startsWith("http://")

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Policy,
                contentDescription = null,
                tint = extended.gpsLock,
                modifier = Modifier.size(28.dp),
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.privacy_policy_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = effectiveDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PolicyParagraph(
                    heading = "1. Camera, Photos & Storage",
                    body = "GPS GeoShot uses your camera solely to capture geotagged photos saved directly on your device in Pictures/GPSGeoShot. When importing existing photos, the Android Photo Picker is used so the app only sees the specific photo you select.",
                )
                PolicyParagraph(
                    heading = "2. Foreground Location & Sensors",
                    body = "Precise and approximate GPS coordinates, elevation, address, and compass heading are read only while the app is open in the foreground to stamp photos and generate optional KML/GPX exports. Background location is never collected.",
                )
                PolicyParagraph(
                    heading = "3. Guest Mode & Optional Cloud Backup",
                    body = "You can use GPS GeoShot completely locally in Guest Mode without signing in. If you optionally sign in with Google, your account profile (name, email, photo URL) and photo metadata (coordinates, timestamps, notes, and Stamp Studio settings) are securely synced to your private Firebase Cloud Firestore account. Full-resolution images remain on your device.",
                )
                PolicyParagraph(
                    heading = "4. Advertising & Google AdMob (UMP)",
                    body = "GPS GeoShot displays ads via Google AdMob (Banner, Interstitial, and optional Rewarded Video ads). AdMob may collect advertising identifiers, approximate location, and ad interaction data. You can manage consent under Google's User Messaging Platform (UMP) or enable Non-Personalized Ads anytime in Stamp Studio → Privacy & Ad Consent.",
                )
                PolicyParagraph(
                    heading = "5. Data Rights & Account Deletion",
                    body = "You can delete local photos anytime, revoke Camera or Location permissions in Android Settings, or permanently delete your cloud account and all synced Firestore records directly in Stamp Studio → Cloud Sync & Account → Delete Cloud Account.",
                )
                PolicyParagraph(
                    heading = "6. Children's Privacy & Security",
                    body = "GPS GeoShot is not directed to children under 13. All cloud communication is encrypted in transit via HTTPS/TLS and protected by per-user Firestore security rules. We do not sell your personal data.",
                )
                PolicyParagraph(
                    heading = "7. Contact Developer",
                    body = "For privacy questions or cloud account deletion requests, email $contactEmail.",
                )

                if (hasValidHostedUrl) {
                    Spacer(modifier = Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(hostedUrl))
                                context.startActivity(intent)
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    "Unable to open browser",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("privacy_policy_open_web_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(text = stringResource(R.string.privacy_policy_view_online))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("privacy_policy_close_button"),
            ) {
                Text(text = stringResource(R.string.privacy_policy_close))
            }
        },
    )
}

@Composable
private fun PolicyParagraph(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

