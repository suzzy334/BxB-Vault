package com.bxb.blackbox.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.BxBApplication
import com.bxb.blackbox.ui.still.BxBStillTheme
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillLocalOnlyPill
import com.bxb.blackbox.ui.still.StillPinDotsRow
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillSecureKeypad
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.core.cards.CardNumberUtils
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.CardsPinUnlockOutcome
import com.bxb.core.crypto.Gate2UnlockResult
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultRepository
import kotlinx.coroutines.launch
import java.util.Base64

/**
 * Biometric-gated activity displayed when the user taps BxB inside Android Autofill.
 * Never reveals any secret without confirming biometric CryptoObject or vault credentials,
 * and cleans up temporary sessions immediately after returning the selected Dataset.
 */
class AutofillAuthActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_AUTOFILL_IDS = "extra_autofill_ids"
        const val EXTRA_FIELD_ROLES = "extra_field_roles"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { window.setHideOverlayWindows(true) }
        }

        val app = application as BxBApplication
        val container = app.container
        val autofillIds: List<AutofillId> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(EXTRA_AUTOFILL_IDS, AutofillId::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<AutofillId>(EXTRA_AUTOFILL_IDS).orEmpty()
        }
        val roleNames = intent.getStringArrayListExtra(EXTRA_FIELD_ROLES).orEmpty()
        val slots = autofillIds.zip(roleNames).mapNotNull { (id, roleStr) ->
            runCatching { AutofillTargetSlot(id, AutofillCardFieldRole.valueOf(roleStr)) }.getOrNull()
        }

        if (slots.isEmpty()) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        setContent {
            val sessionState by remember { mutableStateOf(container.sessionCoordinator.state.value) }
            BxBStillTheme(themeMode = sessionState.stillThemeMode) {
                AutofillPickerContent(
                    app = app,
                    slots = slots,
                    onFillCard = { dataset ->
                        val reply = Intent().apply {
                            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
                        }
                        setResult(Activity.RESULT_OK, reply)
                        finish()
                    },
                    onCancel = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    }
                )
            }
        }
    }

    @Composable
    private fun AutofillPickerContent(
        app: BxBApplication,
        slots: List<AutofillTargetSlot>,
        onFillCard: (Dataset) -> Unit,
        onCancel: () -> Unit
    ) {
        val container = app.container
        val colors = LocalStillColors.current
        val scope = rememberCoroutineScope()

        var unlockedTempRepo by remember { mutableStateOf<VaultRepository?>(null) }
        var cards by remember { mutableStateOf<List<VaultItemSummary>>(emptyList()) }
        var isAuthenticated by remember { mutableStateOf(false) }
        var awaitingPasswordAfterBio by remember { mutableStateOf(false) }
        var awaitingCardsPin by remember { mutableStateOf(false) }
        var cardsPinInput by remember { mutableStateOf("") }
        var cardsPinErrorTrigger by remember { mutableIntStateOf(0) }
        var pendingHwSecret by remember { mutableStateOf<ByteArray?>(null) }
        var pendingTempVmk by remember { mutableStateOf<ByteArray?>(null) }
        var passwordInput by remember { mutableStateOf("") }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        DisposableEffect(Unit) {
            onDispose {
                SensitiveBuffer.wipe(pendingHwSecret)
                SensitiveBuffer.wipe(pendingTempVmk)
            }
        }

        fun loadCardsFrom(repo: VaultRepository) {
            cards = repo.itemSummaries.value.filter { it.category == VaultGroupCategory.CARDS }
            awaitingCardsPin = false
            isAuthenticated = true
        }

        suspend fun completeGate2Unlock(vmk: ByteArray) {
            val repo = if (container.vaultRepository.hasActiveSession()) {
                container.vaultRepository
            } else {
                VaultRepository(app).also {
                    it.openRealVault(vmk)
                    unlockedTempRepo = it
                }
            }
            val needsCardsPin = container.coreSdk.cardsPinManager.hasPin() && !repo.isCardsSectionUnlocked.value
            if (needsCardsPin) {
                SensitiveBuffer.wipe(pendingTempVmk)
                pendingTempVmk = vmk.copyOf()
                SensitiveBuffer.wipe(vmk)
                cardsPinInput = ""
                errorMsg = null
                awaitingCardsPin = true
            } else {
                SensitiveBuffer.wipe(vmk)
                loadCardsFrom(repo)
            }
        }

        fun promptBiometricUnlock() {
            scope.launch {
                val meta = container.securityRepository.loadMetadata()
                if (!meta.isOnboarded) {
                    errorMsg = "Open BxB first to finish initial vault setup."
                    return@launch
                }
                val ivB64 = meta.biometricSlotIvB64
                if (meta.biometricEnabled && !ivB64.isNullOrBlank()) {
                    val iv = Base64.getDecoder().decode(ivB64)
                    container.biometricAuthHelper.tryPrepareDecryptCipher(container.keystoreManager, iv).fold(
                        onSuccess = { cipher ->
                            container.biometricAuthHelper.authenticateWithCrypto(
                                activity = this@AutofillAuthActivity,
                                title = "BxB Autofill",
                                subtitle = "Authenticate to fill card fields",
                                negativeButtonText = "Use Password",
                                cipher = cipher,
                                onSuccess = { unlockedCipher ->
                                    scope.launch {
                                        when (val res = container.securityRepository.unwrapBiometricFactor(unlockedCipher)) {
                                            is Gate2UnlockResult.UnlockedReal -> completeGate2Unlock(res.vaultMasterKey)
                                            is Gate2UnlockResult.NeedPasswordSecondFactor -> {
                                                pendingHwSecret = res.hwFactorSecret
                                                awaitingPasswordAfterBio = true
                                            }
                                            else -> errorMsg = "Biometric verification did not unlock vault."
                                        }
                                    }
                                },
                                onError = { msg -> if (msg != "Cancelled") errorMsg = msg }
                            )
                        },
                        onFailure = { errorMsg = "Biometric key unavailable; enter vault password." }
                    )
                }
            }
        }

        LaunchedEffect(Unit) {
            promptBiometricUnlock()
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .safeDrawingPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("BxB · Card Autofill", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                StillLocalOnlyPill(onClick = {})
            }

            if (awaitingCardsPin) {
                StillSurfaceCard(padding = 16.dp, extruded = true) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enter 4-digit Cards PIN", color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        StillPinDotsRow(
                            length = 4,
                            filled = cardsPinInput.length,
                            errorTrigger = cardsPinErrorTrigger,
                            isError = errorMsg != null
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = colors.crimson, fontSize = 12.sp)
                        }
                        StillSecureKeypad(
                            onDigit = { ch ->
                                if (cardsPinInput.length < 4) {
                                    val next = cardsPinInput + ch
                                    cardsPinInput = next
                                    errorMsg = null
                                    if (next.length == 4) {
                                        val vmk = pendingTempVmk
                                        if (vmk != null) {
                                            val pinChars = next.toCharArray()
                                            cardsPinInput = ""
                                            scope.launch {
                                                when (val outcome = container.coreSdk.cardsPinManager.verifyPin(pinChars, vmk)) {
                                                    is CardsPinUnlockOutcome.Unlocked -> {
                                                        val repo = unlockedTempRepo ?: container.vaultRepository
                                                        repo.unlockCardsSection(outcome.cardsSectionKey)
                                                        SensitiveBuffer.wipe(outcome.cardsSectionKey)
                                                        SensitiveBuffer.wipe(vmk)
                                                        pendingTempVmk = null
                                                        loadCardsFrom(repo)
                                                    }
                                                    is CardsPinUnlockOutcome.InvalidPin -> {
                                                        cardsPinErrorTrigger++
                                                        errorMsg = if (outcome.lockoutSeconds > 0L) {
                                                            "Cooldown · ${outcome.lockoutSeconds}s"
                                                        } else {
                                                            "Incorrect Cards PIN"
                                                        }
                                                    }
                                                    is CardsPinUnlockOutcome.LockedOut -> {
                                                        cardsPinErrorTrigger++
                                                        errorMsg = "Cooldown · ${outcome.remainingSeconds}s"
                                                    }
                                                    CardsPinUnlockOutcome.NotConfigured -> {
                                                        SensitiveBuffer.wipe(vmk)
                                                        pendingTempVmk = null
                                                        loadCardsFrom(unlockedTempRepo ?: container.vaultRepository)
                                                    }
                                                }
                                                SensitiveBuffer.wipe(pinChars)
                                            }
                                        }
                                    }
                                }
                            },
                            onBackspace = { if (cardsPinInput.isNotEmpty()) cardsPinInput = cardsPinInput.dropLast(1) },
                            onClearAll = { cardsPinInput = "" }
                        )
                    }
                }
            } else if (!isAuthenticated) {
                StillSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (awaitingPasswordAfterBio) {
                                "Maximum Mode Step 2 of 2 · Enter Vault Password"
                            } else {
                                "Biometric or Vault Password required before autofilling"
                            },
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Vault Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = colors.crimson, fontSize = 12.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StillSecondaryButton(
                                text = "Biometric",
                                onClick = { promptBiometricUnlock() },
                                modifier = Modifier.weight(1f)
                            )
                            StillPrimaryButton(
                                text = "Verify",
                                onClick = {
                                    val chars = passwordInput.toCharArray()
                                    passwordInput = ""
                                    scope.launch {
                                        val res = container.securityRepository.unlockGate2WithPassword(chars, pendingHwSecret)
                                        SensitiveBuffer.wipe(chars)
                                        SensitiveBuffer.wipe(pendingHwSecret)
                                        pendingHwSecret = null
                                        when (res) {
                                            is Gate2UnlockResult.UnlockedReal -> completeGate2Unlock(res.vaultMasterKey)
                                            else -> errorMsg = "Incorrect credentials."
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Select a card to fill checkout fields cleanly on your device:",
                    color = colors.inkSecondary,
                    fontSize = 13.sp
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(cards, key = { it.id }) { summary ->
                        StillSurfaceCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        val repo = unlockedTempRepo ?: container.vaultRepository
                                        val full = repo.getItem(summary.id)
                                        if (full != null) {
                                            val pan = CardNumberUtils.digitsOnly(full.tier0And1Values["number"].orEmpty())
                                            val expiry = full.expiryMonthYear ?: full.tier0And1Values["expiry"].orEmpty()
                                            val cvvChars = full.sealedTier2Values["cvv"]?.let {
                                                repo.decryptTier2Chars(full.id, "cvv", it)
                                            }
                                            val cvvStr = cvvChars?.let { String(it) }.orEmpty()
                                            SensitiveBuffer.wipe(cvvChars)

                                            val expParts = expiry.split('/')
                                            val expMm = expParts.getOrNull(0).orEmpty()
                                            val expYy = expParts.getOrNull(1).orEmpty()

                                            val pres = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                                                setTextViewText(android.R.id.text1, "${full.issuer} · ${full.maskedSubtitle}")
                                            }
                                            val builder = Dataset.Builder(pres)
                                            slots.forEach { slot ->
                                                val v = when (slot.role) {
                                                    AutofillCardFieldRole.PAN -> pan
                                                    AutofillCardFieldRole.EXPIRY_FULL -> expiry
                                                    AutofillCardFieldRole.EXPIRY_MONTH -> expMm
                                                    AutofillCardFieldRole.EXPIRY_YEAR -> expYy
                                                    AutofillCardFieldRole.CVV -> cvvStr
                                                }
                                                if (v.isNotEmpty()) {
                                                    builder.setValue(slot.autofillId, AutofillValue.forText(v))
                                                }
                                            }
                                            unlockedTempRepo?.closeAndWipeMemory()
                                            onFillCard(builder.build())
                                        }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(summary.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(summary.issuer, color = colors.inkSecondary, fontSize = 12.sp)
                                }
                                Text(summary.maskedSubtitle, color = colors.ink, style = MonoTabularStyle, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            StillSecondaryButton(
                text = "Cancel",
                onClick = {
                    scope.launch {
                        unlockedTempRepo?.closeAndWipeMemory()
                        onCancel()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
