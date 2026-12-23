package com.example.data.ssh

import android.content.Context
import com.example.data.model.SshDeployRequest
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Properties

data class SshDeployResult(
    val success: Boolean,
    val publicServerUrl: String,
    val hostFingerprint: String,
    val summary: String
)

class LinuxServerDeployer(private val context: Context) {

    companion object {
        private const val ASSET_BUNDLE_ROOT = "server_bundle"
        private val SAFE_HOST_REGEX = Regex("""^[a-zA-Z0-9._:-]{1,120}$""")
        private val SAFE_USER_REGEX = Regex("""^[a-zA-Z0-9_.-]{1,32}$""")
        private val SAFE_PATH_REGEX = Regex("""^/[a-zA-Z0-9_/-]{2,64}$""")
        private val SAFE_DOMAIN_REGEX = Regex("""^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)+$""")
    }

    suspend fun deployFullInstall(
        request: SshDeployRequest,
        trustedFingerprint: String,
        onLog: (String) -> Unit
    ): SshDeployResult = withContext(Dispatchers.IO) {
        validateRequest(request)
        var session: Session? = null
        try {
            onLog("==> برقراری اتصال SSH به ${request.username}@${request.host}:${request.port} ...")
            val (openedSession, fp) = openVerifiedSession(request, trustedFingerprint, onLog)
            session = openedSession

            val installPath = request.installPath.trimEnd('/')
            val sudoPrefix = if (request.username == "root") "" else "sudo -n "

            onLog("==> آماده‌سازی پوشه نصب و مدل‌های لوکال در $installPath ...")
            runExecChecked(
                session,
                "${sudoPrefix}mkdir -p '$installPath/data/hls' '$installPath/data/apk' '$installPath/data/models/voices' '$installPath/public' && ${sudoPrefix}chown -R '${request.username}' '$installPath'",
                onLog
            )

            onLog("==> آپلود خودکار فایل‌های سایت و سرور پراکسی (SFTP)...")
            uploadServerBundle(session, installPath, onLog)

            onLog("==> پیکربندی ایمن فایل .env (مجوز 600)...")
            mergeAndUploadEnvFile(session, installPath, request, onLog)

            onLog("==> نصب FFmpeg، Python 3، Nginx و Certbot روی سرور لینوکس (بدون نیاز به GPU)...")
            runExecChecked(
                session,
                "export DEBIAN_FRONTEND=noninteractive && ${sudoPrefix}apt-get update -y && " +
                    "${sudoPrefix}apt-get install -y ffmpeg python3 python3-venv python3-pip nginx certbot python3-certbot-nginx curl",
                onLog
            )

            onLog("==> ساخت محیط مجازی Python و نصب کتابخانه‌های اصلی و موتور Faster-Whisper...")
            runExecChecked(
                session,
                "python3 -m venv '$installPath/.venv' && " +
                    "'$installPath/.venv/bin/pip' install --no-cache-dir --upgrade pip && " +
                    "'$installPath/.venv/bin/pip' install --no-cache-dir -r '$installPath/requirements.txt'",
                onLog
            )

            onLog("==> نصب موتور صداهای آفلاین Piper (اختیاری؛ در صورت عدم دسترسی از edge-tts استفاده می‌شود)...")
            runExecStreaming(
                session,
                "mkdir -p '$installPath/bin' && ARCH=\$(uname -m) && " +
                    "if [ ! -x '$installPath/bin/piper/piper' ]; then " +
                    "if [ \"\$ARCH\" = \"x86_64\" ]; then " +
                    "curl -fsSL https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz | tar -xz -C '$installPath/bin' && echo 'Piper x86_64 ready'; " +
                    "elif [ \"\$ARCH\" = \"aarch64\" ]; then " +
                    "curl -fsSL https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_aarch64.tar.gz | tar -xz -C '$installPath/bin' && echo 'Piper arm64 ready'; " +
                    "fi; else echo 'Piper already installed'; fi || echo 'Piper skipped, edge-tts fallback active'",
                onLog
            )

            onLog("==> ثبت و اجرای سرویس systemd (dubstream.service)...")
            val systemdUnit = buildSystemdUnit(installPath)
            uploadTextFileViaSftp(session, "$installPath/dubstream.service", systemdUnit)
            runExecChecked(
                session,
                "${sudoPrefix}mv '$installPath/dubstream.service' /etc/systemd/system/dubstream.service && " +
                    "${sudoPrefix}systemctl daemon-reload && " +
                    "${sudoPrefix}systemctl enable dubstream.service && " +
                    "${sudoPrefix}systemctl restart dubstream.service",
                onLog
            )

            val cleanDomain = request.domain.trim().lowercase()
            val publicUrl = if (cleanDomain.isNotEmpty()) {
                onLog("==> تنظیم Nginx Reverse Proxy برای دامنه $cleanDomain ...")
                val nginxConf = buildNginxConfig(cleanDomain)
                uploadTextFileViaSftp(session, "$installPath/dubstream.nginx.conf", nginxConf)
                runExecChecked(
                    session,
                    "${sudoPrefix}mv '$installPath/dubstream.nginx.conf' /etc/nginx/sites-available/dubstream && " +
                        "${sudoPrefix}ln -sf /etc/nginx/sites-available/dubstream /etc/nginx/sites-enabled/dubstream && " +
                        "${sudoPrefix}rm -f /etc/nginx/sites-enabled/default && " +
                        "${sudoPrefix}nginx -t && ${sudoPrefix}systemctl reload nginx",
                    onLog
                )
                onLog("==> دریافت گواهی SSL رایگان Let's Encrypt برای $cleanDomain ...")
                val sslCode = runExecStreaming(
                    session,
                    "${sudoPrefix}certbot --nginx --non-interactive --agree-tos --redirect -m '${request.ownerAdminEmail}' -d '$cleanDomain'",
                    onLog
                )
                if (sslCode == 0) {
                    onLog("✓ گواهی HTTPS با موفقیت فعال شد!")
                    "https://$cleanDomain"
                } else {
                    onLog("! صدور خودکار SSL فعلاً انجام نشد (ممکن است DNS دامنه هنوز ست نشده باشد). اتصال از HTTP ادامه می‌یابد.")
                    "http://$cleanDomain"
                }
            } else {
                "http://${request.host}:8080"
            }

            onLog("==> بررسی سلامت نهایی سرور پراکسی...")
            runExecChecked(session, "sleep 2 && curl -fsS http://127.0.0.1:8080/api/health", onLog)

            onLog("✓ نصب کامل سرور و وب‌سایت با موفقیت انجام شد!")
            SshDeployResult(
                success = true,
                publicServerUrl = publicUrl,
                hostFingerprint = fp,
                summary = "سرور و سایت IPTV با موفقیت نصب و راه‌اندازی شد ($publicUrl)"
            )
        } catch (e: Exception) {
            onLog("✗ خطا: ${e.message ?: "خطای ناشناخته SSH"}")
            SshDeployResult(
                success = false,
                publicServerUrl = "",
                hostFingerprint = trustedFingerprint,
                summary = e.message ?: "نصب خودکار سرور ناموفق بود"
            )
        } finally {
            session?.disconnect()
        }
    }

