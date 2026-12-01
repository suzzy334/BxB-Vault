package com.bxb.blackbox

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bxb.blackbox.security.VaultSensorManager
import com.bxb.blackbox.ui.screens.AddCardScreen
import com.bxb.blackbox.ui.screens.CardDetailScreen
import com.bxb.blackbox.ui.screens.CardsPinGateScreen
import com.bxb.blackbox.ui.screens.CardsSectionScreen
import com.bxb.blackbox.ui.screens.Gate1PinScreen
import com.bxb.blackbox.ui.screens.Gate2VaultAuthScreen
import com.bxb.blackbox.ui.screens.OnboardingScreen
import com.bxb.blackbox.ui.screens.OpeningSealScreen
import com.bxb.blackbox.ui.screens.SectionListScreen
import com.bxb.blackbox.ui.screens.TemplatePickerScreen
import com.bxb.blackbox.ui.screens.TransferRouteScreen
import com.bxb.blackbox.ui.screens.UniversalEditorScreen
import com.bxb.blackbox.ui.screens.UniversalItemDetailScreen
import com.bxb.blackbox.ui.screens.VaultHomeScreen
import com.bxb.blackbox.ui.screens.resolveDisplayNameAndMime
import com.bxb.blackbox.ui.still.BxBStillTheme
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.StillPrivacyVeilOverlay
import com.bxb.blackbox.ui.viewmodel.AuthViewModel
import com.bxb.blackbox.ui.viewmodel.CardsPinViewModel
import com.bxb.blackbox.ui.viewmodel.HomeViewModel
import com.bxb.blackbox.ui.viewmodel.ItemDetailViewModel
import com.bxb.blackbox.ui.viewmodel.ItemEditorViewModel
import com.bxb.blackbox.ui.viewmodel.LockStage
import com.bxb.blackbox.ui.viewmodel.TransferViewModel
import com.bxb.core.cards.EmvCardReadResult
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultSection
import com.bxb.feature.nfc.EmvNfcReader
import com.bxb.feature.scan.ScannerMode
import com.bxb.feature.scan.StillScannerOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class VaultRoute {
    data object Home : VaultRoute()
    data class CardsPinGate(val pendingRoute: VaultRoute, val pendingAction: (() -> Unit)? = null) : VaultRoute()
    data class Section(val section: VaultSection, val subsection: String = "All") : VaultRoute()
    data object TemplatePicker : VaultRoute()
    data class AddCard(val itemId: Long? = null) : VaultRoute()
    data class UniversalEditor(val itemId: Long? = null) : VaultRoute()
    data class ItemDetail(val itemId: Long, val isCard: Boolean) : VaultRoute()
    data object Transfer : VaultRoute()
}

class MainActivity : AppCompatActivity() {

    private val authViewModel: AuthViewModel by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()
    private val cardsPinViewModel: CardsPinViewModel by viewModels()
    private val editorViewModel: ItemEditorViewModel by viewModels()
    private val detailViewModel: ItemDetailViewModel by viewModels()
    private val transferViewModel: TransferViewModel by viewModels()

