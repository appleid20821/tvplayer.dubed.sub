package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ChannelItem
import com.example.ui.DubStreamUiState
import com.example.ui.components.BroadcastHeroBanner
import com.example.ui.components.ChannelCard
import com.example.ui.components.ServerSetupEmptyState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.SignalCyan

@Composable
fun ChannelsScreen(
    uiState: DubStreamUiState,
    favoritesOnly: Boolean,
    onSearchChange: (String) -> Unit,
    onCategorySelected: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onFavoriteToggle: (String) -> Unit,
    onNavigateToServer: () -> Unit,
    onNavigateToPlaylists: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFavoritesFilter by remember { mutableStateOf(false) }
    val filterFavorites = favoritesOnly || showFavoritesFilter

    val displayedChannels = if (filterFavorites) {
        uiState.favoriteChannels.filter { ch ->
            val q = uiState.searchQuery.trim()
            q.isEmpty() || ch.name.contains(q, ignoreCase = true) || ch.category.contains(q, ignoreCase = true)
        }
    } else {
        uiState.filteredChannels
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!favoritesOnly) {
            item(key = "hero_banner") {
                BroadcastHeroBanner(
                    connectionState = uiState.connectionState,
                    channelCount = uiState.channels.size,
                    onConnectClick = onNavigateToServer,
                    onRefreshClick = onRefresh
                )
            }
        } else {
            item(key = "favorites_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "کانال‌های برگزیده شما",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${uiState.favoriteChannels.size} کانال برای دسترسی سریع ذخیره شده است",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!favoritesOnly && uiState.recentChannels.isNotEmpty()) {
            item(key = "recent_channels") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = BroadcastAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "اخیراً تماشا شده",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(uiState.recentChannels, key = { "recent_${it.id}" }) { ch ->
                            RecentChannelChip(
                                channel = ch,
                                onClick = { onChannelClick(ch.id) }
                            )
                        }
                    }
                }
            }
        }

        if (uiState.channels.isNotEmpty()) {
            item(key = "search_bar") {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_channels_input"),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = {
                        Text(
                            text = "جستجوی کانال یا دسته‌بندی…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "جستجو",
                            tint = SignalCyan
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "پاک کردن جستجو",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SignalCyan,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            }

            if (!favoritesOnly) {
                item(key = "category_chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "favorites_toggle_chip") {
                            FilterChip(
                                selected = showFavoritesFilter,
                                onClick = { showFavoritesFilter = !showFavoritesFilter },
                                modifier = Modifier.testTag("category_chip_favorites"),
                                label = {
                                    Text(
                                        text = "برگزیده‌ها (${uiState.favoriteChannels.size})",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BroadcastAmber.copy(alpha = 0.22f),
                                    selectedLabelColor = BroadcastAmber
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = showFavoritesFilter,
                                    selectedBorderColor = BroadcastAmber,
                                    borderColor = MaterialTheme.colorScheme.outline
                                )
                            )
                        }
                        items(uiState.categories, key = { it }) { category ->
                            val selected = !showFavoritesFilter && category == uiState.selectedCategory
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    showFavoritesFilter = false
                                    onCategorySelected(category)
                                },
                                modifier = Modifier.testTag("category_chip_$category"),
                                label = {
                                    Text(
                                        text = category,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SignalCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = SignalCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    selectedBorderColor = SignalCyan,
                                    borderColor = MaterialTheme.colorScheme.outline
                                )
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isLoadingChannels) {
            item(key = "loading_indicator") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = SignalCyan)
                        Text(
                            text = "در حال دریافت لیست کانال‌ها…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (displayedChannels.isEmpty()) {
            item(key = "empty_state") {
                if (favoritesOnly) {
                    ServerSetupEmptyState(
                        title = "لیست علاقه‌مندی‌ها خالی است",
                        description = "روی آیکون ستاره کنار هر کانال ضربه بزنید تا اینجا ذخیره شود و سریع‌تر به آن دسترسی داشته باشید.",
                        primaryLabel = "مشاهده همه کانال‌ها",
                        onPrimaryClick = onNavigateToPlaylists
                    )
                } else {
                    ServerSetupEmptyState(
                        title = "هنوز کانالی بارگذاری نشده است",
                        description = "آدرس سرور پراکسی لینوکسی خود را در تب «سرور» وارد کنید تا کانال‌ها و دوبله زنده فعال شوند، یا در تب «لیست‌ها» یک لینک M3U مستقیم باز کنید.",
                        primaryLabel = "تنظیم سرور لینوکس",
                        onPrimaryClick = onNavigateToServer,
                        secondaryLabel = "افزودن لینک M3U",
                        onSecondaryClick = onNavigateToPlaylists
                    )
                }
            }
        } else {
            items(displayedChannels, key = { it.id }) { channel ->
                ChannelCard(
                    channel = channel,
                    isFavorite = uiState.preferences.favoriteChannelIds.contains(channel.id),
                    onPlayClick = { onChannelClick(channel.id) },
                    onFavoriteClick = { onFavoriteToggle(channel.id) }
                )
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun RecentChannelChip(
    channel: ChannelItem,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .testTag("recent_chip_${channel.id}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayCircleFilled,
                contentDescription = null,
                tint = SignalCyan,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = channel.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(124.dp)
            )
        }
    }
}