    suspend fun updateExistingServer(
        request: SshDeployRequest,
        trustedFingerprint: String,
        onLog: (String) -> Unit
    ): SshDeployResult = withContext(Dispatchers.IO) {
        validateRequest(request)
        var session: Session? = null
        try {
            onLog("==> اتصال SSH برای آپدیت سریع سرور ${request.host} ...")
            val (openedSession, fp) = openVerifiedSession(request, trustedFingerprint, onLog)
            session = openedSession

            val installPath = request.installPath.trimEnd('/')
            val sudoPrefix = if (request.username == "root") "" else "sudo -n "

            onLog("==> همگام‌سازی جدیدترین فایل‌های سایت و بک‌اند (دیتابیس و .env حفظ می‌شوند)...")
            uploadServerBundle(session, installPath, onLog)

            if (request.geminiApiKey.isNotBlank() || request.openaiApiKey.isNotBlank()) {
                onLog("==> به‌روزرسانی کلیدهای API در .env ...")
                mergeAndUploadEnvFile(session, installPath, request, onLog)
            }

            onLog("==> بررسی موتور صداهای آفلاین Piper و وابستگی‌ها و ری‌استارت سرویس dubstream...")
            runExecStreaming(
                session,
                "mkdir -p '$installPath/bin' && ARCH=\$(uname -m) && " +
                    "if [ ! -x '$installPath/bin/piper/piper' ]; then " +
                    "if [ \"\$ARCH\" = \"x86_64\" ]; then " +
                    "curl -fsSL https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz | tar -xz -C '$installPath/bin' && echo 'Piper x86_64 ready'; " +
                    "elif [ \"\$ARCH\" = \"aarch64\" ]; then " +
                    "curl -fsSL https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_aarch64.tar.gz | tar -xz -C '$installPath/bin' && echo 'Piper arm64 ready'; " +
                    "fi; else echo 'Piper ready'; fi || echo 'Piper skipped, edge-tts fallback active'",
                onLog
            )
            runExecChecked(
                session,
                "'$installPath/.venv/bin/pip' install --no-cache-dir -r '$installPath/requirements.txt' && " +
                    "${sudoPrefix}systemctl restart dubstream.service && " +
                    "sleep 2 && curl -fsS http://127.0.0.1:8080/api/health",
                onLog
            )

            val cleanDomain = request.domain.trim().lowercase()
            val publicUrl = if (cleanDomain.isNotEmpty()) "https://$cleanDomain" else "http://${request.host}:8080"

            onLog("✓ سرور با آخرین نسخه پروژه آپدیت و ری‌استارت شد!")
            SshDeployResult(
                success = true,
                publicServerUrl = publicUrl,
                hostFingerprint = fp,
                summary = "سرور با موفقیت به آخرین نسخه آپدیت شد."
            )
        } catch (e: Exception) {
            onLog("✗ خطا در آپدیت: ${e.message ?: "خطای SSH"}")
            SshDeployResult(
                success = false,
                publicServerUrl = "",
                hostFingerprint = trustedFingerprint,
                summary = e.message ?: "آپدیت سرور ناموفق بود"
            )
        } finally {
            session?.disconnect()
        }
    }

