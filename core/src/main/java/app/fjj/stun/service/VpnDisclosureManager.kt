package app.fjj.stun.service

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import app.fjj.stun.core.R
import app.fjj.stun.repo.SettingsManager

/**
 * One-time, versioned prominent disclosure shown before Stun requests Android VpnService access.
 *
 * Bump DISCLOSURE_VERSION whenever the VPN data types, purpose, or sharing practices change.
 */
object VpnDisclosureManager {
    private const val PREFERENCES = "stun_vpn_disclosure"
    private const val ACCEPTED_VERSION = "accepted_version"
    private const val DISCLOSURE_VERSION = 2

    fun hasAccepted(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(ACCEPTED_VERSION, 0) >= DISCLOSURE_VERSION

    /** Whether the current service mode needs the affirmative Android VPN data disclosure. */
    fun requiresAcceptance(context: Context): Boolean =
        SettingsManager.getServiceMode(context) != SettingsManager.SERVICE_MODE_TPROXY &&
            !hasAccepted(context)

    /**
     * Persist consent synchronously before allowing the VPN start callback to run.
     * A failed write is fail-closed: callers must not continue into VPN startup.
     */
    internal fun accept(context: Context) {
        val persisted = context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putInt(ACCEPTED_VERSION, DISCLOSURE_VERSION)
            .putLong("accepted_at", System.currentTimeMillis())
            .commit()
        check(persisted) { "Unable to persist VPN disclosure acceptance" }
    }

    /**
     * Shows a separate disclosure before the Android system VPN permission dialog.
     * Declining leaves VPN disconnected; the disclosure is shown again on the next attempt.
     */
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
            .setTitle(R.string.vpn_disclosure_title)
            .setMessage(R.string.vpn_disclosure_message)
            .setPositiveButton(R.string.vpn_disclosure_accept) { _, _ ->
                accept(activity)
                onAccepted()
            }
            .setNegativeButton(R.string.vpn_disclosure_decline) { _, _ ->
                onDeclined()
            }
            .setCancelable(false)
            .show()
    }
}
