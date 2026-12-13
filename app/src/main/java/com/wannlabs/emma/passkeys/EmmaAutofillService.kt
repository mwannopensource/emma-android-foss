package com.wannlabs.emma.passkeys

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.wannlabs.emma.R

/**
 * Official Android AutofillService powered by Emma Passkeys & Encrypted Vault.
 * Selectable under Android Settings -> Passwords, passkeys & accounts so Emma can
 * autofill imported Google passwords & credentials directly into Chrome and apps
 * while keeping Google Passkeys usable alongside Emma.
 */
class EmmaAutofillService : AutofillService() {

    private data class ParsedForm(
        val domainOrPkg: String,
        val usernameId: AutofillId?,
        val passwordId: AutofillId?
    )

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
        val form = parseStructure(structure)
        if (form.usernameId == null && form.passwordId == null) {
            callback.onSuccess(null)
            return
        }

        val vault = EmmaPasskeyVault(applicationContext)
        val matches = vault.findMatchesForDomainOrPackage(form.domainOrPkg)
            .ifEmpty { vault.listPasswords().take(5) }
        if (matches.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val responseBuilder = FillResponse.Builder()
        var added = 0
        for (entry in matches.take(6)) {
            val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_2).apply {
                setTextViewText(android.R.id.text1, "${entry.title} (Olvie Vault)")
                setTextViewText(android.R.id.text2, entry.username.ifBlank { entry.domain })
            }
            @Suppress("DEPRECATION")
            val dsBuilder = Dataset.Builder()
            var hasField = false
            if (form.usernameId != null && entry.username.isNotBlank()) {
                @Suppress("DEPRECATION")
                dsBuilder.setValue(form.usernameId, AutofillValue.forText(entry.username), presentation)
                hasField = true
            }
            if (form.passwordId != null && entry.password.isNotBlank()) {
                @Suppress("DEPRECATION")
                dsBuilder.setValue(form.passwordId, AutofillValue.forText(entry.password), presentation)
                hasField = true
            }
            if (hasField) {
                responseBuilder.addDataset(dsBuilder.build())
                added++
            }
        }

        val saveIds = listOfNotNull(form.usernameId, form.passwordId).toTypedArray()
        if (saveIds.isNotEmpty()) {
            val saveType = when {
                form.usernameId != null && form.passwordId != null -> SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                form.passwordId != null -> SaveInfo.SAVE_DATA_TYPE_PASSWORD
                else -> SaveInfo.SAVE_DATA_TYPE_USERNAME
            }
            responseBuilder.setSaveInfo(SaveInfo.Builder(saveType, saveIds).build())
        }

        callback.onSuccess(if (added > 0) responseBuilder.build() else null)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }
        var domain = ""
        var username = ""
        var password = ""
        val pkg = structure.activityComponent?.packageName.orEmpty()

        fun walk(node: AssistStructure.ViewNode?) {
            if (node == null) return
            if (domain.isBlank() && !node.webDomain.isNullOrBlank()) {
                domain = node.webDomain.orEmpty()
            }
            val hints = node.autofillHints?.map { it.lowercase() }.orEmpty()
            val idEntry = node.idEntry?.lowercase().orEmpty()
            val textVal = node.autofillValue?.takeIf { it.isText }?.textValue?.toString().orEmpty()
            if (textVal.isNotBlank()) {
                if (hints.any { it.contains("password") } || idEntry.contains("pass")) {
                    password = textVal
                } else if (hints.any { it.contains("user") || it.contains("email") } || idEntry.contains("email") || idEntry.contains("user")) {
                    username = textVal
                }
            }
            for (i in 0 until node.childCount) walk(node.getChildAt(i))
        }

        for (w in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(w).rootViewNode)
        }

        if (username.isNotBlank() && password.isNotBlank()) {
            val resolvedDomain = PasskeyVaultHelper.extractDomain(domain.ifBlank { pkg })
            EmmaPasskeyVault(applicationContext).upsertPassword(
                VaultPasswordEntry(
                    title = resolvedDomain.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { "Saved Login" },
                    url = if (domain.isNotBlank()) "https://$domain" else "",
                    domain = resolvedDomain,
                    username = username,
                    password = password,
                    source = "emma"
                )
            )
        }
        callback.onSuccess()
    }

    private fun parseStructure(structure: AssistStructure): ParsedForm {
        var webDomain = ""
        var usernameId: AutofillId? = null
        var passwordId: AutofillId? = null
        val pkg = structure.activityComponent?.packageName.orEmpty()

        fun walk(node: AssistStructure.ViewNode?) {
            if (node == null) return
            if (webDomain.isBlank() && !node.webDomain.isNullOrBlank()) {
                webDomain = node.webDomain.orEmpty()
            }
            val afId = node.autofillId
            if (afId != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
                val hints = node.autofillHints?.map { it.lowercase() }.orEmpty()
                val idEntry = node.idEntry?.lowercase().orEmpty()
                val hint = node.hint?.lowercase().orEmpty()
                val inputType = node.inputType
                val isPassInput = (inputType and 0x80) != 0 || (inputType and 0xE0) == 0x80
                when {
                    passwordId == null && (isPassInput || hints.any { it.contains("password") } || idEntry.contains("pass") || hint.contains("password")) -> {
                        passwordId = afId
                    }
                    usernameId == null && (hints.any { it.contains("user") || it.contains("email") || it.contains("login") } ||
                        idEntry.contains("email") || idEntry.contains("user") || hint.contains("email") || hint.contains("username")) -> {
                        usernameId = afId
                    }
                }
            }
            for (i in 0 until node.childCount) walk(node.getChildAt(i))
        }

        for (w in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(w).rootViewNode)
        }
        return ParsedForm(
            domainOrPkg = webDomain.ifBlank { pkg },
            usernameId = usernameId,
            passwordId = passwordId
        )
    }
}