    private var nfcAdapter: NfcAdapter? = null
    private lateinit var sensorManager: VaultSensorManager
    private var screenOffReceiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Block screenshots, screen recordings & recent apps previews
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                window.setHideOverlayWindows(true)
            } catch (_: SecurityException) {
                window.decorView.filterTouchesWhenObscured = true
            }
        }
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        enableEdgeToEdge()

        val appContainer = (application as BxBApplication).container
        val sessionCoordinator = appContainer.sessionCoordinator
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        sensorManager = VaultSensorManager(this) {
            runOnUiThread {
                sessionCoordinator.lockVault(reason = "Protected by emergency motion lock.")
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    sessionCoordinator.onScreenOff()
                }
            }
        }
        screenOffReceiver = receiver
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }

        setContent {
            val sessionState by sessionCoordinator.state.collectAsStateWithLifecycle()
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val cardsPinState by cardsPinViewModel.uiState.collectAsStateWithLifecycle()
            val billingState by homeViewModel.billingState.collectAsStateWithLifecycle()
            val mdmPolicy by homeViewModel.mdmPolicy.collectAsStateWithLifecycle()
            val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()
            val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()
            val transferState by transferViewModel.uiState.collectAsStateWithLifecycle()

            var openingSealSeen by rememberSaveable { mutableStateOf(false) }
            var currentRoute by remember { mutableStateOf<VaultRoute>(VaultRoute.Home) }
            var returnSection by remember { mutableStateOf<VaultSection?>(null) }
            var activeQuickDocScanSection by remember { mutableStateOf<VaultSection?>(null) }

            val sectionQuickImportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                val sec = activeQuickDocScanSection
                activeQuickDocScanSection = null
                if (uri != null) {
                    val (name, mime) = resolveDisplayNameAndMime(this@MainActivity, uri)
                    val targetTpl = when {
                        sec == VaultSection.MEDIA || mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/") ->
                            "media_vault_folder"
                        sec == VaultSection.REPORTS_CERTS -> "medical_report"
                        else -> "encrypted_file_folder"
                    }
                    editorViewModel.startNew(targetTpl, sec?.subsections?.getOrNull(1).orEmpty())
                    editorViewModel.queueDocumentUri(uri, name, mime)
                    currentRoute = VaultRoute.UniversalEditor(null)
                }
            }

            LaunchedEffect(sessionState.sensorShieldEnabled, sessionState.optionalShimmerEnabled) {
                sensorManager.shieldEnabled = sessionState.sensorShieldEnabled
                sensorManager.rotationTrackingEnabled = sessionState.optionalShimmerEnabled
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            sensorManager.start()
                            sessionCoordinator.onActivityResumed()
                        }
                        Lifecycle.Event.ON_PAUSE -> {
                            sensorManager.stop()
                            disableNfcReaderMode()
                            sessionCoordinator.onActivityPaused()
                        }
                        Lifecycle.Event.ON_STOP -> {
                            sessionCoordinator.onActivityStopped()
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    sensorManager.stop()
                    disableNfcReaderMode()
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            LaunchedEffect(sessionState.lockStage) {
                if (sessionState.lockStage != LockStage.UNLOCKED) {
                    currentRoute = VaultRoute.Home
                    returnSection = null
                }
            }

            val accentColorOverride = remember(homeViewModel.branding) {
                homeViewModel.branding.accentArgbOverride?.let { Color(it.toInt()) }
            }

            BxBStillTheme(
                themeMode = sessionState.stillThemeMode,
                brandAccentOverride = accentColorOverride
            ) {
                val colors = LocalStillColors.current

                fun openSectionGuarded(section: VaultSection, subsection: String = "All") {
                    returnSection = section
                    val dest = VaultRoute.Section(section, subsection)
                    if (section.requiresCardsPinGate && !sessionState.isCardsUnlocked) {
                        cardsPinViewModel.prepareGate { currentRoute = dest }
                        currentRoute = VaultRoute.CardsPinGate(dest)
                    } else {
                        currentRoute = dest
                    }
                }

                fun openItemGuarded(summary: VaultItemSummary) {
                    val sec = VaultSection.resolveSection(summary)
                    val isCard = sec == VaultSection.CARDS
                    returnSection = sec
                    val dest = VaultRoute.ItemDetail(summary.id, isCard)
                    if (isCard && !sessionState.isCardsUnlocked) {
                        cardsPinViewModel.prepareGate {
                            detailViewModel.loadItem(summary.id)
                            currentRoute = dest
                        }
                        currentRoute = VaultRoute.CardsPinGate(dest)
                    } else {
                        detailViewModel.loadItem(summary.id)
                        currentRoute = dest
                    }
                }

                fun openNewCardGuarded(subsection: String = "Credit") {
                    val tplId = when {
                        subsection.equals("Debit", true) -> "debit_card"
                        subsection.equals("Prepaid", true) -> "prepaid_forex_card"
                        subsection.equals("Gift", true) -> "gift_card"
                        else -> "credit_card"
                    }
                    val dest = VaultRoute.AddCard(null)
                    if (!sessionState.isCardsUnlocked) {
                        cardsPinViewModel.prepareGate {
                            editorViewModel.startNew(tplId, subsection)
                            currentRoute = dest
                        }
                        currentRoute = VaultRoute.CardsPinGate(dest)
                    } else {
                        editorViewModel.startNew(tplId, subsection)
                        currentRoute = dest
                    }
                }

                Scaffold(containerColor = colors.bg) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when {
                            !openingSealSeen && sessionState.lockStage != LockStage.UNLOCKED -> {
                                OpeningSealScreen(onFinished = { openingSealSeen = true })
                            }

                            sessionState.lockStage == LockStage.LOADING -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = colors.accent)
                                }
                            }

                            sessionState.lockStage == LockStage.ONBOARDING -> {
                                OnboardingScreen(
                                    sessionState = sessionState,
                                    authState = authState,
                                    onGeneratePassphrase = authViewModel::generateOnboardingPassphrase,
                                    onSetupComplete = authViewModel::completeOnboardingSetup,
                                    onConfirmRecoverySaved = authViewModel::confirmRecoveryCodeSavedAndEnterVault,
                                    onEmergencyWipeReset = transferViewModel::wipeEntireVaultPermanently,
                                    onCopyRecoveryCode = { code ->
                                        sessionCoordinator.copySensitiveSecret("BxB Recovery Key", code, 15L)
                                    }
                                )
                            }

                            sessionState.lockStage == LockStage.GATE1_PIN -> {
                                Gate1PinScreen(
                                    sessionState = sessionState,
                                    authState = authState,
                                    onDigit = authViewModel::appendGate1Digit,
                                    onBackspace = authViewModel::backspaceGate1,
                                    onClear = authViewModel::clearGate1
                                )
                            }

                            sessionState.lockStage == LockStage.GATE2_VAULT_AUTH -> {
                                Gate2VaultAuthScreen(
                                    sessionState = sessionState,
                                    authState = authState,
                                    onTriggerBiometric = authViewModel::triggerGate2Biometric,
                                    onSubmitPassword = authViewModel::submitGate2Password,
                                    onOpenRecoveryDialog = authViewModel::setRecoveryDialogVisible,
                                    onSubmitRecoveryCode = authViewModel::submitRecoveryCodeUnlock
                                )
                            }

                            else -> {
                                BackHandler(enabled = currentRoute != VaultRoute.Home) {
                                    currentRoute = when (val r = currentRoute) {
                                        VaultRoute.Home -> VaultRoute.Home
                                        is VaultRoute.CardsPinGate -> VaultRoute.Home
                                        is VaultRoute.Section -> VaultRoute.Home
                                        VaultRoute.TemplatePicker -> VaultRoute.Home
                                        VaultRoute.Transfer -> {
                                            transferViewModel.resetToTransferHome()
                                            VaultRoute.Home
                                        }
                                        is VaultRoute.AddCard -> if (returnSection == VaultSection.CARDS) {
                                            VaultRoute.Section(VaultSection.CARDS)
                                        } else {
                                            VaultRoute.Home
                                        }
                                        is VaultRoute.UniversalEditor -> {
                                            val sec = returnSection
                                            if (sec != null) VaultRoute.Section(sec) else VaultRoute.Home
                                        }
                                        is VaultRoute.ItemDetail -> {
                                            val sec = returnSection
                                            if (sec != null) VaultRoute.Section(sec) else VaultRoute.Home
                                        }
                                    }
                                }

                                if (activeQuickDocScanSection != null && currentRoute is VaultRoute.Section) {
                                    val scanSec = activeQuickDocScanSection!!
                                    StillScannerOverlay(
                                        mode = ScannerMode.DOC_SCAN,
                                        onDocumentCaptured = { output ->
                                            activeQuickDocScanSection = null
                                            val targetTpl = if (scanSec == VaultSection.REPORTS_CERTS) "medical_report" else "encrypted_file_folder"
                                            editorViewModel.startNew(targetTpl, scanSec.subsections.getOrNull(1).orEmpty())
                                            editorViewModel.queueScannedDocument(output)
                                            currentRoute = VaultRoute.UniversalEditor(null)
                                        },
                                        onDismiss = { activeQuickDocScanSection = null }
                                    )
                                } else {
                                    when (val route = currentRoute) {
                                        VaultRoute.Home -> {
                                            VaultHomeScreen(
                                                homeState = homeState,
                                                sessionState = sessionState,
                                                billingState = billingState,
                                                mdmPolicy = mdmPolicy,
                                                brandTitle = homeViewModel.branding.productName,
                                                onSearchChange = homeViewModel::setSearchQuery,
                                                onOpenSection = { sec -> openSectionGuarded(sec) },
                                                onOpenItem = { item -> openItemGuarded(item) },
                                                onOpenTransfer = {
                                                    transferViewModel.resetToTransferHome()
                                                    currentRoute = VaultRoute.Transfer
                                                },
                                                onAddItem = { currentRoute = VaultRoute.TemplatePicker },
                                                onDismissTransferBanner = homeViewModel::dismissTransferBanner,
                                                onLockVault = { sessionCoordinator.lockVault() },
                                                onLockCardsRoom = { sessionCoordinator.lockCardsSectionOnly() },
                                                onOpenSupportSheet = homeViewModel::openSupportSheet,
                                                onCloseSupportSheet = homeViewModel::closeSupportSheet,
                                                onLaunchSupportPurchase = homeViewModel::launchSupportPurchase,
                                                onSetAutoLock = transferViewModel::setAutoLockTimeout,
                                                onSetSensorShield = transferViewModel::setSensorShieldEnabled,
                                                onSetReminders = transferViewModel::setRemindersEnabled,
                                                onWipeVaultPermanently = transferViewModel::wipeEntireVaultPermanently
                                            )
                                        }

                                        is VaultRoute.CardsPinGate -> {
                                            CardsPinGateScreen(
                                                uiState = cardsPinState,
                                                sessionState = sessionState,
                                                onBack = { currentRoute = VaultRoute.Home },
                                                onDigit = cardsPinViewModel::appendDigit,
                                                onBackspace = cardsPinViewModel::backspace,
                                                onClear = cardsPinViewModel::clear
                                            )
                                        }

                                        is VaultRoute.Section -> {
                                            if (route.section == VaultSection.CARDS) {
                                                val cards = homeState.allItems.filter {
                                                    VaultSection.resolveSection(it) == VaultSection.CARDS
                                                }
                                                CardsSectionScreen(
                                                    cards = cards,
                                                    selectedSubsection = route.subsection,
                                                    onSelectSubsection = { sub -> currentRoute = route.copy(subsection = sub) },
                                                    onBackHome = { currentRoute = VaultRoute.Home },
                                                    onLockCardsRoom = {
                                                        sessionCoordinator.lockCardsSectionOnly()
                                                        currentRoute = VaultRoute.Home
                                                    },
                                                    onAddCard = { sub -> openNewCardGuarded(sub) },
                                                    onOpenCardDetail = { id ->
                                                        detailViewModel.loadItem(id)
                                                        currentRoute = VaultRoute.ItemDetail(id, isCard = true)
                                                    },
                                                    onMoveCardOrder = homeViewModel::moveCardOrder
                                                )
                                            } else {
                                                val sectionItems = homeState.allItems.filter {
                                                    VaultSection.resolveSection(it) == route.section
                                                }
                                                SectionListScreen(
                                                    section = route.section,
                                                    items = sectionItems,
                                                    selectedSubsection = route.subsection,
                                                    onSelectSubsection = { sub -> currentRoute = route.copy(subsection = sub) },
                                                    onBackHome = { currentRoute = VaultRoute.Home },
                                                    onAddItem = { sec, sub ->
                                                        val defaultTpl = defaultTemplateFor(sec, sub)
                                                        editorViewModel.startNew(defaultTpl, if (sub == "All") "" else sub)
                                                        currentRoute = VaultRoute.UniversalEditor(null)
                                                    },
                                                    onOpenItem = { id ->
                                                        detailViewModel.loadItem(id)
                                                        currentRoute = VaultRoute.ItemDetail(id, isCard = false)
                                                    },
                                                    onQuickScanDoc = { activeQuickDocScanSection = route.section },
                                                    onQuickImportFile = {
                                                        activeQuickDocScanSection = route.section
                                                        sectionQuickImportLauncher.launch(arrayOf("*/*"))
                                                    }
                                                )
                                            }
                                        }

                                        VaultRoute.TemplatePicker -> {
                                            TemplatePickerScreen(
                                                templates = homeState.templates,
                                                cardsUnlocked = sessionState.isCardsUnlocked,
                                                onBack = { currentRoute = VaultRoute.Home },
                                                onPickTemplate = { tpl, defaultSub ->
                                                    if (tpl.category == VaultGroupCategory.CARDS) {
                                                        val dest = VaultRoute.AddCard(null)
                                                        if (!sessionState.isCardsUnlocked) {
                                                            cardsPinViewModel.prepareGate {
                                                                editorViewModel.startNew(tpl.id, defaultSub)
                                                                currentRoute = dest
                                                            }
                                                            currentRoute = VaultRoute.CardsPinGate(dest)
                                                        } else {
                                                            editorViewModel.startNew(tpl.id, defaultSub)
                                                            currentRoute = dest
                                                        }
                                                    } else {
                                                        editorViewModel.startNew(tpl.id, defaultSub)
                                                        currentRoute = VaultRoute.UniversalEditor(null)
                                                    }
                                                },
                                                onQuickScanToVault = { output ->
                                                    editorViewModel.startNew("encrypted_file_folder", "PDF")
                                                    editorViewModel.queueScannedDocument(output)
                                                    currentRoute = VaultRoute.UniversalEditor(null)
                                                },
                                                onQuickImportUriToVault = { uri, name, mime ->
                                                    val tplId = if (mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/")) {
                                                        "media_vault_folder"
                                                    } else {
                                                        "encrypted_file_folder"
                                                    }
                                                    editorViewModel.startNew(tplId, "")
                                                    editorViewModel.queueDocumentUri(uri, name, mime)
                                                    currentRoute = VaultRoute.UniversalEditor(null)
                                                },
                                                onCreateCustomTemplate = editorViewModel::createCustomTemplate
                                            )
                                        }

                                        is VaultRoute.AddCard -> {
                                            AddCardScreen(
                                                editorState = editorState,
                                                onSelectTemplate = editorViewModel::selectTemplate,
                                                onTitleChange = editorViewModel::updateTitle,
                                                onIssuerChange = editorViewModel::updateIssuer,
                                                onSelectBankDirectory = editorViewModel::selectIssuerFromDirectory,
                                                onSelectToneHex = editorViewModel::selectCardToneHex,
                                                onUpdateField = editorViewModel::updateField,
                                                onKeypadDigit = editorViewModel::appendCardKeypadDigit,
                                                onKeypadBackspace = editorViewModel::backspaceCardKeypadDigit,
                                                onKeypadClear = editorViewModel::clearCardKeypad,
                                                onFlipCard = editorViewModel::setCardFlipped,
                                                onTagsChange = editorViewModel::updateTagsText,
                                                onBillingDayChange = editorViewModel::updateBillingDay,
                                                onHelplineChange = editorViewModel::updateHelpline,
                                                onPerItemBioChange = editorViewModel::setPerItemBiometric,
                                                onApplyScannedCard = editorViewModel::applyScannedCard,
                                                onSetNfcListening = editorViewModel::setNfcListening,
                                                onStartNfcListen = { _, onRead -> enableNfcReaderMode(onRead) },
                                                onStopNfcListen = { _ -> disableNfcReaderMode() },
                                                onApplyEmvNfcRead = editorViewModel::applyEmvNfcRead,
                                                onSave = {
                                                    editorViewModel.saveItem { savedId ->
                                                        detailViewModel.loadItem(savedId)
                                                        returnSection = VaultSection.CARDS
                                                        currentRoute = VaultRoute.ItemDetail(savedId, isCard = true)
                                                    }
                                                },
                                                onBack = {
                                                    currentRoute = if (route.itemId != null) {
                                                        VaultRoute.ItemDetail(route.itemId, isCard = true)
                                                    } else if (returnSection == VaultSection.CARDS) {
                                                        VaultRoute.Section(VaultSection.CARDS)
                                                    } else {
                                                        VaultRoute.Home
                                                    }
                                                }
                                            )
                                        }

                                        is VaultRoute.UniversalEditor -> {
                                            UniversalEditorScreen(
                                                editorState = editorState,
                                                onTitleChange = editorViewModel::updateTitle,
                                                onIssuerChange = editorViewModel::updateIssuer,
                                                onTagsChange = editorViewModel::updateTagsText,
                                                onUpdateField = editorViewModel::updateField,
                                                onPerItemBioChange = editorViewModel::setPerItemBiometric,
                                                onStripExifChange = editorViewModel::setStripExif,
                                                onApplyScannedId = editorViewModel::applyScannedId,
                                                onApplyScannedBarcode = editorViewModel::applyScannedBarcode,
                                                onQueueDocumentUri = editorViewModel::queueDocumentUri,
                                                onQueueScannedDoc = editorViewModel::queueScannedDocument,
                                                onRemovePendingAttachment = editorViewModel::removePendingAttachment,
                                                onSave = {
                                                    editorViewModel.saveItem { savedId ->
                                                        detailViewModel.loadItem(savedId)
                                                        currentRoute = VaultRoute.ItemDetail(savedId, isCard = false)
                                                    }
                                                },
                                                onBack = {
                                                    currentRoute = if (route.itemId != null) {
                                                        VaultRoute.ItemDetail(route.itemId, isCard = false)
                                                    } else {
                                                        val sec = returnSection
                                                        if (sec != null) VaultRoute.Section(sec) else VaultRoute.Home
                                                    }
                                                }
                                            )
                                        }

                                        is VaultRoute.ItemDetail -> {
                                            if (route.isCard) {
                                                CardDetailScreen(
                                                    detailState = detailState,
                                                    sessionState = sessionState,
                                                    vaultRepository = appContainer.vaultRepository,
                                                    onBack = {
                                                        detailViewModel.hideTier2Secrets()
                                                        currentRoute = VaultRoute.Section(VaultSection.CARDS)
                                                    },
                                                    onEdit = { id ->
                                                        editorViewModel.startEdit(id)
                                                        currentRoute = VaultRoute.AddCard(id)
                                                    },
                                                    onLockCardsRoom = {
                                                        detailViewModel.hideTier2Secrets()
                                                        sessionCoordinator.lockCardsSectionOnly()
                                                        currentRoute = VaultRoute.Home
                                                    },
                                                    onFlip = detailViewModel::toggleFlip,
                                                    onRevealTier2 = detailViewModel::toggleTier2Reveal,
                                                    onUnlockPerItem = detailViewModel::unlockPerItemGate,
                                                    onCopyField = detailViewModel::copyField,
                                                    onClearClipboardNow = sessionCoordinator::clearClipboardNow,
                                                    onOpenAttachment = detailViewModel::openAttachmentViewer,
                                                    onCloseAttachment = detailViewModel::closeAttachmentViewer,
                                                    onExportAttachmentToUri = detailViewModel::exportAttachmentToSafUri,
                                                    onDeleteAttachment = detailViewModel::deleteAttachment,
                                                    onDeleteItem = {
                                                        detailViewModel.deleteCurrentItem {
                                                            currentRoute = VaultRoute.Section(VaultSection.CARDS)
                                                        }
                                                    }
                                                )
                                            } else {
                                                UniversalItemDetailScreen(
                                                    detailState = detailState,
                                                    sessionState = sessionState,
                                                    vaultRepository = appContainer.vaultRepository,
                                                    onBack = {
                                                        detailViewModel.hideTier2Secrets()
                                                        val sec = returnSection
                                                        currentRoute = if (sec != null) VaultRoute.Section(sec) else VaultRoute.Home
                                                    },
                                                    onEdit = { id ->
                                                        editorViewModel.startEdit(id)
                                                        currentRoute = VaultRoute.UniversalEditor(id)
                                                    },
                                                    onUnlockPerItem = detailViewModel::unlockPerItemGate,
                                                    onRevealTier2 = detailViewModel::toggleTier2Reveal,
                                                    onSelectFolioPage = detailViewModel::selectFolioPage,
                                                    onToggleTicketBrightness = detailViewModel::toggleTicketBrightnessBoost,
                                                    onChangeBarcodeFormat = detailViewModel::changeBarcodeFormat,
                                                    onCopyField = detailViewModel::copyField,
                                                    onClearClipboardNow = sessionCoordinator::clearClipboardNow,
                                                    onAttachDocumentUri = detailViewModel::attachDocumentUri,
                                                    onAttachScannedDoc = detailViewModel::attachScannedDocument,
                                                    onOpenAttachment = detailViewModel::openAttachmentViewer,
                                                    onCloseAttachment = detailViewModel::closeAttachmentViewer,
                                                    onExportAttachmentToUri = detailViewModel::exportAttachmentToSafUri,
                                                    onDeleteAttachment = detailViewModel::deleteAttachment,
                                                    onDeleteItem = {
                                                        detailViewModel.deleteCurrentItem {
                                                            val sec = returnSection
                                                            currentRoute = if (sec != null) VaultRoute.Section(sec) else VaultRoute.Home
                                                        }
                                                    }
                                                )
                                            }
                                        }

                                        VaultRoute.Transfer -> {
                                            TransferRouteScreen(
                                                uiState = transferState,
                                                mdmPolicy = mdmPolicy,
                                                onBackHome = {
                                                    transferViewModel.resetToTransferHome()
                                                    currentRoute = VaultRoute.Home
                                                },
                                                onResetToHome = transferViewModel::resetToTransferHome,
                                                onStartSendPairing = transferViewModel::startSendPairingSession,
                                                onStartReceiveScanner = transferViewModel::startReceiveScanner,
                                                onPairingOrFrameScanned = transferViewModel::onPairingQrScannedByReceiver,
                                                onConfirmSasMatch = transferViewModel::confirmReceiverSasMatchAndProceed,
                                                onGenerateMultiQrStream = transferViewModel::generateMultiQrStream,
                                                onStepMultiQrChunk = transferViewModel::stepMultiQrChunk,
                                                onMarkOpticalComplete = transferViewModel::markOpticalTransferComplete,
                                                onExportEncryptedFile = transferViewModel::exportEncryptedVaultToUri,
                                                onImportEncryptedFile = transferViewModel::importEncryptedVaultFromUri,
                                                onCompleteQrImport = transferViewModel::completeQrTransferImport
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Subtle transient status banner
                        val banner = sessionState.statusBanner
                        if (!banner.isNullOrBlank() && sessionState.lockStage == LockStage.UNLOCKED) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .safeDrawingPadding()
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.ink)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(banner, color = Color.White, fontSize = 12.sp)
                            }
                        }

                        // Opaque matte Privacy Veil during app-switcher / pause transitions
                        StillPrivacyVeilOverlay(
                            visible = sessionState.privacyVeilVisible && sessionState.lockStage == LockStage.UNLOCKED,
                            onUnsealClick = { sessionCoordinator.dismissPrivacyVeil() }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        screenOffReceiver?.let { runCatching { unregisterReceiver(it) } }
    }

    private fun enableNfcReaderMode(onRead: (EmvCardReadResult) -> Unit) {
        val adapter = nfcAdapter ?: return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B
        runCatching {
            adapter.enableReaderMode(
                this,
                { tag ->
                    lifecycleScope.launch {
                        val read = withContext(Dispatchers.IO) { EmvNfcReader.readTag(tag) }
                        if (read != null) onRead(read)
                    }
                },
                flags,
                null
            )
        }
    }

    private fun disableNfcReaderMode() {
        runCatching { nfcAdapter?.disableReaderMode(this) }
    }
}

private fun defaultTemplateFor(section: VaultSection, subsection: String): String = when (section) {
    VaultSection.CARDS -> when {
        subsection.equals("Debit", true) -> "debit_card"
        subsection.equals("Prepaid", true) -> "prepaid_forex_card"
        subsection.equals("Gift", true) -> "gift_card"
        else -> "credit_card"
    }
    VaultSection.IDENTITY -> when {
        subsection.equals("PAN", true) -> "pan_card"
        subsection.equals("Voter ID", true) -> "voter_id"
        subsection.equals("Driving Lic", true) -> "driving_licence"
        subsection.equals("Passport", true) -> "passport"
        subsection.equals("Ration", true) -> "ration_card"
        subsection.equals("Health ID", true) -> "abha_health_id"
        else -> "aadhaar_card"
    }
    VaultSection.TICKETS -> when {
        subsection.equals("Train", true) -> "train_ticket"
        subsection.equals("Bus", true) -> "bus_ticket"
        subsection.equals("Metro", true) -> "metro_transit_card"
        subsection.equals("Cab", true) -> "cab_booking"
        subsection.equals("Events", true) -> "ferry_event_pass"
        else -> "flight_ticket"
    }
    VaultSection.REPORTS_CERTS -> when {
        subsection.equals("Insurance", true) -> "insurance_policy"
        subsection.equals("Certificates", true) -> "certificate_record"
        subsection.equals("Legal", true) -> "legal_property_deed"
        else -> "medical_report"
    }
    VaultSection.VEHICLE -> "vehicle_rc_insurance"
    VaultSection.EDUCATION_WORK -> when {
        subsection.equals("Employee ID", true) -> "employee_id"
        subsection.equals("Marksheets", true) -> "marksheet_transcript"
        subsection.equals("Offer Letters", true) -> "offer_letter"
        else -> "student_id"
    }
    VaultSection.CRYPTO_KEYS -> when {
        subsection.equals("Watch-Only", true) -> "watch_only_wallet"
        subsection.equals("Recovery Codes", true) -> "recovery_codes"
        else -> "bitcoin_crypto_wallet"
    }
    VaultSection.FILES -> "encrypted_file_folder"
    VaultSection.MEDIA -> "media_vault_folder"
    VaultSection.SECRET_NOTES -> when {
        subsection.equals("Bank", true) -> "bank_account"
        subsection.equals("Wi-Fi", true) -> "wifi_network"
        subsection.equals("Licence Keys", true) -> "software_licence"
        else -> "secure_note"
    }
}