    suspend fun checkRemoteStatus(
        request: SshDeployRequest,
        trustedFingerprint: String,
        onLog: (String) -> Unit
    ): SshDeployResult = withContext(Dispatchers.IO) {
        validateRequest(request)
        var session: Session? = null
        try {
            onLog("==> تست اتصال SSH و بررسی وضعیت سرویس روی ${request.host} ...")
            val (openedSession, fp) = openVerifiedSession(request, trustedFingerprint, onLog)
            session = openedSession

            runExecStreaming(
                session,
                "uname -a && (ffmpeg -version | head -n 1 || echo 'FFmpeg not installed') && " +
                    "(systemctl is-active dubstream.service || echo 'dubstream inactive') && " +
                    "free -h | head -n 2 && df -h / | tail -n 1",
                onLog
            )

            val cleanDomain = request.domain.trim().lowercase()
            val publicUrl = if (cleanDomain.isNotEmpty()) "https://$cleanDomain" else "http://${request.host}:8080"
            SshDeployResult(
                success = true,
                publicServerUrl = publicUrl,
                hostFingerprint = fp,
                summary = "اتصال SSH برقرار شد (اثر انگشت سرور: $fp)"
            )
        } catch (e: Exception) {
            onLog("✗ خطای اتصال SSH: ${e.message}")
            SshDeployResult(
                success = false,
                publicServerUrl = "",
                hostFingerprint = trustedFingerprint,
                summary = e.message ?: "اتصال SSH ناموفق بود"
            )
        } finally {
            session?.disconnect()
        }
    }

    private fun validateRequest(req: SshDeployRequest) {
        require(SAFE_HOST_REGEX.matches(req.host.trim())) { "آدرس IP یا هاست سرور معتبر نیست." }
        require(req.port in 1..65535) { "پورت SSH باید بین ۱ تا ۶۵۵۳۵ باشد." }
        require(SAFE_USER_REGEX.matches(req.username.trim())) { "نام کاربری SSH معتبر نیست." }
        require(req.password.isNotBlank()) { "رمز عبور SSH را وارد کنید." }
        require(SAFE_PATH_REGEX.matches(req.installPath.trim())) { "مسیر نصب سرور باید مانند /opt/dubstream باشد." }
        val cleanDomain = req.domain.trim()
        if (cleanDomain.isNotEmpty()) {
            require(SAFE_DOMAIN_REGEX.matches(cleanDomain)) { "نام دامنه واردشده معتبر نیست (مثلاً tv.example.com)." }
        }
    }

