package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SavedSshProfile
import com.example.data.model.UserAccount
import com.example.data.model.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(name = "dubstream_auth")

data class AuthSnapshot(
    val currentUser: UserAccount? = null,
    val isOwnerClaimed: Boolean = false,
    val sshProfile: SavedSshProfile = SavedSshProfile()
)

class AuthStore(private val context: Context) {

    companion object {
        const val OWNER_ADMIN_EMAIL = "appleid20821@gmail.com"
        private const val PBKDF2_ITERATIONS = 100_000
        private const val KEY_LENGTH_BITS = 256
    }

    private object Keys {
        val USERS_SET = stringSetPreferencesKey("users_records")
        val ACTIVE_EMAIL = stringPreferencesKey("active_email")
        val ACTIVE_NAME = stringPreferencesKey("active_name")
        val ACTIVE_ROLE = stringPreferencesKey("active_role")

        // Non-sensitive SSH deployment profile (SSH root password is NEVER stored on disk)
        val SSH_HOST = stringPreferencesKey("ssh_host")
        val SSH_PORT = intPreferencesKey("ssh_port")
        val SSH_USER = stringPreferencesKey("ssh_user")
        val SSH_DOMAIN = stringPreferencesKey("ssh_domain")
        val SSH_INSTALL_PATH = stringPreferencesKey("ssh_install_path")
        val SSH_TRUSTED_FP = stringPreferencesKey("ssh_trusted_fp")
    }

    val authFlow: Flow<AuthSnapshot> = context.authDataStore.data.map { prefs ->
        val activeEmail = prefs[Keys.ACTIVE_EMAIL].orEmpty()
        val user = if (activeEmail.isNotBlank()) {
            UserAccount(
                email = activeEmail,
                displayName = prefs[Keys.ACTIVE_NAME].orEmpty().ifBlank { activeEmail.substringBefore("@") },
                role = if (prefs[Keys.ACTIVE_ROLE] == "ADMIN" || activeEmail.equals(OWNER_ADMIN_EMAIL, ignoreCase = true)) {
                    UserRole.ADMIN
                } else {
                    UserRole.USER
                }
            )
        } else null

        val records = prefs[Keys.USERS_SET] ?: emptySet()
        val ownerClaimed = records.any { it.startsWith("$OWNER_ADMIN_EMAIL|", ignoreCase = true) }

        val ssh = SavedSshProfile(
            host = prefs[Keys.SSH_HOST].orEmpty(),
            port = prefs[Keys.SSH_PORT] ?: 22,
            username = prefs[Keys.SSH_USER].orEmpty().ifBlank { "root" },
            domain = prefs[Keys.SSH_DOMAIN].orEmpty(),
            installPath = prefs[Keys.SSH_INSTALL_PATH].orEmpty().ifBlank { "/opt/dubstream" },
            trustedFingerprint = prefs[Keys.SSH_TRUSTED_FP].orEmpty()
        )

        AuthSnapshot(
            currentUser = user,
            isOwnerClaimed = ownerClaimed,
            sshProfile = ssh
        )
    }

    suspend fun registerLocal(
        rawEmail: String,
        password: String,
        displayName: String
    ): Result<UserAccount> {
        val email = rawEmail.trim().lowercase()
        if (!email.contains("@") || !email.substringAfter("@").contains(".")) {
            return Result.failure(IllegalArgumentException("لطفاً یک ایمیل معتبر وارد کنید."))
        }
        if (password.length < 8) {
            return Result.failure(IllegalArgumentException("رمز عبور باید حداقل ۸ کاراکتر باشد."))
        }

        val prefs = context.authDataStore.data.first()
        val existing = prefs[Keys.USERS_SET] ?: emptySet()
        if (existing.any { it.substringBefore("|").equals(email, ignoreCase = true) }) {
            return Result.failure(IllegalStateException("این ایمیل قبلاً ثبت شده است. از بخش ورود استفاده کنید."))
        }

        val role = if (email == OWNER_ADMIN_EMAIL) UserRole.ADMIN else UserRole.USER
        val safeName = displayName.trim().replace("|", " ").ifBlank {
            if (role == UserRole.ADMIN) "مدیر سیستم" else email.substringBefore("@")
        }
        val (saltHex, hashHex) = hashPassword(password)
        val record = "$email|$safeName|${role.name}|$saltHex|$hashHex"

        context.authDataStore.edit { editPrefs ->
            val updated = (editPrefs[Keys.USERS_SET] ?: emptySet()) + record
            editPrefs[Keys.USERS_SET] = updated
            editPrefs[Keys.ACTIVE_EMAIL] = email
            editPrefs[Keys.ACTIVE_NAME] = safeName
            editPrefs[Keys.ACTIVE_ROLE] = role.name
        }

        return Result.success(UserAccount(email = email, displayName = safeName, role = role))
    }

