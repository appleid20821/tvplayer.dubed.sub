package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.local.AuthStore
import com.example.data.model.DubLanguage
import com.example.data.model.SshDeployRequest
import com.example.ui.DubStreamUiState
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SpaceGroteskFamily

@Composable
fun AdminScreen(
    uiState: DubStreamUiState,
    onFullInstall: (SshDeployRequest) -> Unit,
    onQuickUpdate: (SshDeployRequest) -> Unit,
    onCheckSsh: (SshDeployRequest) -> Unit,
    onClearLogs: () -> Unit,
    onResetSshFingerprint: () -> Unit,
    onSaveServer: (url: String, adminToken: String) -> Unit,
    onAdminLogin: (password: String) -> Unit,
    onSelectDefaultLanguage: (DubLanguage) -> Unit,
    onToggleChannelDubbing: (channelId: String, enabled: Boolean) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Auto SSH Deploy, 1 = Dubbing Channels, 2 = Server Settings

    Column(modifier = modifier.fillMaxSize()) {
        // Admin Header + Account Sign Out
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BroadcastAmber.copy(alpha = 0.18f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = BroadcastAmber
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "پنل مدیریت DubStream",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = uiState.currentUser?.email ?: AuthStore.OWNER_ADMIN_EMAIL,
                                style = MaterialTheme.typography.bodySmall,
                                color = SignalCyan
                            )
                        }
                    }

                    IconButton(
                        onClick = onLogout,
                        modifier = Modifier.testTag("admin_logout_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "خروج از حساب",
                            tint = LiveCrimson
                        )
                    }
                }

                // Section Switcher inside Admin Menu
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AdminSectionTab(
                            label = "نصب/آپدیت",
                            icon = Icons.Default.RocketLaunch,
                            selected = selectedSection == 0,
                            onClick = { selectedSection = 0 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_tab_deploy")
                        )
                        AdminSectionTab(
                            label = "کانال‌های دوبله",
                            icon = Icons.Default.GraphicEq,
                            selected = selectedSection == 1,
                            onClick = { selectedSection = 1 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_tab_dub_channels")
                        )
                        AdminSectionTab(
                            label = "تنظیمات سرور",
                            icon = Icons.Default.Dns,
                            selected = selectedSection == 2,
                            onClick = { selectedSection = 2 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_tab_settings")
                        )
                    }
                }
            }
        }

        when (selectedSection) {
            0 -> AutoDeployTab(
                uiState = uiState,
                onFullInstall = onFullInstall,
                onQuickUpdate = onQuickUpdate,
                onCheckSsh = onCheckSsh,
                onClearLogs = onClearLogs,
                onResetSshFingerprint = onResetSshFingerprint
            )
            1 -> AdminDubbingChannelsTab(
                uiState = uiState,
                onToggleChannelDubbing = onToggleChannelDubbing
            )
            else -> ServerSettingsScreen(
                uiState = uiState,
                onSaveServer = onSaveServer,
                onAdminLogin = onAdminLogin,
                onSelectDefaultLanguage = onSelectDefaultLanguage
            )
        }
    }
}

