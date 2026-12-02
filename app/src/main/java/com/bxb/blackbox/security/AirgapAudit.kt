package com.bxb.blackbox.security

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.net.TrafficStats
import android.os.Process
import com.bxb.blackbox.R
import org.xmlpull.v1.XmlPullParser

data class AirgapCheckRow(
    val id: String,
    val label: String,
    val passed: Boolean,
    val failureReason: String? = null
)

data class AirgapProbeSnapshot(
    val uidTxBytes: Long,
    val hasInternetPermission: Boolean,
    val allowBackupFlagSet: Boolean,
    val dataExtractionRulesComplete: Boolean
)

/**
 * Live runtime verification backing the Airgap panel (§4.4):
 * - TrafficStats.getUidTxBytes(Process.myUid()): hidden when UNSUPPORTED (< 0)
 * - Offline by design (static architectural guarantee)
 * - PackageInfo.requestedPermissions contains no INTERNET
 * - No cloud sync (enforced by verify_offline.sh)
 * - ApplicationInfo.FLAG_ALLOW_BACKUP unset & data-extraction rules exclude all domains
 */
object AirgapAudit {

    private val requiredDomains = setOf("database", "sharedpref", "file", "external", "root")

    fun runLiveChecks(context: Context): List<AirgapCheckRow> {
        val txBytes = runCatching { TrafficStats.getUidTxBytes(Process.myUid()) }
            .getOrDefault(TrafficStats.UNSUPPORTED.toLong())

        val hasInternet = runCatching {
            val info = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_PERMISSIONS
            )
            info.requestedPermissions?.contains(Manifest.permission.INTERNET) == true
        }.getOrDefault(true)

        val allowBackup = (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        val rulesOk = verifyExtractionRules(context)

        return evaluateSnapshot(
            AirgapProbeSnapshot(
                uidTxBytes = txBytes,
                hasInternetPermission = hasInternet,
                allowBackupFlagSet = allowBackup,
                dataExtractionRulesComplete = rulesOk
            )
        )
    }

    fun evaluateSnapshot(snapshot: AirgapProbeSnapshot): List<AirgapCheckRow> {
        val rows = mutableListOf<AirgapCheckRow>()

        if (snapshot.uidTxBytes != TrafficStats.UNSUPPORTED.toLong() && snapshot.uidTxBytes >= 0L) {
            val zeroTx = snapshot.uidTxBytes == 0L
            rows += AirgapCheckRow(
                id = "tx_bytes",
                label = "0 bytes sent",
                passed = zeroTx,
                failureReason = if (zeroTx) null else "${snapshot.uidTxBytes} bytes sent by UID"
            )
        }

        rows += AirgapCheckRow(
            id = "offline_design",
            label = "Offline by design",
            passed = true
        )

        rows += AirgapCheckRow(
            id = "no_internet",
            label = "No internet permission",
            passed = !snapshot.hasInternetPermission,
            failureReason = if (snapshot.hasInternetPermission) "INTERNET permission declared in package" else null
        )

        rows += AirgapCheckRow(
            id = "no_sync",
            label = "No cloud sync",
            passed = true
        )

        val backupDisabled = !snapshot.allowBackupFlagSet && snapshot.dataExtractionRulesComplete
        val backupReason = when {
            snapshot.allowBackupFlagSet && !snapshot.dataExtractionRulesComplete ->
                "FLAG_ALLOW_BACKUP set and extraction rules incomplete"
            snapshot.allowBackupFlagSet -> "ApplicationInfo.FLAG_ALLOW_BACKUP is enabled"
            !snapshot.dataExtractionRulesComplete -> "Data-extraction rules do not exclude all domains"
            else -> null
        }
        rows += AirgapCheckRow(
            id = "backup_disabled",
            label = "Backup disabled",
            passed = backupDisabled,
            failureReason = backupReason
        )

        return rows
    }

    private fun verifyExtractionRules(context: Context): Boolean {
        val cloudExcluded = mutableSetOf<String>()
        val transferExcluded = mutableSetOf<String>()
        val fullBackupExcluded = mutableSetOf<String>()

        runCatching {
            context.resources.getXml(R.xml.data_extraction_rules).use { parser ->
                var section = ""
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "cloud-backup" -> section = "cloud"
                            "device-transfer" -> section = "transfer"
                            "exclude" -> {
                                val domain = parser.getAttributeValue(null, "domain").orEmpty()
                                val path = parser.getAttributeValue(null, "path").orEmpty()
                                if (path == ".") {
                                    if (section == "cloud") cloudExcluded += domain
                                    else if (section == "transfer") transferExcluded += domain
                                }
                            }
                        }
                    } else if (event == XmlPullParser.END_TAG && (parser.name == "cloud-backup" || parser.name == "device-transfer")) {
                        section = ""
                    }
                    event = parser.next()
                }
            }
            context.resources.getXml(R.xml.backup_rules).use { parser ->
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "exclude") {
                        val domain = parser.getAttributeValue(null, "domain").orEmpty()
                        val path = parser.getAttributeValue(null, "path").orEmpty()
                        if (path == ".") fullBackupExcluded += domain
                    }
                    event = parser.next()
                }
            }
        }.onFailure { return false }

        return cloudExcluded.containsAll(requiredDomains) &&
            transferExcluded.containsAll(requiredDomains) &&
            fullBackupExcluded.containsAll(requiredDomains)
    }

    private inline fun <T> XmlResourceParser.use(block: (XmlResourceParser) -> T): T {
        return try {
            block(this)
        } finally {
            close()
        }
    }
}
