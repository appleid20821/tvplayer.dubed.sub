package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.ServerConnectionState
import com.example.ui.DubStreamUiState
import com.example.ui.components.ChannelCard
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalCyan

@Composable
fun PlaylistsScreen(
    uiState: DubStreamUiState,
    isAdmin: Boolean,
    onAddManualChannel: (name: String, streamUrl: String) -> Unit,
    onLoadDirectM3u: (url: String) -> Unit,
    onImportToServer: (name: String, url: String) -> Unit,
    onPlayManualChannel: (String) -> Unit,
    onFavoriteToggle: (String) -> Unit,
    onNavigateToServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualName by remember { mutableStateOf("") }
    var manualStreamUrl by remember { mutableStateOf("") }
    var directM3uInput by remember(uiState.preferences.directM3uUrl) {
        mutableStateOf(uiState.preferences.directM3uUrl)
    }
    var serverPlaylistName by remember { mutableStateOf("") }
    var serverM3uUrl by remember { mutableStateOf("") }

    val isServerConnected = uiState.connectionState is ServerConnectionState.Connected
    val manualChannels = uiState.manualChannels

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "افزودن دستی کانال IPTV",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SignalCyan.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ClosedCaption,
                                contentDescription = null,
                                tint = SignalCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "فقط زیرنویس زنده",
                                style = MaterialTheme.typography.labelMedium,
                                color = SignalCyan
                            )
                        }
                    }
                }
                Text(
                    text = "کانال‌هایی که دستی در این بخش اضافه می‌کنید فقط دارای زیرنویس زنده هستند (دوبله صوتی همزمان اختصاصی بخش «دوبله زنده» است).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Add Single Manual IPTV Channel (Subtitle-Only)
        item(key = "manual_single_channel_card") {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddCircleOutline,
                            contentDescription = null,
                            tint = SignalCyan
                        )
                        Text(
                            text = "افزودن تکی لینک استریم (فقط زیرنویس)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_channel_name_input"),
                        singleLine = true,
                        label = { Text("نام کانال دلخواه") },
                        placeholder = { Text("مثلاً BBC World News") },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SignalCyan,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    OutlinedTextField(
                        value = manualStreamUrl,
                        onValueChange = { manualStreamUrl = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_channel_url_input"),
                        singleLine = true,
                        label = { Text("لینک استریم (HLS / M3U8)") },
                        placeholder = { Text("https://.../stream.m3u8") },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SignalCyan,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    Button(
                        onClick = {
                            onAddManualChannel(manualName, manualStreamUrl)
                            manualName = ""
                            manualStreamUrl = ""
                        },
                        enabled = manualStreamUrl.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_manual_channel_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        Text("افزودن کانال دستی (با زیرنویس زنده)", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Direct M3U URL Loader (Subtitle-Only)
        item(key = "direct_m3u_card") {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = BroadcastAmber
                        )
                        Text(
                            text = "باز کردن لینک M3U دستی (فقط زیرنویس)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    OutlinedTextField(
                        value = directM3uInput,
                        onValueChange = { directM3uInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("direct_m3u_input"),
                        singleLine = true,
                        label = { Text("آدرس فایل M3U") },
                        placeholder = { Text("https://.../playlist.m3u8") },
                        shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedButton(
                        onClick = { onLoadDirectM3u(directM3uInput) },
                        enabled = directM3uInput.isNotBlank() && !uiState.isLoadingChannels,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("load_direct_m3u_btn")
                    ) {
                        Text("بارگذاری کانال‌های دستی (فقط زیرنویس)", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Manually added channels list
        if (manualChannels.isNotEmpty()) {
            item(key = "manual_channels_title") {
                Text(
                    text = "کانال‌های دستی شما (${manualChannels.size} — حالت فقط زیرنویس)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(manualChannels, key = { "manual_${it.id}" }) { ch ->
                ChannelCard(
                    channel = ch,
                    isFavorite = uiState.preferences.favoriteChannelIds.contains(ch.id),
                    onPlayClick = { onPlayManualChannel(ch.id) },
                    onFavoriteClick = { onFavoriteToggle(ch.id) }
                )
            }
        }

        // Admin-only Server M3U Import Card
        if (isAdmin) {
            item(key = "import_server_card") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudUpload,
                                contentDescription = null,
                                tint = BroadcastAmber
                            )
                            Text(
                                text = "افزودن لیست M3U به سرور اصلی (مخصوص مدیر)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!isServerConnected) {
                            Text(
                                text = "برای ثبت لیست روی سرور، ابتدا از تب «مدیریت» سرور لینوکس را نصب یا متصل کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = BroadcastAmber
                            )
                            OutlinedButton(
                                onClick = onNavigateToServer,
                                modifier = Modifier.testTag("playlists_go_server_btn")
                            ) {
                                Text("رفتن به منوی مدیریت")
                            }
                        } else {
                            OutlinedTextField(
                                value = serverPlaylistName,
                                onValueChange = { serverPlaylistName = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("server_playlist_name_input"),
                                singleLine = true,
                                label = { Text("نام لیست روی سرور") },
                                shape = RoundedCornerShape(14.dp)
                            )

                            OutlinedTextField(
                                value = serverM3uUrl,
                                onValueChange = { serverM3uUrl = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("server_m3u_url_input"),
                                singleLine = true,
                                label = { Text("لینک M3U برای سرور پراکسی") },
                                placeholder = { Text("https://example.com/playlist.m3u") },
                                shape = RoundedCornerShape(14.dp)
                            )

                            Button(
                                onClick = {
                                    onImportToServer(serverPlaylistName, serverM3uUrl)
                                    serverPlaylistName = ""
                                    serverM3uUrl = ""
                                },
                                enabled = serverM3uUrl.isNotBlank() && !uiState.isImportingM3u,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("import_to_server_btn"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BroadcastAmber,
                                    contentColor = ObsidianVoid
                                )
                            ) {
                                if (uiState.isImportingM3u) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = ObsidianVoid
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text("ثبت لیست در سرور پراکسی", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
