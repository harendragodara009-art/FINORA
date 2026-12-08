package com.example.core.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Configurable App Lock auto-lock timeout policy.
 */
enum class AutoLockTimeout(
    val key: String,
    val label: String,
    val timeoutMs: Long
) {
    IMMEDIATE("immediate", "Immediately", 0L),
    ONE_MINUTE("1m", "After 1 minute", 60_000L),
    FIVE_MINUTES("5m", "After 5 minutes", 5 * 60_000L),
    FIFTEEN_MINUTES("15m", "After 15 minutes", 15 * 60_000L),
    NEVER("never", "Never auto-lock", Long.MAX_VALUE);

    companion object {
        fun fromKey(key: String?): AutoLockTimeout =
            entries.firstOrNull { it.key == key } ?: ONE_MINUTE
    }
}

/**
 * Hardware biometric & system device-credential availability summary.
 */
enum class BiometricAvailability(val canAuthenticate: Boolean, val userMessage: String) {
    AVAILABLE(true, "Biometric or device screen lock is ready on this device."),
    NONE_ENROLLED(false, "No fingerprint, face, or screen lock is enrolled in Android Settings yet."),
    NO_HARDWARE(false, "This device does not report biometric authentication hardware."),
    HW_UNAVAILABLE(false, "Biometric sensor is temporarily unavailable. Use your FINORA PIN."),
    SECURITY_UPDATE_REQUIRED(false, "A system security update is required before biometrics can be used."),
    UNSUPPORTED(false, "Biometric authentication is not supported on this Android configuration.")
}

sealed interface PinVerifyResult {
    data object Verified : PinVerifyResult
    data class Incorrect(val remainingBeforeLockout: Int, val failedAttempts: Int) : PinVerifyResult
    data class LockedOut(val remainingSeconds: Long, val failedAttempts: Int) : PinVerifyResult
    data object NotConfigured : PinVerifyResult
    data class VaultError(val reason: String) : PinVerifyResult
}

sealed interface PinSetupResult {
    data object Success : PinSetupResult
    data class Error(val message: String) : PinSetupResult
}

sealed interface PinSetupWithRecoveryResult {
    data class Success(val recoveryCode: String) : PinSetupWithRecoveryResult
    data class Error(val message: String) : PinSetupWithRecoveryResult
}

sealed interface RecoveryCodeVerifyResult {
    data object Verified : RecoveryCodeVerifyResult
    data class Incorrect(val remainingBeforeLockout: Int, val failedAttempts: Int) : RecoveryCodeVerifyResult
    data class LockedOut(val remainingSeconds: Long, val failedAttempts: Int) : RecoveryCodeVerifyResult
    data object NotConfigured : RecoveryCodeVerifyResult
    data class VaultError(val reason: String) : RecoveryCodeVerifyResult
}

/**
 * Pure policy engine for determining when FINORA must re-lock on foregrounding or cold launch.
 */
object AppLockSessionPolicy {
    fun isAnyLockEnabled(biometricEnabled: Boolean, pinConfigured: Boolean): Boolean =
        biometricEnabled || pinConfigured

    fun shouldLockAfterBackground(
        biometricEnabled: Boolean,
        pinConfigured: Boolean,
        timeout: AutoLockTimeout,
        backgroundedAtMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isAnyLockEnabled(biometricEnabled, pinConfigured)) return false
        if (timeout == AutoLockTimeout.NEVER) return false
        if (backgroundedAtMs <= 0L) return true
        if (timeout == AutoLockTimeout.IMMEDIATE) return true
        val elapsed = (nowEpochMs - backgroundedAtMs).coerceAtLeast(0L)
        return elapsed >= timeout.timeoutMs
    }

    /**
     * Tiered lockout durations for repeated invalid PIN attempts:
     * - 1..4 failed: no lockout
     * - 5..7 failed: 30 seconds
     * - 8..9 failed: 120 seconds
     * - 10+ failed: 300 seconds (user should use Forgot PIN account recovery)
     */
    fun lockoutDurationMsForFailures(failedAttempts: Int): Long = when {
        failedAttempts >= 10 -> 300_000L
        failedAttempts >= 8 -> 120_000L
        failedAttempts >= 5 -> 30_000L
        else -> 0L
    }

    fun remainingAttemptsBeforeNextLockout(failedAttempts: Int): Int = when {
        failedAttempts < 5 -> 5 - failedAttempts
        failedAttempts < 8 -> 8 - failedAttempts
        failedAttempts < 10 -> 10 - failedAttempts
        else -> 0
    }
}