    suspend fun loginLocal(rawEmail: String, password: String): Result<UserAccount> {
        val email = rawEmail.trim().lowercase()
        val prefs = context.authDataStore.data.first()
        val existing = prefs[Keys.USERS_SET] ?: emptySet()
        val matched = existing.firstOrNull { it.substringBefore("|").equals(email, ignoreCase = true) }
            ?: return Result.failure(
                IllegalArgumentException(
                    if (email == OWNER_ADMIN_EMAIL) {
                        "حساب مدیر هنوز فعال‌سازی نشده است. لطفاً ابتدا در تب «عضویت / فعال‌سازی» رمز خود را ثبت کنید."
                    } else {
                        "حسابی با این ایمیل پیدا نشد. لطفاً ابتدا ثبت‌نام کنید."
                    }
                )
            )

        val parts = matched.split("|")
        if (parts.size < 5) {
            return Result.failure(IllegalStateException("اطلاعات حساب نامعتبر است."))
        }
        val storedName = parts[1]
        val storedRole = if (parts[2] == "ADMIN" || email == OWNER_ADMIN_EMAIL) UserRole.ADMIN else UserRole.USER
        val saltHex = parts[3]
        val expectedHashHex = parts[4]

        if (!verifyPassword(password, saltHex, expectedHashHex)) {
            return Result.failure(IllegalArgumentException("ایمیل یا رمز عبور اشتباه است."))
        }

        context.authDataStore.edit { editPrefs ->
            editPrefs[Keys.ACTIVE_EMAIL] = email
            editPrefs[Keys.ACTIVE_NAME] = storedName
            editPrefs[Keys.ACTIVE_ROLE] = storedRole.name
        }

        return Result.success(UserAccount(email = email, displayName = storedName, role = storedRole))
    }

    suspend fun setActiveSession(account: UserAccount) {
        context.authDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_EMAIL] = account.email.lowercase()
            prefs[Keys.ACTIVE_NAME] = account.displayName
            prefs[Keys.ACTIVE_ROLE] = account.role.name
        }
    }

    suspend fun logout() {
        context.authDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_EMAIL)
            prefs.remove(Keys.ACTIVE_NAME)
            prefs.remove(Keys.ACTIVE_ROLE)
        }
    }

    suspend fun saveSshProfile(profile: SavedSshProfile) {
        context.authDataStore.edit { prefs ->
            prefs[Keys.SSH_HOST] = profile.host.trim()
            prefs[Keys.SSH_PORT] = profile.port.coerceIn(1, 65535)
            prefs[Keys.SSH_USER] = profile.username.trim().ifBlank { "root" }
            prefs[Keys.SSH_DOMAIN] = profile.domain.trim().lowercase()
            prefs[Keys.SSH_INSTALL_PATH] = profile.installPath.trim().ifBlank { "/opt/dubstream" }
            if (profile.trustedFingerprint.isNotBlank()) {
                prefs[Keys.SSH_TRUSTED_FP] = profile.trustedFingerprint
            }
        }
    }

    suspend fun saveTrustedFingerprint(fingerprint: String) {
        context.authDataStore.edit { prefs ->
            prefs[Keys.SSH_TRUSTED_FP] = fingerprint
        }
    }

    suspend fun clearTrustedFingerprint() {
        context.authDataStore.edit { prefs ->
            prefs.remove(Keys.SSH_TRUSTED_FP)
        }
    }

    private fun hashPassword(password: String): Pair<String, String> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val derived = derivePbkdf2(password, salt)
        return salt.toHex() to derived.toHex()
    }

    private fun verifyPassword(password: String, saltHex: String, expectedHashHex: String): Boolean {
        return try {
            val salt = saltHex.hexToBytes()
            val expected = expectedHashHex.hexToBytes()
            val actual = derivePbkdf2(password, salt)
            MessageDigest.isEqual(actual, expected)
        } catch (_: Exception) {
            false
        }
    }

    private fun derivePbkdf2(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        val len = length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            out[i / 2] = ((Character.digit(this[i], 16) shl 4) + Character.digit(this[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }
}
