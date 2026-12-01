package com.bxb.blackbox

import android.app.Application
import com.bxb.blackbox.platform.DistributionBridge
import com.bxb.blackbox.platform.DistributionBridgeFactory
import com.bxb.blackbox.ui.viewmodel.VaultSessionCoordinator
import com.bxb.core.vault.BxBCoreSdk
import com.bxb.core.vault.VaultReminderWorker

class BxBContainer(app: Application) {
    val coreSdk = BxBCoreSdk(app)
    val keystoreManager get() = coreSdk.keystoreManager
    val biometricAuthHelper get() = coreSdk.biometricAuthHelper
    val preferencesStore get() = coreSdk.preferencesStore
    val securityRepository get() = coreSdk.securityRepository
    val vaultRepository get() = coreSdk.vaultRepository
    val binIndexManager get() = coreSdk.binIndexManager
    val securityScanner get() = coreSdk.securityScanner
    val clipboardHelper get() = coreSdk.clipboardHelper
    val distributionBridge: DistributionBridge = DistributionBridgeFactory.create(app, coreSdk.preferencesStore)
    val sessionCoordinator: VaultSessionCoordinator = VaultSessionCoordinator(app, this)
}

class BxBApplication : Application() {

    lateinit var container: BxBContainer
        private set

    override fun onCreate() {
        super.onCreate()
        BxBCoreSdk.loadNativeSqlCipher()
        container = BxBContainer(this)
        VaultReminderWorker.scheduleDaily(this)
    }
}
