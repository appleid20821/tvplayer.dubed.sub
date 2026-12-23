package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.model.DubLanguage
import com.example.data.model.UserAccount
import com.example.ui.DubStreamViewModel
import com.example.ui.components.DubLanguageSelectorRow
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.DubChannelsScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.DubStreamTheme
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SignalCyan
import kotlinx.serialization.Serializable

@Serializable
object ChannelsRoute

@Serializable
object DubChannelsRoute

@Serializable
object PlaylistsRoute

@Serializable
object AdminRoute

@Serializable
object ProfileRoute

@Serializable
data class PlayerRoute(val channelId: String, val startInDub: Boolean = false)

private data class TopNavItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DubStreamTheme(darkTheme = true) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    DubStreamApp()
                }
            }
        }
    }
}

@Composable
fun DubStreamApp(
    viewModel: DubStreamViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.actionMessage) {
        val msg = uiState.actionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val currentUser = uiState.currentUser
    if (currentUser == null) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { _ ->
            AuthScreen(
                isOwnerClaimed = uiState.isOwnerClaimed,
                isAuthenticating = uiState.isAuthenticating,
                authError = uiState.authError,
                onLogin = viewModel::loginAccount,
                onRegister = viewModel::registerAccount,
                onClearError = viewModel::clearAuthError
            )
        }
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isPlayerScreen = currentDestination?.hasRoute<PlayerRoute>() == true
    val isAdmin = currentUser.isAdmin

    val navItems = remember(isAdmin) {
        buildList {
            add(TopNavItem(ChannelsRoute, "کانال‌ها", Icons.Filled.LiveTv, Icons.Outlined.LiveTv, "nav_channels"))
            add(TopNavItem(DubChannelsRoute, "دوبله زنده", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "nav_dub_channels"))
            add(TopNavItem(PlaylistsRoute, "کانال دستی", Icons.Filled.ClosedCaption, Icons.Outlined.ClosedCaption, "nav_playlists"))
            if (isAdmin) {
                add(
                    TopNavItem(
                        AdminRoute,
                        "مدیریت",
                        Icons.Filled.AdminPanelSettings,
                        Icons.Outlined.AdminPanelSettings,
                        "nav_admin"
                    )
                )
            } else {
                add(TopNavItem(ProfileRoute, "حساب", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile"))
            }
        }
    }

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp && !isPlayerScreen

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = if (isPlayerScreen) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isPlayerScreen && !useNavRail) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        tonalElevation = 0.dp
                    ) {
                        navItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            val activeColor = if (item.route == AdminRoute || item.route == DubChannelsRoute) BroadcastAmber else SignalCyan
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = activeColor,
                                    selectedTextColor = activeColor,
                                    indicatorColor = activeColor.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = ObsidianSurface) {
                        navItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            val activeColor = if (item.route == AdminRoute || item.route == DubChannelsRoute) BroadcastAmber else SignalCyan
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = activeColor,
                                    selectedTextColor = activeColor,
                                    indicatorColor = activeColor.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ChannelsRoute
                    ) {
                        composable<ChannelsRoute> {
                            ChannelsScreen(
                                uiState = uiState,
                                favoritesOnly = false,
                                onSearchChange = viewModel::updateSearchQuery,
                                onCategorySelected = viewModel::selectCategory,
                                onChannelClick = { id ->
                                    viewModel.openChannel(id)
                                    navController.navigate(PlayerRoute(id))
                                },
                                onFavoriteToggle = viewModel::toggleFavorite,
                                onNavigateToServer = {
                                    if (isAdmin) navigateTopLevel(AdminRoute) else navigateTopLevel(ProfileRoute)
                                },
                                onNavigateToPlaylists = { navigateTopLevel(PlaylistsRoute) },
                                onRefresh = viewModel::refreshAll
                            )
                        }

                        composable<DubChannelsRoute> {
                            DubChannelsScreen(
                                uiState = uiState,
                                isAdmin = isAdmin,
                                onSelectLocalVoice = viewModel::selectLocalVoice,
                                onPlayWithDub = { id ->
                                    viewModel.openChannel(id, startInDubMode = true)
                                    navController.navigate(PlayerRoute(id, startInDub = true))
                                },
                                onFavoriteToggle = viewModel::toggleFavorite,
                                onOpenAdmin = {
                                    if (isAdmin) navigateTopLevel(AdminRoute) else navigateTopLevel(ChannelsRoute)
                                }
                            )
                        }

                        composable<PlaylistsRoute> {
                            PlaylistsScreen(
                                uiState = uiState,
                                isAdmin = isAdmin,
                                onAddManualChannel = viewModel::addManualSubtitleChannel,
                                onLoadDirectM3u = { url -> viewModel.loadDirectM3u(url) },
                                onImportToServer = viewModel::importM3uToServer,
                                onPlayManualChannel = { id ->
                                    viewModel.openChannel(id, startInDubMode = false)
                                    navController.navigate(PlayerRoute(id, startInDub = false))
                                },
                                onFavoriteToggle = viewModel::toggleFavorite,
                                onNavigateToServer = {
                                    if (isAdmin) navigateTopLevel(AdminRoute) else navigateTopLevel(ProfileRoute)
                                }
                            )
                        }

                        composable<AdminRoute> {
                            AdminScreen(
                                uiState = uiState,
                                onFullInstall = viewModel::runFullServerInstall,
                                onQuickUpdate = viewModel::runQuickServerUpdate,
                                onCheckSsh = viewModel::runSshDiagnostic,
                                onClearLogs = viewModel::clearDeployLogs,
                                onResetSshFingerprint = viewModel::resetSshTrustedFingerprint,
                                onSaveServer = viewModel::saveAndTestServer,
                                onAdminLogin = viewModel::loginAdmin,
                                onSelectDefaultLanguage = viewModel::selectDubLanguage,
                                onToggleChannelDubbing = { id, enabled ->
                                    viewModel.toggleServerChannelDubbing(id, enabled)
                                },
                                onLogout = viewModel::logoutAccount
                            )
                        }

                        composable<ProfileRoute> {
                            UserProfileScreen(
                                user = currentUser,
                                defaultDubLanguage = uiState.preferences.defaultDubLanguage,
                                onSelectDefaultLanguage = viewModel::selectDubLanguage,
                                onLogout = viewModel::logoutAccount
                            )
                        }

                        composable<PlayerRoute> { entry ->
                            val route = entry.toRoute<PlayerRoute>()
                            LaunchedEffect(route.channelId, route.startInDub) {
                                if (uiState.playback.channel?.id != route.channelId) {
                                    viewModel.openChannel(route.channelId, startInDubMode = route.startInDub)
                                }
                            }
                            PlayerScreen(
                                playback = uiState.playback,
                                isFavorite = uiState.preferences.favoriteChannelIds.contains(route.channelId),
                                okHttpClient = viewModel.client.okHttpClient,
                                onBack = {
                                    viewModel.stopPlaybackSession()
                                    navController.popBackStack()
                                },
                                onToggleFavorite = { viewModel.toggleFavorite(route.channelId) },
                                onSelectAudioMode = viewModel::setAudioMode,
                                onSelectDubLanguage = viewModel::selectDubLanguage,
                                onToggleSubtitles = viewModel::updateSubtitlesEnabled,
                                onDuckingChange = viewModel::updateOriginalDucking,
                                onApplyMix = viewModel::applyDubbingMixChanges,
                                onVoiceGenderChange = viewModel::updateVoiceGender,
                                onSelectLocalVoice = viewModel::selectLocalVoice
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserProfileScreen(
    user: UserAccount,
    defaultDubLanguage: DubLanguage,
    onSelectDefaultLanguage: (DubLanguage) -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "حساب کاربری",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = user.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = user.email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SignalCyan
                )
                Text(
                    text = "نقش: کاربر عادی",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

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
                Text(
                    text = "زبان پیش‌فرض دوبله زنده",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                DubLanguageSelectorRow(
                    selectedLanguage = defaultDubLanguage,
                    onLanguageSelected = onSelectDefaultLanguage
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = onLogout,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("user_logout_btn"),
            colors = ButtonDefaults.buttonColors(
                containerColor = LiveCrimson.copy(alpha = 0.2f),
                contentColor = LiveCrimson
            )
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("خروج از حساب کاربری", style = MaterialTheme.typography.labelLarge)
        }
    }
}
