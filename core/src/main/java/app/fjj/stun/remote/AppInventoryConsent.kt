package app.fjj.stun.remote

import android.content.Context

/**
 * Shared consent gate for every surface that can enumerate installed applications.
 *
 * The app UI owns the affirmative disclosure; core endpoints only read this versioned state
 * and must refuse to return the inventory until the user has accepted it.
 */
object AppInventoryConsent {
    private const val PREFERENCES = "stun_app_inventory_disclosure"
    private const val ACCEPTED_VERSION = "accepted_version"
    const val CURRENT_VERSION = 3

    fun hasAccepted(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(ACCEPTED_VERSION, 0) >= CURRENT_VERSION

    /**
     * Persist acceptance before the caller continues into app-inventory access.
     * A failed write must fail closed rather than briefly exposing inventory.
     */
    fun accept(context: Context) {
        val persisted = context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putInt(ACCEPTED_VERSION, CURRENT_VERSION)
            .putLong("accepted_at", System.currentTimeMillis())
            .commit()
        check(persisted) { "Unable to persist app-inventory disclosure acceptance" }
    }

    /** Revoke access on every surface, including the native app and remote clients. */
    fun revoke(context: Context) {
        val persisted = context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(ACCEPTED_VERSION)
            .remove("accepted_at")
            .commit()
        check(persisted) { "Unable to persist app-inventory disclosure revocation" }
    }
}