/**
 * Cryptographic abstraction wrapping local PIN vault metadata with AES-256-GCM.
 * Production builds ALWAYS use [AndroidKeystoreAesGcmCipher] backed by Android Keystore.
 * Never falls back to plaintext or hardcoded secrets in production.
 */
interface FinoraKeystoreCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
    fun deleteKey()
}

class AndroidKeystoreAesGcmCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : FinoraKeystoreCipher {

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        if (ciphertext.size < 16) throw IllegalArgumentException("Corrupted encrypted vault payload")
        val ivLen = ciphertext[0].toInt() and 0xFF
        if (ivLen < 12 || ciphertext.size <= 1 + ivLen) {
            throw IllegalArgumentException("Invalid GCM IV length")
        }
        val iv = ciphertext.copyOfRange(1, 1 + ivLen)
        val body = ciphertext.copyOfRange(1 + ivLen, ciphertext.size)
        val secretKey = getExistingKey() ?: throw IllegalStateException("Keystore key missing")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(body)
    }

    override fun deleteKey() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(keyAlias)) {
                ks.deleteEntry(keyAlias)
            }
        }
    }

    private fun getExistingKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(keyAlias, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        const val DEFAULT_KEY_ALIAS = "finora_app_pin_vault_aes_gcm_v1"
    }
}

/**
 * Pure JCE AES-256-GCM test cipher strictly for JVM/Robolectric unit tests where the
 * AndroidKeyStore provider is absent. Never instantiated in production runtime paths.
 */
internal class EphemeralTestAesGcmCipher : FinoraKeystoreCipher {
    private val random = SecureRandom()
    private var keyBytes: ByteArray = ByteArray(32).also { random.nextBytes(it) }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        val ivLen = ciphertext[0].toInt() and 0xFF
        val iv = ciphertext.copyOfRange(1, 1 + ivLen)
        val body = ciphertext.copyOfRange(1 + ivLen, ciphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(body)
    }

    override fun deleteKey() {
        keyBytes.fill(0)
        keyBytes = ByteArray(32).also { random.nextBytes(it) }
    }
}

/**
 * PBKDF2WithHmacSHA256 salted PIN key derivation with constant-time digest verification.
 * Plaintext PINs are never persisted or logged.
 */
object FinoraPinCrypto {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun validateNewPinFormat(pin: String): String? {
        if (pin.length !in 4..6) return "PIN must be 4 to 6 digits."
        if (!pin.all { it.isDigit() }) return "PIN must contain only digits (0-9)."
        // Reject trivially weak repeated digits like 0000 or 1111
        if (pin.toSet().size == 1) return "Choose a stronger PIN (avoid repeating the same digit)."
        return null
    }

    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val RECOVERY_CODE_LENGTH = 16

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    /**
     * Generates a cryptographically secure 16-character recovery code (~80 bits of entropy)
     * formatted as XXXX-XXXX-XXXX-XXXX using an unambiguous Base32 alphabet (no 0/O/1/I).
     */
    fun generateRecoveryCode(): String {
        val random = SecureRandom()
        val raw = CharArray(RECOVERY_CODE_LENGTH) {
            RECOVERY_ALPHABET[random.nextInt(RECOVERY_ALPHABET.length)]
        }
        return buildString(RECOVERY_CODE_LENGTH + 3) {
            for (i in raw.indices) {
                if (i > 0 && i % 4 == 0) append('-')
                append(raw[i])
            }
        }.also { raw.fill('\u0000') }
    }

    fun normalizeRecoveryCode(raw: String): String =
        raw.uppercase().filter { it in RECOVERY_ALPHABET }

