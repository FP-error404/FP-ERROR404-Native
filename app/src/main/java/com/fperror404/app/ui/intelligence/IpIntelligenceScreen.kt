package com.fperror404.app.ui.intelligence

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fperror404.domain.model.AssetReference

private val ScreenBackground = Color(0xFF0B1020)
private val CardBackground = Color(0xFF17182B)
private val ElevatedBackground = Color(0xFF25243D)
private val SakuraPink = Color(0xFFFFB7C5)
private val DeepPurple = Color(0xFF4A3B67)
private val Violet = Color(0xFFBCA8E8)
private val MainText = Color(0xFFF5F2FA)
private val MutedText = Color(0xFFC0C6D9)
private val SubtleBorder = Color(0xFF595572)

@Composable
fun IpIntelligenceScreen(
    viewModel: IpIntelligenceViewModel,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    state.pendingConsentAsset?.let { asset ->
        LookupConsentDialog(
            ipAddress = asset.normalizedValue,
            onConfirm = viewModel::confirmLookupConsent,
            onDismiss = viewModel::dismissLookupConsent,
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground),
        contentPadding = PaddingValues(
            start = 18.dp,
            top = 24.dp,
            end = 18.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(listOf(DeepPurple, Color(0xFF3A3558))),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "◈",
                            color = MainText,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FP-ERROR404 / INTELLIGENCE",
                            color = SakuraPink,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "IP INTELLIGENCE",
                            color = MainText,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    ModuleBadge(text = "M04.2", color = Violet)
                }

                Text(
                    text = "Validate IP literals, save them locally, and optionally look them up.",
                    color = MutedText,
                    style = MaterialTheme.typography.bodyMedium,
                )

                LocalModeBanner()

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = CardBackground,
                    border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(listOf(DeepPurple, SubtleBorder, Violet.copy(alpha = 0.55f))),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "TARGET ADDRESS",
                                color = MainText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "IPv4 / IPv6",
                                color = Violet,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }

                        OutlinedTextField(
                            value = state.input,
                            onValueChange = viewModel::onInputChanged,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "203.0.113.10 or 2001:db8::1",
                                    color = MutedText.copy(alpha = 0.8f),
                                )
                            },
                            leadingIcon = {
                                Text(
                                    text = "IP",
                                    color = SakuraPink,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Black,
                                )
                            },
                            shape = RoundedCornerShape(13.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { viewModel.saveLocally() },
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MainText,
                                unfocusedTextColor = MainText,
                                cursorColor = SakuraPink,
                                focusedBorderColor = SakuraPink,
                                unfocusedBorderColor = SubtleBorder,
                                focusedLeadingIconColor = SakuraPink,
                                unfocusedLeadingIconColor = Violet,
                            ),
                        )

                        Button(
                            onClick = viewModel::saveLocally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            enabled = !state.isSaving,
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SakuraPink,
                                contentColor = Color.White,
                                disabledContainerColor = DeepPurple.copy(alpha = 0.55f),
                                disabledContentColor = Color.White.copy(alpha = 0.75f),
                            ),
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text("SAVING LOCALLY", fontWeight = FontWeight.Bold)
                            } else {
                                Text("VALIDATE & SAVE LOCALLY", fontWeight = FontWeight.Bold)
                            }
                        }

                        Text(
                            text = "M02 validator · M03 Room storage · no network on save",
                            color = MutedText,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                state.message?.let { feedback ->
                    FeedbackCard(message = feedback)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RECENT ACTIVITY",
                        color = MainText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "IPs stored on this device · lookup is optional",
                        color = MutedText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                ModuleBadge(
                    text = "${state.recentIpAssets.size} SAVED",
                    color = Violet,
                )
            }
        }

        if (state.recentIpAssets.isEmpty()) {
            item { EmptyActivityCard() }
        } else {
            items(
                items = state.recentIpAssets,
                key = AssetReference::id,
            ) { asset ->
                RecentIpAssetCard(
                    asset = asset,
                    status = ipAssetStatus(asset, state.lookupInProgressAssetId),
                    lookupEnabled = state.lookupInProgressAssetId == null,
                    onLookup = { viewModel.requestLookup(asset) },
                )
            }
        }

        item {
            Text(
                text = "SAVING IS LOCAL ONLY · AN IP LEAVES THIS DEVICE ONLY WHEN YOU TAP LOOKUP",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                color = MutedText.copy(alpha = 0.75f),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun LocalModeBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = Color(0xFF25243D),
        border = BorderStroke(1.dp, DeepPurple.copy(alpha = 0.8f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(SakuraPink),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LOCAL-FIRST MODE",
                    color = SakuraPink,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Saving never uses the network. An IP is sent to ipwho.is (third party, over HTTPS) only after you tap LOOKUP and confirm.",
                    color = MutedText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun FeedbackCard(message: IpIntelligenceMessage) {
    val accent = when (message.type) {
        IpMessageType.SUCCESS -> Violet
        IpMessageType.INFO -> Color(0xFFA9DDF3)
        IpMessageType.ERROR -> SakuraPink
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ElevatedBackground,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = message.title,
                color = accent,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = message.body,
                color = MainText,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun RecentIpAssetCard(
    asset: AssetReference,
    status: IpAssetStatus,
    lookupEnabled: Boolean,
    onLookup: () -> Unit,
) {
    val family = if (':' in asset.normalizedValue) "IPV6" else "IPV4"
    val statusLabel = when (status) {
        IpAssetStatus.LOCAL -> "SAVED LOCALLY"
        IpAssetStatus.LOOKUP_PENDING -> "LOOKUP IN PROGRESS"
        IpAssetStatus.LOOKUP_SUCCESS -> "ENRICHED VIA ipwho.is"
        IpAssetStatus.LOOKUP_FAILED -> "LOOKUP FAILED"
    }
    val badge = when (status) {
        IpAssetStatus.LOCAL -> "LOCAL"
        IpAssetStatus.LOOKUP_PENDING -> "PENDING"
        IpAssetStatus.LOOKUP_SUCCESS -> "ENRICHED"
        IpAssetStatus.LOOKUP_FAILED -> "FAILED"
    }
    val badgeColor = if (status == IpAssetStatus.LOOKUP_FAILED) SakuraPink else Violet
    val metadataLine = asset.ipGeolocation
        ?.let { listOfNotNull(it.isp, it.city, it.country, it.timezone) }
        ?.filter { it.isNotBlank() }
        ?.joinToString(" · ")
        ?.takeIf { it.isNotEmpty() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = CardBackground,
        border = BorderStroke(1.dp, SubtleBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(DeepPurple, Color(0xFF30314E)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "IP",
                        color = MainText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = asset.normalizedValue,
                        color = MainText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$family · $statusLabel",
                        color = MutedText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Text(
                    text = badge,
                    color = badgeColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (metadataLine != null) {
                Text(
                    text = metadataLine,
                    color = MutedText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            when (status) {
                IpAssetStatus.LOCAL, IpAssetStatus.LOOKUP_FAILED -> {
                    TextButton(
                        onClick = onLookup,
                        enabled = lookupEnabled,
                    ) {
                        Text(
                            text = if (status == IpAssetStatus.LOCAL) "LOOKUP VIA ipwho.is" else "RETRY LOOKUP",
                            color = if (lookupEnabled) SakuraPink else MutedText,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                IpAssetStatus.LOOKUP_PENDING -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = SakuraPink,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "Contacting ipwho.is…",
                            color = MutedText,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                IpAssetStatus.LOOKUP_SUCCESS -> Unit
            }
        }
    }
}

@Composable
private fun LookupConsentDialog(
    ipAddress: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardBackground,
        titleContentColor = MainText,
        textContentColor = MutedText,
        title = { Text("Send this IP to ipwho.is?") },
        text = {
            Text(
                "$ipAddress will be sent over HTTPS to ipwho.is, a third-party service that may log " +
                    "the request. Nothing is sent unless you confirm. You will not be asked again " +
                    "until you leave this screen.",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("SEND & LOOKUP", color = SakuraPink, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = MutedText)
            }
        },
    )
}

@Composable
private fun EmptyActivityCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = CardBackground,
        border = BorderStroke(1.dp, SubtleBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "NO LOCAL IP RECORDS",
                color = Violet,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Validated addresses will appear here after they are saved.",
                color = MutedText,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ModuleBadge(
    text: String,
    color: Color,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.38f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}
