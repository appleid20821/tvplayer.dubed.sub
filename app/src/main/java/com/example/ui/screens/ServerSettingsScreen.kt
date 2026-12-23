package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.DubLanguage
import com.example.data.model.ServerConnectionState
import com.example.ui.DubStreamUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.DubLanguageSelectorRow
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalGreen

@Composable
fun ServerSettingsScreen(
    uiState: DubStreamUiState,
    onSaveServer: (url: String, adminToken: String) -> Unit,
    onAdminLogin: (password: String) -> Unit,
    onSelectDefaultLanguage: (DubLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var serverUrlInput by remember(uiState.preferences.serverBaseUrl) {
        mutableStateOf(uiState.preferences.serverBaseUrl)
    }
    var adminPasswordInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "سرور پراکسی و دوبله لینوکس",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "اتصال به وب‌سایت و سرور پراکسی خودتان (بدون نیاز به GPU)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ConnectionStatusPill(connectionState = uiState.connectionState)
            }
        }

        // Server URL Configuration Card
        item(key = "server_url_card") {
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
                        Icon(Icons.Default.Dns, contentDescription = null, tint = SignalCyan)
                        Text(
                            text = "آدرس وب‌سایت / سرور پراکسی",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    OutlinedTextField(
                        value = serverUrlInput,
                        onValueChange = { serverUrlInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("server_url_input"),
                        singleLine = true,
                        label = { Text("آدرس سرور (Domain یا IP:Port)") },
                        placeholder = { Text("https://tv.yourdomain.com یا http://YOUR_IP:8080") },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SignalCyan,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    Button(
                        onClick = { onSaveServer(serverUrlInput, uiState.preferences.adminToken) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_server_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalCyan,
                            contentColor = ObsidianVoid
                        )
                    ) {
                        Text("ذخیره و تست اتصال به سرور", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Server Health Telemetry Card
        when (val conn = uiState.connectionState) {
            is ServerConnectionState.Connected -> {
                val h = conn.health
                item(key = "server_health_card") {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, SignalGreen.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SignalGreen)
                                Text(
                                    text = "وضعیت زنده سرور پراکسی (v${h.version})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SignalGreen
                                )
                            }

                            TelemetryRow("موتور FFmpeg (کپی بدون GPU)", if (h.ffmpegAvailable) "آماده و فعال" else "نصب نشده")
                            TelemetryRow("ظرفیت پهنای باند تنظیم‌شده", "${h.bandwidthCapMbps} مگابیت/ثانیه")
                            TelemetryRow("تعداد کانال‌های ثبت‌شده", "${h.totalChannels} کانال")
                            TelemetryRow("استریم‌های پراکسی فعال", "${h.activeProxyStreams} استریم")
                            TelemetryRow("دوبله‌های زنده فعال", "${h.activeDubSessions} کانال")
                            TelemetryRow("موتور تبدیل گفتار (STT)", h.sttProvider)
                            TelemetryRow("موتور تولید صدا (TTS)", h.ttsProvider)

                            if (h.apkAvailable && !h.apkDownloadUrl.isNullOrBlank()) {
                                val fullApkUrl = if (h.apkDownloadUrl.startsWith("http")) {
                                    h.apkDownloadUrl
                                } else {
                                    "${uiState.preferences.serverBaseUrl.trimEnd('/')}${h.apkDownloadUrl}"
                                }
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(fullApkUrl))
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("download_apk_from_server_btn")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("دانلود آخرین نسخه APK از سایت (${h.apkVersion ?: "جدید"})")
                                }
                            }
                        }
                    }
                }
            }

            is ServerConnectionState.Error -> {
                item(key = "server_error_card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LiveCrimson.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = LiveCrimson)
                            Text(
                                text = conn.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            else -> Unit
        }

        // Admin Authentication Card
        item(key = "admin_login_card") {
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
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = BroadcastAmber)
                        Text(
                            text = "ورود مدیریت (برای افزودن M3U از اپلیکیشن)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (uiState.preferences.adminToken.isNotBlank()) {
                        Text(
                            text = "توکن مدیریت فعال است. می‌توانید از تب «لیست‌ها» فایل M3U روی سرور اضافه کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SignalGreen
                        )
                    }

                    OutlinedTextField(
                        value = adminPasswordInput,
                        onValueChange = { adminPasswordInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_password_input"),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("رمز عبور مدیریت سایت") },
                        shape = RoundedCornerShape(14.dp)
                    )

                    OutlinedButton(
                        onClick = {
                            onAdminLogin(adminPasswordInput)
                            adminPasswordInput = ""
                        },
                        enabled = adminPasswordInput.isNotBlank() && !uiState.isLoggingInAdmin,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_login_btn")
                    ) {
                        if (uiState.isLoggingInAdmin) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("دریافت نشست مدیریت", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Default Dubbing Language Card
        item(key = "default_dub_lang_card") {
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
                        Icon(Icons.Default.Translate, contentDescription = null, tint = BroadcastAmber)
                        Text(
                            text = "زبان پیش‌فرض دوبله زنده",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    DubLanguageSelectorRow(
                        selectedLanguage = uiState.preferences.defaultDubLanguage,
                        onLanguageSelected = onSelectDefaultLanguage
                    )
                }
            }
        }

        // Deployment Quick Guide Card
        item(key = "deploy_guide_card") {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = SignalCyan)
                        Text(
                            text = "راهنمای راه‌اندازی سایت روی سرور لینوکس",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "پوشه linux-server همراه همین پروژه آماده نصب با Docker Compose یا اسکریپت install.sh روی Ubuntu/Debian است. پس از اجرا، سایت IPTV و صفحه دانلود همین اپلیکیشن روی سرور شما فعال می‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
