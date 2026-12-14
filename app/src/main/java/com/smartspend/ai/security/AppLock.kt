package com.smartspend.ai.security

import com.smartspend.ai.i18n.tr

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Fingerprint / face / device PIN lock. Uses the phone's own screen lock as the PIN fallback,
 * so Spendix never stores a PIN itself.
 */
object AppLock {
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    private const val PREF_ENABLED = "app_lock_enabled"
    /** Re-lock if the app was in the background longer than this. */
    const val RELOCK_AFTER_MS = 30_000L

    fun isEnabled(context: Context) =
        context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).getBoolean(PREF_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) =
        context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).edit().putBoolean(PREF_ENABLED, enabled).apply()

    /** Null if the device can lock the app; otherwise a reason it cannot. */
    fun unavailableReason(context: Context): String? = when (BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)) {
        BiometricManager.BIOMETRIC_SUCCESS -> null
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> tr("Set up a screen lock (PIN, pattern or fingerprint) in your phone settings first.")
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> tr("This device has no supported lock method.")
        else -> tr("App lock is not available on this device.")
    }

    fun authenticate(activity: FragmentActivity, title: String = tr("Unlock Spendix"), onSuccess: () -> Unit, onFail: (String) -> Unit = {}) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail(errString.toString())
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(tr("Use your fingerprint, face or phone PIN"))
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build()
        )
    }
}

@Composable
fun LockScreen(onUnlockRequest: () -> Unit, message: String?) {
    LaunchedEffect(Unit) { onUnlockRequest() }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            Text(tr("Spendix is locked"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                message ?: tr("Unlock to see your finances"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlockRequest) {
                Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Unlock"))
            }
        }
    }
}