    private fun openVerifiedSession(
        req: SshDeployRequest,
        trustedFingerprint: String,
        onLog: (String) -> Unit
    ): Pair<Session, String> {
        val jsch = JSch()
        val session = jsch.getSession(req.username.trim(), req.host.trim(), req.port)
        session.setPassword(req.password)
        val config = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", "password,keyboard-interactive")
        }
        session.setConfig(config)
        session.connect(15_000)

        val hostKey = session.hostKey
        val fp = hostKey?.getFingerPrint(jsch) ?: "unknown"
        onLog("اثر انگشت کلید SSH سرور: $fp")
        if (trustedFingerprint.isNotBlank() && trustedFingerprint != fp) {
            session.disconnect()
            throw SecurityException(
                "هشدار امنیتی: اثر انگشت SSH سرور تغییر کرده است! قبلی: $trustedFingerprint — جدید: $fp"
            )
        }
        return session to fp
    }

    private fun uploadServerBundle(session: Session, remoteRoot: String, onLog: (String) -> Unit) {
        val sftp = session.openChannel("sftp") as ChannelSftp
        sftp.connect(15_000)
        try {
            uploadAssetTree(sftp, ASSET_BUNDLE_ROOT, remoteRoot, onLog)
        } finally {
            sftp.disconnect()
        }
    }

    private fun uploadAssetTree(
        sftp: ChannelSftp,
        assetPath: String,
        remoteDir: String,
        onLog: (String) -> Unit
    ) {
        ensureRemoteDir(sftp, remoteDir)
        val children = context.assets.list(assetPath) ?: return
        for (name in children) {
            val childAsset = "$assetPath/$name"
            val childRemote = "$remoteDir/$name"
            val grandChildren = context.assets.list(childAsset)
            if (grandChildren != null && grandChildren.isNotEmpty()) {
                uploadAssetTree(sftp, childAsset, childRemote, onLog)
            } else {
                context.assets.open(childAsset).use { input ->
                    sftp.put(input, childRemote, ChannelSftp.OVERWRITE)
                }
                onLog("  ↑ آپلود شد: $name")
            }
        }
    }

    private fun mergeAndUploadEnvFile(
        session: Session,
        remoteRoot: String,
        req: SshDeployRequest,
        onLog: (String) -> Unit
    ) {
        val envPath = "$remoteRoot/.env"
        val existingMap = linkedMapOf<String, String>()
        val sftp = session.openChannel("sftp") as ChannelSftp
        sftp.connect(10_000)
        try {
            try {
                val out = ByteArrayOutputStream()
                sftp.get(envPath, out)
                out.toString(StandardCharsets.UTF_8.name()).lineSequence().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=")) {
                        val k = trimmed.substringBefore("=").trim()
                        val v = trimmed.substringAfter("=").trim()
                        existingMap[k] = v
                    }
                }
            } catch (_: SftpException) {
                // First-time install: no .env yet
            }

            existingMap.putIfAbsent("PORT", "8080")
            existingMap.putIfAbsent("HOST", "0.0.0.0")
            existingMap["OWNER_ADMIN_EMAIL"] = req.ownerAdminEmail
            existingMap["BANDWIDTH_CAP_MBPS"] = req.bandwidthCapMbps.toString()
            existingMap.putIfAbsent("STREAM_IDLE_TIMEOUT_SEC", "90")
            existingMap.putIfAbsent("ALLOW_PRIVATE_STREAMS", "false")
            existingMap.putIfAbsent("DUB_CHUNK_SECONDS", "5")
            existingMap["STT_PROVIDER"] = req.sttProvider
            existingMap["TTS_PROVIDER"] = req.ttsProvider
            existingMap["LOCAL_WHISPER_MODEL"] = req.localWhisperModel
            existingMap.putIfAbsent("LOCAL_CPU_THREADS", "2")
            if (req.geminiApiKey.isNotBlank()) {
                existingMap["GEMINI_API_KEY"] = req.geminiApiKey.trim()
            }
            if (req.openaiApiKey.isNotBlank()) {
                existingMap["OPENAI_API_KEY"] = req.openaiApiKey.trim()
            }
            existingMap.putIfAbsent("GEMINI_MODEL", "gemini-2.5-flash")
            existingMap.putIfAbsent("OPENAI_CHAT_MODEL", "gpt-4o-mini")

            val serialized = existingMap.entries.joinToString("\n") { (k, v) -> "$k=$v" } + "\n"
            sftp.put(
                ByteArrayInputStream(serialized.toByteArray(StandardCharsets.UTF_8)),
                envPath,
                ChannelSftp.OVERWRITE
            )
            sftp.chmod(0x180, envPath) // 0600
            onLog("  ✓ فایل .env با دسترسی محدود 600 ذخیره شد.")
        } finally {
            sftp.disconnect()
        }
    }

    private fun uploadTextFileViaSftp(session: Session, remotePath: String, content: String) {
        val sftp = session.openChannel("sftp") as ChannelSftp
        sftp.connect(10_000)
        try {
            sftp.put(
                ByteArrayInputStream(content.toByteArray(StandardCharsets.UTF_8)),
                remotePath,
                ChannelSftp.OVERWRITE
            )
        } finally {
            sftp.disconnect()
        }
    }

    private fun ensureRemoteDir(sftp: ChannelSftp, path: String) {
        try {
            sftp.stat(path)
        } catch (_: SftpException) {
            sftp.mkdir(path)
        }
    }

    private fun runExecChecked(session: Session, command: String, onLog: (String) -> Unit) {
        var lastErrorLine = ""
        val code = runExecStreaming(session, command) { line ->
            if (line.contains("[stderr]") || line.contains("ERROR:", ignoreCase = true)) {
                lastErrorLine = line.removePrefix("  [stderr] ").trim()
            }
            onLog(line)
        }
        if (code != 0) {
            val detail = if (lastErrorLine.isNotBlank()) " — $lastErrorLine" else ""
            throw IllegalStateException("دستور روی سرور با کد خطای $code متوقف شد$detail")
        }
    }

    private fun runExecStreaming(session: Session, command: String, onLog: (String) -> Unit): Int {
        val channel = session.openChannel("exec") as ChannelExec
        channel.setCommand(command)
        channel.inputStream = null
        val stdout = channel.inputStream
        val stderr = channel.errStream
        channel.connect(15_000)

        try {
            val outReader = BufferedReader(InputStreamReader(stdout, StandardCharsets.UTF_8))
            val errReader = BufferedReader(InputStreamReader(stderr, StandardCharsets.UTF_8))
            while (true) {
                while (outReader.ready()) {
                    val line = outReader.readLine() ?: break
                    if (line.isNotBlank()) onLog("  $line")
                }
                while (errReader.ready()) {
                    val line = errReader.readLine() ?: break
                    if (line.isNotBlank()) onLog("  [stderr] $line")
                }
                if (channel.isClosed) {
                    var rem = outReader.readLine()
                    while (rem != null) {
                        if (rem.isNotBlank()) onLog("  $rem")
                        rem = outReader.readLine()
                    }
                    var remErr = errReader.readLine()
                    while (remErr != null) {
                        if (remErr.isNotBlank()) onLog("  [stderr] $remErr")
                        remErr = errReader.readLine()
                    }
                    break
                }
                Thread.sleep(150)
            }
            return channel.exitStatus
        } finally {
            channel.disconnect()
        }
    }

    private fun buildSystemdUnit(installPath: String): String = """
        [Unit]
        Description=DubStream IPTV Proxy & Live AI Dubbing Website
        After=network.target

        [Service]
        Type=simple
        WorkingDirectory=$installPath
        EnvironmentFile=$installPath/.env
        ExecStart=$installPath/.venv/bin/uvicorn main:app --host 0.0.0.0 --port 8080
        Restart=always
        RestartSec=3

        [Install]
        WantedBy=multi-user.target
    """.trimIndent() + "\n"

    private fun buildNginxConfig(domain: String): String = """
        server {
            listen 80;
            server_name $domain;
            client_max_body_size 250M;

            location / {
                proxy_pass http://127.0.0.1:8080;
                proxy_set_header Host ${'$'}host;
                proxy_set_header X-Real-IP ${'$'}remote_addr;
                proxy_set_header X-Forwarded-For ${'$'}proxy_add_x_forwarded_for;
                proxy_set_header X-Forwarded-Proto ${'$'}scheme;
                proxy_buffering off;
                proxy_read_timeout 300s;
            }
        }
    """.trimIndent() + "\n"
}
