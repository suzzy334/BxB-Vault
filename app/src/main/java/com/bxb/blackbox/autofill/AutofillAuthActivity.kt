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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.BxBApplication
import com.bxb.blackbox.ui.still.BxBStillTheme
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillLocalOnlyPill
import com.bxb.blackbox.ui.still.StillPinDotsRow
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillSecureKeypad
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.core.cards.CardNumberUtils
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricUnlockResult
import com.bxb.core.crypto.CardsPinManager
import com.bxb.core.crypto.CardsPinUnlockOutcome
import com.bxb.core.crypto.PinUnlockResult
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultRepository
import kotlinx.coroutines.launch
import java.util.Base64

/**
 * Biometric + 6-digit PIN gated activity displayed when the user taps BxB inside Android Autofill.
 * Never reveals any secret without confirming A17 vault credentials + Cards PIN,
 * and wipes temporary sessions immediately after returning the selected Dataset.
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
        var awaitingPinAfterBio by remember { mutableStateOf(false) }
        var awaitingCardsPin by remember { mutableStateOf(false) }
        var loginPinInput by remember { mutableStateOf("") }
        var loginPinErrorTrigger by remember { mutableIntStateOf(0) }
        var cardsPinInput by remember { mutableStateOf("") }
        var cardsPinErrorTrigger by remember { mutableIntStateOf(0) }
        var pendingBioSecret by remember { mutableStateOf<ByteArray?>(null) }
        var pendingTempVmk by remember { mutableStateOf<ByteArray?>(null) }
        var errorMsg by remember { mutableStateOf<String?>(null) }
        var bioAvailable by remember { mutableStateOf(false) }

        DisposableEffect(Unit) {
            onDispose {
                SensitiveBuffer.wipe(pendingBioSecret)
                SensitiveBuffer.wipe(pendingTempVmk)
            }
        }

        fun loadCardsFrom(repo: VaultRepository) {
            cards = repo.itemSummaries.value.filter { it.category == VaultGroupCategory.CARDS }
            awaitingCardsPin = false
            isAuthenticated = true
        }

        suspend fun completeVaultUnlock(vmk: ByteArray) {
            val repo = if (container.vaultRepository.hasActiveSession()) {
                container.vaultRepository
            } else {
                VaultRepository(app).also {
                    it.openRealVault(vmk)
                    unlockedTempRepo = it
                }
            }
            val needsCardsPin = container.coreSdk.cardsPinManager.hasPin() &&
                !container.coreSdk.cardsPinManager.needsLegacyUpgrade() &&
                !repo.isCardsSectionUnlocked.value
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

        fun promptBiometricUnlock(pendingPinChars: CharArray? = null) {
            scope.launch {
                val meta = container.securityRepository.loadMetadata()
                if (!meta.isOnboarded) {
                    SensitiveBuffer.wipe(pendingPinChars)
                    errorMsg = "Open BxB first to finish initial vault setup."
                    return@launch
                }
                bioAvailable = meta.biometricEnabled && !meta.biometricInvalidated && !meta.biometricSlotIvB64.isNullOrBlank()
                val ivB64 = meta.biometricSlotIvB64
                if (meta.biometricEnabled && !meta.biometricInvalidated && !ivB64.isNullOrBlank()) {
                    val iv = Base64.getDecoder().decode(ivB64)
                    container.biometricAuthHelper.tryPrepareDecryptCipher(container.keystoreManager, iv).fold(
                        onSuccess = { cipher ->
                            container.biometricAuthHelper.authenticateWithCrypto(
                                activity = this@AutofillAuthActivity,
                                title = "BxB Autofill",
                                subtitle = "Authenticate to fill card fields",
                                negativeButtonText = "Use PIN",
                                cipher = cipher,
                                onSuccess = { unlockedCipher ->
                                    scope.launch {
                                        when (val res = container.securityRepository.unwrapBiometricSlot(unlockedCipher)) {
                                            is BiometricUnlockResult.UnlockedReal -> {
                                                SensitiveBuffer.wipe(pendingPinChars)
                                                completeVaultUnlock(res.vaultMasterKey)
                                            }
                                            is BiometricUnlockResult.NeedPinSecondFactor -> {
                                                SensitiveBuffer.wipe(pendingBioSecret)
                                                pendingBioSecret = res.bioFactorSecret
                                                if (pendingPinChars != null) {
                                                    val resPin = container.securityRepository.unlockWithPin(pendingPinChars, pendingBioSecret)
                                                    SensitiveBuffer.wipe(pendingPinChars)
                                                    if (resPin is PinUnlockResult.UnlockedReal) {
                                                        SensitiveBuffer.wipe(pendingBioSecret)
                                                        pendingBioSecret = null
                                                        completeVaultUnlock(resPin.vaultMasterKey)
                                                        return@launch
                                                    }
                                                }
                                                awaitingPinAfterBio = true
                                            }
                                            BiometricUnlockResult.BiometricInvalidated -> {
                                                SensitiveBuffer.wipe(pendingPinChars)
                                                bioAvailable = false
                                                errorMsg = if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                                                    "Biometrics changed. Recover inside BxB app first."
                                                } else {
                                                    "Biometrics changed; enter 6-digit PIN."
                                                }
                                            }
                                            is BiometricUnlockResult.LockedOut -> {
                                                SensitiveBuffer.wipe(pendingPinChars)
                                                errorMsg = "Locked out (${res.remainingSeconds}s)."
                                            }
                                        }
                                    }
                                },
                                onError = { msg ->
                                    SensitiveBuffer.wipe(pendingPinChars)
                                    if (msg != "Cancelled") errorMsg = msg
                                }
                            )
                        },
                        onFailure = {
                            SensitiveBuffer.wipe(pendingPinChars)
                            scope.launch { container.securityRepository.markBiometricInvalidated() }
                            bioAvailable = false
                            errorMsg = "Biometric key invalidated; enter 6-digit PIN or recover in app."
                        }
                    )
                } else {
                    SensitiveBuffer.wipe(pendingPinChars)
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
                        Text("Enter 6-digit Cards PIN", color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        StillPinDotsRow(
                            length = CardsPinManager.CARDS_PIN_LENGTH,
                            filled = cardsPinInput.length,
                            errorTrigger = cardsPinErrorTrigger,
                            isError = errorMsg != null
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = colors.crimson, fontSize = 12.sp)
                        }
                        StillSecureKeypad(
                            onDigit = { ch ->
                                if (cardsPinInput.length < CardsPinManager.CARDS_PIN_LENGTH) {
                                    val next = cardsPinInput + ch
                                    cardsPinInput = next
                                    errorMsg = null
                                    if (next.length == CardsPinManager.CARDS_PIN_LENGTH) {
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
                                                    CardsPinUnlockOutcome.NotConfigured,
                                                    CardsPinUnlockOutcome.LegacyPinUpgradeRequired -> {
                                                        SensitiveBuffer.wipe(vmk)
                                                        pendingTempVmk = null
                                                        loadCardsFrom(unlockedTempRepo ?: container.vaultRepository)
                                                    }
                                                    CardsPinUnlockOutcome.HardwareSecretUnavailable -> {
                                                        cardsPinErrorTrigger++
                                                        errorMsg = "Hardware secret unavailable"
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
                StillSurfaceCard(padding = 16.dp, extruded = true) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (awaitingPinAfterBio) {
                                "Biometric verified · Enter 6-digit PIN"
                            } else {
                                "Unlock with 6-digit PIN or Biometric"
                            },
                            color = colors.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        StillPinDotsRow(
                            length = 6,
                            filled = loginPinInput.length,
                            errorTrigger = loginPinErrorTrigger,
                            isError = errorMsg != null
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = colors.crimson, fontSize = 12.sp)
                        }
                        if (bioAvailable && !awaitingPinAfterBio) {
                            StillSecondaryButton(
                                text = "Verify Biometric",
                                glyph = StillGlyph.BIOMETRIC,
                                onClick = { promptBiometricUnlock() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        StillSecureKeypad(
                            onDigit = { ch ->
                                if (loginPinInput.length < 6) {
                                    val next = loginPinInput + ch
                                    loginPinInput = next
                                    errorMsg = null
                                    if (next.length == 6) {
                                        val pinChars = next.toCharArray()
                                        loginPinInput = ""
                                        scope.launch {
                                            when (val res = container.securityRepository.unlockWithPin(pinChars, pendingBioSecret)) {
                                                is PinUnlockResult.UnlockedReal -> {
                                                    SensitiveBuffer.wipe(pinChars)
                                                    SensitiveBuffer.wipe(pendingBioSecret)
                                                    pendingBioSecret = null
                                                    completeVaultUnlock(res.vaultMasterKey)
                                                }
                                                PinUnlockResult.NeedBiometricSecondFactor -> {
                                                    promptBiometricUnlock(pendingPinChars = pinChars)
                                                }
                                                is PinUnlockResult.Failed -> {
                                                    SensitiveBuffer.wipe(pinChars)
                                                    loginPinErrorTrigger++
                                                    errorMsg = if (res.lockoutSeconds > 0L) "Cooldown · ${res.lockoutSeconds}s" else "Incorrect PIN"
                                                }
                                                is PinUnlockResult.LockedOut -> {
                                                    SensitiveBuffer.wipe(pinChars)
                                                    loginPinErrorTrigger++
                                                    errorMsg = "Cooldown · ${res.remainingSeconds}s"
                                                }
                                                else -> {
                                                    SensitiveBuffer.wipe(pinChars)
                                                    loginPinErrorTrigger++
                                                    errorMsg = "Unlock unavailable; open BxB app to recover."
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            onBackspace = { if (loginPinInput.isNotEmpty()) loginPinInput = loginPinInput.dropLast(1) },
                            onBiometricShortcut = if (bioAvailable && !awaitingPinAfterBio) ({ promptBiometricUnlock() }) else null,
                            onClearAll = if (!bioAvailable || awaitingPinAfterBio) ({ loginPinInput = "" }) else null
                        )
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
