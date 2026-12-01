package com.bxb.blackbox.autofill

import android.app.Activity
import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.content.IntentSender
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import com.bxb.blackbox.BxBApplication
import com.bxb.blackbox.R

enum class AutofillCardFieldRole {
    PAN,
    EXPIRY_FULL,
    EXPIRY_MONTH,
    EXPIRY_YEAR,
    CVV
}

data class AutofillTargetSlot(
    val autofillId: AutofillId,
    val role: AutofillCardFieldRole
)

/**
 * Pure Kotlin classifier matching official Android autofill hints, WebView W3C hints,
 * and common checkout labels without logging or persisting screen hierarchy data.
 */
object AutofillHintClassifier {

    fun classifyHints(hints: List<String>, hintText: String?): AutofillCardFieldRole? {
        val loweredHints = hints.map { it.trim().lowercase() }
        loweredHints.forEach { h ->
            when {
                h == View.AUTOFILL_HINT_CREDIT_CARD_NUMBER.lowercase() ||
                    h == "cc-number" || h.contains("card_number") || h.contains("cardnumber") ->
                    return AutofillCardFieldRole.PAN
                h == View.AUTOFILL_HINT_CREDIT_CARD_SECURITY_CODE.lowercase() ||
                    h == "cc-csc" || h == "cvv" || h == "cvc" ->
                    return AutofillCardFieldRole.CVV
                h == View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_MONTH.lowercase() || h == "cc-exp-month" ->
                    return AutofillCardFieldRole.EXPIRY_MONTH
                h == View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_YEAR.lowercase() || h == "cc-exp-year" ->
                    return AutofillCardFieldRole.EXPIRY_YEAR
                h == View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_DATE.lowercase() || h == "cc-exp" ->
                    return AutofillCardFieldRole.EXPIRY_FULL
            }
        }

        val label = hintText?.trim()?.lowercase().orEmpty()
        if (label.isBlank()) return null
        return when {
            label.contains("card number") || label.contains("card no") -> AutofillCardFieldRole.PAN
            label == "cvv" || label == "cvc" || label.contains("security code") -> AutofillCardFieldRole.CVV
            label.contains("expiry") || label.contains("mm/yy") || label.contains("exp date") -> AutofillCardFieldRole.EXPIRY_FULL
            else -> null
        }
    }
}

/**
 * Official Android Autofill Framework provider for payment cards.
 * Every fill response requires biometric / credential confirmation via [AutofillAuthActivity];
 * unauthenticated views never receive decrypted numbers, expiries, or CVVs.
 */
class BxBAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val slots = mutableListOf<AutofillTargetSlot>()
        collectCardSlots(structure, slots)
        if (slots.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val app = application as? BxBApplication
        val repo = app?.container?.vaultRepository
        val hasCards = repo?.hasActiveSession() == true &&
            repo.itemSummaries.value.any { it.category == com.bxb.core.vault.VaultGroupCategory.CARDS }

        val authIntent = Intent(this, AutofillAuthActivity::class.java).apply {
            putParcelableArrayListExtra(
                AutofillAuthActivity.EXTRA_AUTOFILL_IDS,
                ArrayList(slots.map { it.autofillId })
            )
            putStringArrayListExtra(
                AutofillAuthActivity.EXTRA_FIELD_ROLES,
                ArrayList(slots.map { it.role.name })
            )
        }
        val sender: IntentSender = PendingIntent.getActivity(
            this,
            request.id,
            authIntent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
        ).intentSender

        val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(
                android.R.id.text1,
                if (hasCards) "Fill card from BxB (Biometric required)" else "Unseal BxB Vault to autofill card"
            )
        }

        val datasetBuilder = Dataset.Builder(presentation).setAuthentication(sender)
        slots.forEach { slot ->
            datasetBuilder.setValue(slot.autofillId, null)
        }

        val response = FillResponse.Builder()
            .addDataset(datasetBuilder.build())
            .build()
        callback.onSuccess(response)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // Offline vault avoids silent cross-app interception saves by default.
        callback.onSuccess()
    }

    private fun collectCardSlots(structure: AssistStructure, out: MutableList<AutofillTargetSlot>) {
        for (i in 0 until structure.windowNodeCount) {
            traverseNode(structure.getWindowNodeAt(i).rootViewNode, out)
        }
    }

    private fun traverseNode(node: AssistStructure.ViewNode?, out: MutableList<AutofillTargetSlot>) {
        if (node == null) return
        val id = node.autofillId
        if (id != null && node.autofillType != View.AUTOFILL_TYPE_NONE) {
            val hints = node.autofillHints?.toList().orEmpty()
            val htmlAttrs = node.htmlInfo?.attributes?.mapNotNull { pair ->
                if (pair.first.equals("autocomplete", true)) pair.second else null
            }.orEmpty()
            val role = AutofillHintClassifier.classifyHints(hints + htmlAttrs, node.hint)
            if (role != null) {
                out += AutofillTargetSlot(id, role)
            }
        }
        for (i in 0 until node.childCount) {
            traverseNode(node.getChildAt(i), out)
        }
    }
}
