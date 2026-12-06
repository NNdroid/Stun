package app.fjj.stun.ui

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AlertDialog
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.remote.AppInventoryConsent

/**
 * Versioned prominent disclosure shown before reading the installed-app inventory or UsageStats.
 * Core WebUI/MCP endpoints share the same consent gate before returning an app inventory.
 */
internal object AppInventoryDisclosureManager {
    fun hasAccepted(context: Context): Boolean = AppInventoryConsent.hasAccepted(context)

    internal fun accept(context: Context) = AppInventoryConsent.accept(context)

    fun showIfRequired(
        activity: Activity,
        onAccepted: () -> Unit,
        onDeclined: () -> Unit = {}
    ) {
        if (hasAccepted(activity)) {
            onAccepted()
            return
        }

        AlertDialog.Builder(activity)
            .setTitle(CoreR.string.app_inventory_disclosure_title)
            .setMessage(CoreR.string.app_inventory_disclosure_message)
            .setPositiveButton(CoreR.string.app_inventory_disclosure_accept) { _, _ ->
                accept(activity)
                onAccepted()
            }
            .setNegativeButton(CoreR.string.app_inventory_disclosure_decline) { _, _ ->
                onDeclined()
            }
            .setCancelable(false)
            .show()
    }
}