    fun deriveHash(pin: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun constantTimeEquals(expected: ByteArray, actual: ByteArray): Boolean =
        MessageDigest.isEqual(expected, actual)
}

/**
 * Per-user Android Keystore-encrypted PIN vault stored in `noBackupFilesDir`.
 * Excluded from Android Auto Backup and Device-to-Device transfer; isolated per UID.
 * Supports backward-compatible v1 vaults and v2 vaults containing a PBKDF2-hashed recovery code.
 */
class FinoraPinVault(
    private val storageDir: File,
    private val cipher: FinoraKeystoreCipher = AndroidKeystoreAesGcmCipher(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val pbkdf2Iterations: Int = 120_000
) {
    private data class VaultRecord(
        val saltB64: String,
        val hashB64: String,
        val failedAttempts: Int,
        val lockoutUntilMs: Long,
        val updatedAtMs: Long,
        val recoverySaltB64: String = "",
        val recoveryHashB64: String = ""
    )

    private fun vaultFile(uid: String): File {
        val clean = uid.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64).ifBlank { "default" }
        return File(storageDir, "finora_pin_vault_$clean.enc")
    }

    fun hasPin(uid: String): Boolean = vaultFile(uid).exists()

    fun hasRecoveryCode(uid: String): Boolean {
        val rec = readRecord(uid) ?: return false
        return rec.recoverySaltB64.isNotBlank() && rec.recoveryHashB64.isNotBlank()
    }

    fun setPin(uid: String, newPin: String, confirmPin: String): PinSetupResult {
        return when (val res = setPinWithRecoveryCode(uid, newPin, confirmPin)) {
            is PinSetupWithRecoveryResult.Success -> PinSetupResult.Success
            is PinSetupWithRecoveryResult.Error -> PinSetupResult.Error(res.message)
        }
    }

    fun setPinWithRecoveryCode(uid: String, newPin: String, confirmPin: String): PinSetupWithRecoveryResult {
        if (uid.isBlank()) return PinSetupWithRecoveryResult.Error("Sign in to configure an App PIN.")
        FinoraPinCrypto.validateNewPinFormat(newPin)?.let { return PinSetupWithRecoveryResult.Error(it) }
        if (newPin != confirmPin) return PinSetupWithRecoveryResult.Error("PIN entries do not match.")

        val pinChars = newPin.toCharArray()
        val recoveryCode = FinoraPinCrypto.generateRecoveryCode()
        val normalizedRecoveryChars = FinoraPinCrypto.normalizeRecoveryCode(recoveryCode).toCharArray()
        return try {
            val salt = FinoraPinCrypto.generateSalt()
            val hash = FinoraPinCrypto.deriveHash(pinChars, salt, pbkdf2Iterations)
            val recSalt = FinoraPinCrypto.generateSalt()
            val recHash = FinoraPinCrypto.deriveHash(normalizedRecoveryChars, recSalt, pbkdf2Iterations)
            val record = VaultRecord(
                saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                hashB64 = Base64.encodeToString(hash, Base64.NO_WRAP),
                failedAttempts = 0,
                lockoutUntilMs = 0L,
                updatedAtMs = clockMs(),
                recoverySaltB64 = Base64.encodeToString(recSalt, Base64.NO_WRAP),
                recoveryHashB64 = Base64.encodeToString(recHash, Base64.NO_WRAP)
            )
            hash.fill(0)
            recHash.fill(0)
            writeRecord(uid, record)
            PinSetupWithRecoveryResult.Success(recoveryCode = recoveryCode)
        } catch (_: Exception) {
            // Fail closed: never fall back to unencrypted PIN storage
            PinSetupWithRecoveryResult.Error("Secure Keystore encryption is unavailable on this device.")
        } finally {
            pinChars.fill('\u0000')
            normalizedRecoveryChars.fill('\u0000')
        }
    }

    fun verifyPin(uid: String, candidatePin: String): PinVerifyResult {
        if (uid.isBlank() || !hasPin(uid)) return PinVerifyResult.NotConfigured
        val now = clockMs()
        val record = readRecord(uid) ?: return PinVerifyResult.VaultError(
            "Encrypted PIN vault could not be unlocked. Use Forgot PIN recovery after signing in again."
        )

        if (record.lockoutUntilMs > now) {
            val remainingSec = ((record.lockoutUntilMs - now) + 999L) / 1_000L
            return PinVerifyResult.LockedOut(remainingSec.coerceAtLeast(1L), record.failedAttempts)
        }

        val pinChars = candidatePin.toCharArray()
        return try {
            val salt = Base64.decode(record.saltB64, Base64.NO_WRAP)
            val expectedHash = Base64.decode(record.hashB64, Base64.NO_WRAP)
            val derived = FinoraPinCrypto.deriveHash(pinChars, salt, pbkdf2Iterations)
            val matched = FinoraPinCrypto.constantTimeEquals(expectedHash, derived)
            derived.fill(0)
            expectedHash.fill(0)

            if (matched) {
                if (record.failedAttempts != 0 || record.lockoutUntilMs != 0L) {
                    runCatching {
                        writeRecord(uid, record.copy(failedAttempts = 0, lockoutUntilMs = 0L, updatedAtMs = now))
                    }
                }
                PinVerifyResult.Verified
            } else {
                val nextAttempts = record.failedAttempts + 1
                val lockoutMs = AppLockSessionPolicy.lockoutDurationMsForFailures(nextAttempts)
                val nextLockoutUntil = if (lockoutMs > 0L) now + lockoutMs else 0L
                runCatching {
                    writeRecord(
                        uid,
                        record.copy(
                            failedAttempts = nextAttempts,
                            lockoutUntilMs = nextLockoutUntil,
                            updatedAtMs = now
                        )
                    )
                }
                if (lockoutMs > 0L) {
                    PinVerifyResult.LockedOut((lockoutMs + 999L) / 1_000L, nextAttempts)
                } else {
                    PinVerifyResult.Incorrect(
                        remainingBeforeLockout = AppLockSessionPolicy.remainingAttemptsBeforeNextLockout(nextAttempts),
                        failedAttempts = nextAttempts
                    )
                }
            }
        } catch (_: Exception) {
            PinVerifyResult.VaultError("Could not verify PIN securely.")
        } finally {
            pinChars.fill('\u0000')
        }
    }

    fun changePin(uid: String, currentPin: String, newPin: String, confirmNewPin: String): PinSetupResult {
        return when (val verified = verifyPin(uid, currentPin)) {
            PinVerifyResult.Verified -> setPin(uid, newPin, confirmNewPin)
            is PinVerifyResult.Incorrect -> PinSetupResult.Error(
                "Current PIN is incorrect (${verified.remainingBeforeLockout} attempt(s) remaining)."
            )
            is PinVerifyResult.LockedOut -> PinSetupResult.Error(
                "Too many incorrect attempts. Try again in ${verified.remainingSeconds}s."
            )
            PinVerifyResult.NotConfigured -> PinSetupResult.Error("No App PIN is currently configured.")
            is PinVerifyResult.VaultError -> PinSetupResult.Error(verified.reason)
        }
    }

    fun changePinWithRecoveryCode(uid: String, currentPin: String, newPin: String, confirmNewPin: String): PinSetupWithRecoveryResult {
        return when (val verified = verifyPin(uid, currentPin)) {
            PinVerifyResult.Verified -> setPinWithRecoveryCode(uid, newPin, confirmNewPin)
            is PinVerifyResult.Incorrect -> PinSetupWithRecoveryResult.Error(
                "Current PIN is incorrect (${verified.remainingBeforeLockout} attempt(s) remaining)."
            )
            is PinVerifyResult.LockedOut -> PinSetupWithRecoveryResult.Error(
                "Too many incorrect attempts. Try again in ${verified.remainingSeconds}s."
            )
            PinVerifyResult.NotConfigured -> PinSetupWithRecoveryResult.Error("No App PIN is currently configured.")
            is PinVerifyResult.VaultError -> PinSetupWithRecoveryResult.Error(verified.reason)
        }
    }

    /**
     * Verifies a user-provided one-time cryptographic recovery code using constant-time PBKDF2
     * comparison and enforces the same tiered brute-force lockout policy as PIN verification.
     */
    fun verifyRecoveryCode(uid: String, candidateCode: String): RecoveryCodeVerifyResult {
        if (uid.isBlank() || !hasPin(uid)) return RecoveryCodeVerifyResult.NotConfigured
        val now = clockMs()
        val record = readRecord(uid) ?: return RecoveryCodeVerifyResult.VaultError(
            "Encrypted PIN vault could not be unlocked. Re-authenticate with your FINORA account to reset your PIN."
        )
        if (record.recoverySaltB64.isBlank() || record.recoveryHashB64.isBlank()) {
            return RecoveryCodeVerifyResult.NotConfigured
        }
        if (record.lockoutUntilMs > now) {
            val remainingSec = ((record.lockoutUntilMs - now) + 999L) / 1_000L
            return RecoveryCodeVerifyResult.LockedOut(remainingSec.coerceAtLeast(1L), record.failedAttempts)
        }

        val normalized = FinoraPinCrypto.normalizeRecoveryCode(candidateCode)
        val codeChars = normalized.toCharArray()
        return try {
            val salt = Base64.decode(record.recoverySaltB64, Base64.NO_WRAP)
            val expectedHash = Base64.decode(record.recoveryHashB64, Base64.NO_WRAP)
            val derived = FinoraPinCrypto.deriveHash(codeChars, salt, pbkdf2Iterations)
            val matched = normalized.length >= 16 && FinoraPinCrypto.constantTimeEquals(expectedHash, derived)
            derived.fill(0)
            expectedHash.fill(0)

            if (matched) {
                runCatching {
                    writeRecord(uid, record.copy(failedAttempts = 0, lockoutUntilMs = 0L, updatedAtMs = now))
                }
                RecoveryCodeVerifyResult.Verified
            } else {
                val nextAttempts = record.failedAttempts + 1
                val lockoutMs = AppLockSessionPolicy.lockoutDurationMsForFailures(nextAttempts)
                val nextLockoutUntil = if (lockoutMs > 0L) now + lockoutMs else 0L
                runCatching {
                    writeRecord(
                        uid,
                        record.copy(
                            failedAttempts = nextAttempts,
                            lockoutUntilMs = nextLockoutUntil,
                            updatedAtMs = now
                        )
                    )
                }
                if (lockoutMs > 0L) {
                    RecoveryCodeVerifyResult.LockedOut((lockoutMs + 999L) / 1_000L, nextAttempts)
                } else {
                    RecoveryCodeVerifyResult.Incorrect(
                        remainingBeforeLockout = AppLockSessionPolicy.remainingAttemptsBeforeNextLockout(nextAttempts),
                        failedAttempts = nextAttempts
                    )
                }
            }
        } catch (_: Exception) {
            RecoveryCodeVerifyResult.VaultError("Could not verify recovery code securely.")
        } finally {
            codeChars.fill('\u0000')
        }
    }

    /**
     * Resets the user's App Lock PIN in-place strictly AFTER verified account re-authentication
     * or verified cryptographic recovery code. Rotates to a fresh recovery code, clears lockouts,
     * and preserves all user sessions, local caches, and cloud financial records.
     */
    fun resetPinAfterVerifiedRecovery(
        uid: String,
        newPin: String,
        confirmPin: String
    ): PinSetupWithRecoveryResult = setPinWithRecoveryCode(uid, newPin, confirmPin)

    fun disablePin(uid: String, currentPin: String): PinSetupResult {
        return when (val verified = verifyPin(uid, currentPin)) {
            PinVerifyResult.Verified -> {
                clearPinWithoutVerification(uid)
                PinSetupResult.Success
            }
            is PinVerifyResult.Incorrect -> PinSetupResult.Error(
                "Current PIN is incorrect (${verified.remainingBeforeLockout} attempt(s) remaining)."
            )
            is PinVerifyResult.LockedOut -> PinSetupResult.Error(
                "Too many incorrect attempts. Try again in ${verified.remainingSeconds}s."
            )
            PinVerifyResult.NotConfigured -> PinSetupResult.Success
            is PinVerifyResult.VaultError -> PinSetupResult.Error(verified.reason)
        }
    }

    /**
     * Used strictly AFTER confirmed account re-authentication (Forgot PIN recovery)
     * or confirmed permanent account deletion.
     */
    fun clearPinWithoutVerification(uid: String) {
        val file = vaultFile(uid)
        if (file.exists()) {
            // Overwrite file contents before deletion
            runCatching {
                val zeros = ByteArray(file.length().toInt().coerceIn(0, 4096))
                if (zeros.isNotEmpty()) file.writeBytes(zeros)
            }
            runCatching { file.delete() }
        }
    }

    fun currentLockoutRemainingSeconds(uid: String): Long {
        val rec = readRecord(uid) ?: return 0L
        val diff = rec.lockoutUntilMs - clockMs()
        return if (diff > 0L) (diff + 999L) / 1_000L else 0L
    }

    private fun writeRecord(uid: String, record: VaultRecord) {
        if (!storageDir.exists()) storageDir.mkdirs()
        val serialized =
            "v2|${record.saltB64}|${record.hashB64}|${record.failedAttempts}|${record.lockoutUntilMs}|${record.updatedAtMs}|${record.recoverySaltB64}|${record.recoveryHashB64}"
        val encrypted = cipher.encrypt(serialized.toByteArray(StandardCharsets.UTF_8))
        val target = vaultFile(uid)
        val tmp = File(storageDir, "${target.name}.tmp")
        tmp.writeBytes(encrypted)
        if (!tmp.renameTo(target)) {
            target.writeBytes(encrypted)
            tmp.delete()
        }
    }

    private fun readRecord(uid: String): VaultRecord? {
        val file = vaultFile(uid)
        if (!file.exists()) return null
        return try {
            val encrypted = file.readBytes()
            val plain = String(cipher.decrypt(encrypted), StandardCharsets.UTF_8)
            val parts = plain.split("|")
            if (parts.size < 6 || (parts[0] != "v1" && parts[0] != "v2")) return null
            VaultRecord(
                saltB64 = parts[1],
                hashB64 = parts[2],
                failedAttempts = parts[3].toIntOrNull() ?: 0,
                lockoutUntilMs = parts[4].toLongOrNull() ?: 0L,
                updatedAtMs = parts[5].toLongOrNull() ?: 0L,
                recoverySaltB64 = parts.getOrNull(6).orEmpty(),
                recoveryHashB64 = parts.getOrNull(7).orEmpty()
            )
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun forContext(context: Context): FinoraPinVault {
            val dir = runCatching { context.noBackupFilesDir }.getOrNull() ?: context.filesDir
            return FinoraPinVault(storageDir = dir)
        }
    }
}

/**
 * Official AndroidX BiometricPrompt & BiometricManager coordinator.
 * Supports Fingerprint, Face (where hardware/OS supports), and system Device Credential fallback.
 * Never fakes authentication and never stores biometric templates.
 */
object FinoraBiometricAuthenticator {

    fun biometricOnlyAuthenticators(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
    }

    fun allowedAuthenticators(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    }

    fun checkBiometricOnlyAvailability(context: Context): BiometricAvailability {
        return runCatching {
            val manager = BiometricManager.from(context)
            when (manager.canAuthenticate(biometricOnlyAuthenticators())) {
                BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.HW_UNAVAILABLE
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricAvailability.SECURITY_UPDATE_REQUIRED
                else -> BiometricAvailability.UNSUPPORTED
            }
        }.getOrElse { BiometricAvailability.UNSUPPORTED }
    }

    fun checkAvailability(context: Context): BiometricAvailability {
        val biometricOnly = checkBiometricOnlyAvailability(context)
        if (biometricOnly.canAuthenticate) return biometricOnly
        return runCatching {
            val manager = BiometricManager.from(context)
            when (manager.canAuthenticate(allowedAuthenticators())) {
                BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.HW_UNAVAILABLE
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricAvailability.SECURITY_UPDATE_REQUIRED
                else -> BiometricAvailability.UNSUPPORTED
            }
        }.getOrElse { BiometricAvailability.UNSUPPORTED }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        description: String? = null,
        allowDeviceCredentialFallback: Boolean = true,
        negativeButtonText: String = "Use another method",
        onUseAnotherMethod: (() -> Unit)? = null,
        onLockout: ((String) -> Unit)? = null,
        onSuccess: () -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onCancelled()
            return
        }
        val biometricOnlyReady = checkBiometricOnlyAvailability(activity).canAuthenticate
        val useBiometricOnlyWithNegativeBtn = !allowDeviceCredentialFallback && biometricOnlyReady
        val availability = if (useBiometricOnlyWithNegativeBtn) BiometricAvailability.AVAILABLE else checkAvailability(activity)
        if (!availability.canAuthenticate) {
            onError(availability.userMessage)
            return
        }
        runCatching {
            val executor = ContextCompat.getMainExecutor(activity)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                            if (onUseAnotherMethod != null) onUseAnotherMethod() else onCancelled()
                        }
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> onCancelled()
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> {
                            val lockoutMsg = "Biometrics temporarily locked by Android. Use your FINORA PIN or another unlock method."
                            if (onLockout != null) onLockout(lockoutMsg) else onError(lockoutMsg)
                        }
                        BiometricPrompt.ERROR_NO_BIOMETRICS,
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> onError(
                            "No biometric or screen lock is enrolled in Android Settings."
                        )
                        else -> onError(errString.toString().ifBlank { "Authentication failed. Please try again." })
                    }
                }

                override fun onAuthenticationFailed() {
                    // System dialog stays open and informs user to retry
                }
            }

            val prompt = BiometricPrompt(activity, executor, callback)
            val builder = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setConfirmationRequired(false)
            if (useBiometricOnlyWithNegativeBtn) {
                builder
                    .setAllowedAuthenticators(biometricOnlyAuthenticators())
                    .setNegativeButtonText(negativeButtonText)
            } else {
                builder.setAllowedAuthenticators(allowedAuthenticators())
            }
            if (!description.isNullOrBlank()) {
                builder.setDescription(description)
            }
            prompt.authenticate(builder.build())
        }.onFailure {
            onError("Biometric prompt could not be opened on this device.")
        }
    }
}
