package com.example.privatevault.data

internal object PinPolicy {
    const val NEW_DIGITS = 6
    private const val LEGACY_DIGITS = 4

    // Only pre-1.6 vaults have a PIN hash without a stored length.
    fun digits(hasPin: Boolean, saved: Int?): Int =
        if (hasPin && (saved == null || saved == LEGACY_DIGITS)) LEGACY_DIGITS else NEW_DIGITS

    fun acceptsInput(value: String, limit: Int) =
        value.length <= limit && value.all { it in '0'..'9' }

    fun validNew(value: String) = value.length == NEW_DIGITS && acceptsInput(value, NEW_DIGITS)
}

internal object BackupPasswordPolicy {
    const val MIN_LENGTH = 12

    fun acceptsNew(password: CharSequence): Boolean =
        Character.codePointCount(password, 0, password.length) >= MIN_LENGTH && password.isNotBlank()
}

/** Separate from file keys. Changing a fingerprint must not invalidate existing vault data. */
internal object BiometricSession {
    private const val ALIAS = "astra.session.biometric.v1"
    private const val PROVIDER = "AndroidKeyStore"

    @Suppress("DEPRECATION")
    @Synchronized fun prepare(enrolled: Boolean): javax.crypto.Mac {
        val store = java.security.KeyStore.getInstance(PROVIDER).apply { load(null) }
        val key = if (enrolled) {
            requireNotNull(store.getKey(ALIAS, null)) // No automatic re-enrollment after invalidation.
        } else {
            val params = android.security.keystore.KeyGenParameterSpec.Builder(
                ALIAS, android.security.keystore.KeyProperties.PURPOSE_SIGN
            ).setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                params.setUserAuthenticationParameters(0, android.security.keystore.KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else params.setUserAuthenticationValidityDurationSeconds(-1)
            javax.crypto.KeyGenerator.getInstance("HmacSHA256", PROVIDER).run {
                init(params.build())
                generateKey()
            }
        }
        return javax.crypto.Mac.getInstance("HmacSHA256").apply { init(key) }
    }
}