@Composable
private fun AdminDubbingChannelsTab(
    uiState: DubStreamUiState,
    onToggleChannelDubbing: (channelId: String, enabled: Boolean) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var onlyEnabled by remember { mutableStateOf(false) }

    val serverChannels = remember(uiState.channels, search, onlyEnabled) {
        val q = search.trim()
        uiState.channels
            .filter { !it.isManualSubtitleOnly }
            .filter { !onlyEnabled || it.dubbingEnabled }
            .filter {
                q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
            }
    }
    val totalEnabled = uiState.dubbingChannels.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "dub_mgr_intro") {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "مدیریت دستی کانال‌های دوبله همزمان ($totalEnabled فعال)",
                        style = MaterialTheme.typography.titleMedium,
                        color = BroadcastAmber
                    )
                    Text(
                        text = "هر کانالی را که اینجا (یا در بخش ۵ پنل وب‌سایت) فعال کنید در تب «دوبله زنده» اپلیکیشن نمایش داده می‌شود. غیرفعال کردن هر کانال آن را از لیست دوبله زنده حذف می‌کند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_dub_search_input"),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SignalCyan) },
                        placeholder = { Text("جستجوی کانال سرور…") },
                        shape = RoundedCornerShape(14.dp)
                    )
                    FilterChip(
                        selected = onlyEnabled,
                        onClick = { onlyEnabled = !onlyEnabled },
                        modifier = Modifier.testTag("admin_dub_filter_active"),
                        label = { Text("فقط کانال‌های فعال در دوبله زنده ($totalEnabled)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BroadcastAmber.copy(alpha = 0.22f),
                            selectedLabelColor = BroadcastAmber
                        )
                    )
                }
            }
        }

        if (serverChannels.isEmpty()) {
            item(key = "dub_mgr_empty") {
                Text(
                    text = "کانالی از سرور برای نمایش وجود ندارد. ابتدا سرور را متصل کنید و لیست M3U وارد نمایید.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            items(serverChannels, key = { "admin_dub_${it.id}" }) { ch ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (ch.dubbingEnabled) BroadcastAmber.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${ch.category} • ${if (ch.dubbingEnabled) "فعال در دوبله همزمان" else "فقط صدای اصلی / زیرنویس"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ch.dubbingEnabled) BroadcastAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = ch.dubbingEnabled,
                            onCheckedChange = { enabled -> onToggleChannelDubbing(ch.id, enabled) },
                            modifier = Modifier.testTag("admin_dub_switch_${ch.id}"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = BroadcastAmber
                            )
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun AutoDeployTab(
    uiState: DubStreamUiState,
    onFullInstall: (SshDeployRequest) -> Unit,
    onQuickUpdate: (SshDeployRequest) -> Unit,
    onCheckSsh: (SshDeployRequest) -> Unit,
    onClearLogs: () -> Unit,
    onResetSshFingerprint: () -> Unit
) {
    val saved = uiState.savedSshProfile
    val deploy = uiState.sshDeploy

    var host by remember(saved.host) { mutableStateOf(saved.host) }
    var portText by remember(saved.port) { mutableStateOf(saved.port.toString()) }
    var username by remember(saved.username) { mutableStateOf(saved.username.ifBlank { "root" }) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var domain by remember(saved.domain) { mutableStateOf(saved.domain) }
    var installPath by remember(saved.installPath) { mutableStateOf(saved.installPath.ifBlank { "/opt/dubstream" }) }
    var sttProvider by remember { mutableStateOf("local") }
    var localWhisperModel by remember { mutableStateOf("tiny") }
    var geminiKey by remember { mutableStateOf("") }
    var openaiKey by remember { mutableStateOf("") }

    fun buildRequest(): SshDeployRequest = SshDeployRequest(
        host = host.trim(),
        port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
        username = username.trim().ifBlank { "root" },
        password = password,
        domain = domain.trim(),
        installPath = installPath.trim().ifBlank { "/opt/dubstream" },
        sttProvider = sttProvider,
        ttsProvider = "piper",
        localWhisperModel = localWhisperModel,
        geminiApiKey = geminiKey.trim(),
        openaiApiKey = openaiKey.trim(),
        bandwidthCapMbps = 300,
        ownerAdminEmail = uiState.currentUser?.email ?: AuthStore.OWNER_ADMIN_EMAIL
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "intro") {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, tint = SignalCyan)
                        Text(
                            text = "نصب و آپدیت یک‌کلیکی سرور لینوکس (SSH/SFTP)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "با وارد کردن IP، نام کاربری root، رمز SSH و دامنه، اپلیکیشن تمام فایل‌های وب‌سایت، FFmpeg، Python، سرویس systemd و گواهی SSL Nginx را خودکار نصب می‌کند. پس از هر تغییر جدید در پروژه، با «آپدیت سریع سرور» بدون پاک شدن دیتابیس سرور را به‌روزرسانی کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "ssh_form") {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "مشخصات سرور لینوکس (Ubuntu / Debian)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            modifier = Modifier
                                .weight(2f)
                                .testTag("ssh_host_input"),
                            singleLine = true,
                            label = { Text("آدرس IP سرور") },
                            placeholder = { Text("185.x.x.x") },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalCyan)
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter(Char::isDigit) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ssh_port_input"),
                            singleLine = true,
                            label = { Text("پورت SSH") },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SignalCyan)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ssh_user_input"),
                            singleLine = true,
                            label = { Text("نام کاربری (root)") },
                            shape = RoundedCornerShape(14.dp)
                        )
                        OutlinedTextField(
                            value = installPath,
                            onValueChange = { installPath = it },
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("ssh_path_input"),
                            singleLine = true,
                            label = { Text("مسیر نصب") },
                            shape = RoundedCornerShape(14.dp)
                        )
                    }

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ssh_password_input"),
                        singleLine = true,
                        label = { Text("رمز عبور SSH / Root (فقط در حافظه موقت)") },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "نمایش رمز SSH",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp)
                    )

                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ssh_domain_input"),
                        singleLine = true,
                        label = { Text("دامنه سایت (اختیاری برای Nginx + SSL خودکار)") },
                        placeholder = { Text("tv.yourdomain.com") },
                        shape = RoundedCornerShape(14.dp)
                    )

                    // Local 100% Zero-API-Key Engine (Default) or Optional Cloud Engine
                    Text(
                        text = "موتور ترجمه و دوبله روی سرور لینوکس (پیش‌فرض: ۱۰۰٪ لوکال و بدون کلید API)",
                        style = MaterialTheme.typography.labelLarge,
                        color = BroadcastAmber
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "local" to "لوکال (بدون API)",
                            "gemini" to "Gemini",
                            "openai" to "OpenAI"
                        ).forEach { (id, title) ->
                            val selected = sttProvider == id
                            FilterChip(
                                selected = selected,
                                onClick = { sttProvider = id },
                                modifier = Modifier.testTag("ssh_engine_$id"),
                                label = { Text(title, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BroadcastAmber.copy(alpha = 0.2f),
                                    selectedLabelColor = BroadcastAmber
                                )
                            )
                        }
                    }

                    when (sttProvider) {
                        "local" -> {
                            Text(
                                text = "Faster-Whisper (int8 CPU) + Argos Translate + صداهای آفلاین Piper روی سرور نصب می‌شود؛ نیازی به هیچ کلید API نیست.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SignalGreen
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "tiny" to "Whisper Tiny (39M — سریع‌تر)",
                                    "base" to "Whisper Base (74M — دقیق‌تر)"
                                ).forEach { (model, label) ->
                                    val selected = localWhisperModel == model
                                    FilterChip(
                                        selected = selected,
                                        onClick = { localWhisperModel = model },
                                        modifier = Modifier.testTag("ssh_whisper_$model"),
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SignalCyan.copy(alpha = 0.2f),
                                            selectedLabelColor = SignalCyan
                                        )
                                    )
                                }
                            }
                        }
                        "gemini" -> {
                            OutlinedTextField(
                                value = geminiKey,
                                onValueChange = { geminiKey = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ssh_gemini_key_input"),
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                label = { Text("GEMINI_API_KEY (اختیاری)") },
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                        else -> {
                            OutlinedTextField(
                                value = openaiKey,
                                onValueChange = { openaiKey = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ssh_openai_key_input"),
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                label = { Text("OPENAI_API_KEY (اختیاری)") },
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }

                    // Action Buttons
                    val canRun = !deploy.isRunning && host.isNotBlank() && password.isNotBlank()

                    Button(
                        onClick = { onFullInstall(buildRequest()) },
                        enabled = canRun,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("ssh_full_install_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        if (deploy.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ObsidianVoid
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("نصب کامل و خودکار سرور + Nginx + SSL", style = MaterialTheme.typography.labelLarge)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onQuickUpdate(buildRequest()) },
                            enabled = canRun,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("ssh_quick_update_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BroadcastAmber,
                                contentColor = ObsidianVoid
                            )
                        ) {
                            Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("آپدیت سریع سرور", style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = { onCheckSsh(buildRequest()) },
                            enabled = canRun,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ssh_test_btn")
                        ) {
                            Text("تست SSH", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    if (saved.trustedFingerprint.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "اثر انگشت معتبر SSH ذخیره‌شده: ${saved.trustedFingerprint}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalGreen
                            )
                            OutlinedButton(
                                onClick = onResetSshFingerprint,
                                enabled = !deploy.isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ssh_reset_fingerprint_btn"),
                                border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = "پاک کردن اثر انگشت SSH (پس از ریست یا نصب مجدد سرور)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BroadcastAmber
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live SSH Console Terminal Card
        if (deploy.logs.isNotEmpty() || !deploy.lastSummary.isNullOrBlank()) {
            item(key = "ssh_terminal") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF070A10)),
                    border = BorderStroke(
                        1.dp,
                        when (deploy.lastSuccess) {
                            true -> SignalGreen.copy(alpha = 0.55f)
                            false -> LiveCrimson.copy(alpha = 0.55f)
                            null -> SignalCyan.copy(alpha = 0.45f)
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Terminal, contentDescription = null, tint = SignalCyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (deploy.isRunning) "در حال اجرای دستورات روی سرور…" else "گزارش زنده SSH / SFTP",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = SignalCyan
                                )
                            }
                            if (!deploy.isRunning) {
                                OutlinedButton(
                                    onClick = onClearLogs,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("پاک کردن", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        if (!deploy.lastSummary.isNullOrBlank()) {
                            Text(
                                text = deploy.lastSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (deploy.lastSuccess == true) SignalGreen else LiveCrimson
                            )
                        }

                        val logScrollState = rememberScrollState()
                        LaunchedEffect(deploy.logs.size) {
                            logScrollState.animateScrollTo(logScrollState.maxValue)
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 100.dp, max = 340.dp)
                                    .background(ObsidianVoid, RoundedCornerShape(10.dp))
                                    .verticalScroll(logScrollState)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                deploy.logs.takeLast(120).forEach { line ->
                                    Text(
                                        text = line,
                                        fontFamily = SpaceGroteskFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when {
                                            line.startsWith("✓") -> SignalGreen
                                            line.startsWith("✗") || line.contains("[stderr]") -> LiveCrimson
                                            line.startsWith("==>") -> BroadcastAmber
                                            else -> Color(0xFFD2DCEB)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun AdminSectionTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) SignalCyan.copy(alpha = 0.18f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, SignalCyan) else null
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) SignalCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) SignalCyan else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
