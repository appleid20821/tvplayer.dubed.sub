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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.LocalVoiceOption
import com.example.ui.DubStreamUiState
import com.example.ui.components.ChannelCard
import com.example.ui.components.LivePulseBadge
import com.example.ui.components.ServerSetupEmptyState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.SignalCyan

@Composable
fun DubChannelsScreen(
    uiState: DubStreamUiState,
    isAdmin: Boolean,
    onSelectLocalVoice: (String) -> Unit,
    onPlayWithDub: (String) -> Unit,
    onFavoriteToggle: (String) -> Unit,
    onOpenAdmin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dubChannels = uiState.dubbingChannels
    val activeVoiceId = uiState.playback.voiceId

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "dub_header_card") {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = BroadcastAmber
                            )
                            Text(
                                text = "کانال‌های دارای دوبله همزمان",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LivePulseBadge(
                            text = "${dubChannels.size} DUB",
                            color = BroadcastAmber
                        )
                    }

                    Text(
                        text = "پخش مستقیم با موتور ۱۰۰٪ لوکال روی سرور (Faster-Whisper + ترجمه آفلاین + صداهای Piper بدون نیاز به کلید API). این لیست توسط مدیر در پنل سایت یا منوی مدیریت کنترل می‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RecordVoiceOver,
                            contentDescription = null,
                            tint = SignalCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "انتخاب صدای لوکال پیش‌فرض:",
                            style = MaterialTheme.typography.labelLarge,
                            color = SignalCyan
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LocalVoiceOption.entries, key = { it.id }) { voice ->
                            val selected = activeVoiceId == voice.id
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectLocalVoice(voice.id) },
                                modifier = Modifier.testTag("dub_voice_chip_${voice.id}"),
                                label = { Text(voice.labelFa, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BroadcastAmber.copy(alpha = 0.22f),
                                    selectedLabelColor = BroadcastAmber
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    selectedBorderColor = BroadcastAmber,
                                    borderColor = MaterialTheme.colorScheme.outline
                                )
                            )
                        }
                    }
                }
            }
        }

        if (dubChannels.isEmpty()) {
            item(key = "dub_empty") {
                ServerSetupEmptyState(
                    title = "هنوز کانالی برای دوبله همزمان انتخاب نشده است",
                    description = if (isAdmin) {
                        "در پنل مدیریت وب‌سایت (بخش ۵) یا در تب «مدیریت ← کانال‌های دوبله» همین اپلیکیشن، هر کانالی را که می‌خواهید برای دوبله همزمان فعال کنید تا اینجا نمایش داده شود."
                    } else {
                        "مدیر سایت هنوز کانالی را در بخش دوبله همزمان فعال نکرده است. کانال‌های عادی را می‌توانید از تب «کانال‌ها» تماشا کنید."
                    },
                    primaryLabel = if (isAdmin) "مدیریت کانال‌های دوبله" else "بازگشت به کانال‌ها",
                    onPrimaryClick = onOpenAdmin
                )
            }
        } else {
            items(dubChannels, key = { "dub_${it.id}" }) { channel ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChannelCard(
                        channel = channel,
                        isFavorite = uiState.preferences.favoriteChannelIds.contains(channel.id),
                        onPlayClick = { onPlayWithDub(channel.id) },
                        onFavoriteClick = { onFavoriteToggle(channel.id) }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
