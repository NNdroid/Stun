package app.fjj.stun.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Receives PackageInstaller session status. Android's own confirmation activity is launched
 * only for STATUS_PENDING_USER_ACTION. Each callback is associated with its session ID so
 * delayed callbacks from an older session cannot overwrite a newer session's result.
 */
class UpdateInstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateInstaller.ACTION_INSTALL_STATUS) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        val sessionId = intent.getIntExtra(UpdateInstaller.EXTRA_SESSION_ID, INVALID_SESSION_ID)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Validate the system-provided confirmation intent before claiming the one-shot
            // launch. A malformed callback must not consume the retry opportunity.
            val confirmation = if (android.os.Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            } ?: return
            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (sessionId != INVALID_SESSION_ID && !markUserActionRequired(context, sessionId)) return
            try {
                context.startActivity(confirmation)
            } catch (error: RuntimeException) {
                // A failed launch must be retryable if PackageInstaller redelivers the callback.
                if (sessionId != INVALID_SESSION_ID) {
                    markUserActionLaunchFailed(context, sessionId)
                }
                android.util.Log.w(TAG, "Unable to launch PackageInstaller confirmation", error)
            }
            return
        }

        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val editor = preferences.edit()
        if (sessionId != INVALID_SESSION_ID) {
            val stateKey = sessionStateKey(sessionId)
            val existingState = preferences.getString(stateKey, null)
            // Terminal callbacks are idempotent. A duplicate or late callback must not
            // replace the first terminal result for this exact PackageInstaller session.
            if (existingState == STATE_SUCCESS || existingState == STATE_FAILURE) return
            editor.putString(stateKey, if (status == PackageInstaller.STATUS_SUCCESS) STATE_SUCCESS else STATE_FAILURE)
                .putLong(sessionUpdatedKey(sessionId), System.currentTimeMillis())
        }

        // Preserve the single-result UI contract, but only let the most recently initiated
        // session publish to it. Older sessions may finish later without stealing the UI notice.
        val latestSession = preferences.getInt(KEY_LATEST_SESSION_ID, INVALID_SESSION_ID)
        if (sessionId == INVALID_SESSION_ID || sessionId == latestSession) {
            editor.putInt(KEY_STATUS, status)
                .putString(KEY_MESSAGE, message)
                .putLong(KEY_RECORDED_AT, System.currentTimeMillis())
        }
        editor.commit()
    }

    companion object {
        private const val TAG = "UpdateInstallStatus"
        private const val PREFERENCES = "stun_update_install_result"
        private const val KEY_STATUS = "status"
        private const val KEY_MESSAGE = "message"
        private const val KEY_RECORDED_AT = "recorded_at"
        private const val KEY_LATEST_SESSION_ID = "latest_session_id"
        private const val MAX_RESULT_AGE_MS = 24L * 60L * 60L * 1000L
        private const val INVALID_SESSION_ID = -1

        private const val STATE_PREPARED = "prepared"
        private const val STATE_COMMIT_REQUESTED = "commit_requested"
        private const val STATE_COMMIT_RETURNED = "commit_returned"
        private const val STATE_USER_ACTION = "user_action_required"
        private const val STATE_SUCCESS = "success"
        private const val STATE_FAILURE = "failure"

        private fun sessionStateKey(sessionId: Int) = "session_${sessionId}_state"
        private fun sessionUpdatedKey(sessionId: Int) = "session_${sessionId}_updated_at"

        private fun preferences(context: Context) =
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        /** Durably registers the session before any operation that can cross commit(). */
        fun recordSession(context: Context, sessionId: Int) {
            val prefs = preferences(context)
            pruneExpiredSessions(prefs)
            prefs.edit()
                .putString(sessionStateKey(sessionId), STATE_PREPARED)
                .putLong(sessionUpdatedKey(sessionId), System.currentTimeMillis())
                .putInt(KEY_LATEST_SESSION_ID, sessionId)
                .commit()
        }

        private fun pruneExpiredSessions(prefs: android.content.SharedPreferences) {
            val now = System.currentTimeMillis()
            val editor = prefs.edit()
            var changed = false
            prefs.all.keys
                .filter { it.startsWith("session_") && it.endsWith("_updated_at") }
                .forEach { updatedKey ->
                    val sessionId = updatedKey.removePrefix("session_")
                        .removeSuffix("_updated_at").toIntOrNull() ?: return@forEach
                    val updatedAt = prefs.getLong(updatedKey, 0L)
                    if (updatedAt <= 0L || now - updatedAt !in 0L..MAX_RESULT_AGE_MS) {
                        editor.remove(updatedKey)
                        editor.remove(sessionStateKey(sessionId))
                        if (prefs.getInt(KEY_LATEST_SESSION_ID, INVALID_SESSION_ID) == sessionId) {
                            editor.remove(KEY_LATEST_SESSION_ID)
                        }
                        changed = true
                    }
                }
            if (changed) editor.commit()
        }

        fun markCommitRequested(context: Context, sessionId: Int) {
            updateSessionState(context, sessionId, STATE_COMMIT_REQUESTED)
        }

        fun markCommitReturned(context: Context, sessionId: Int) {
            updateSessionState(context, sessionId, STATE_COMMIT_RETURNED)
        }

        @Synchronized
        fun markUserActionRequired(context: Context, sessionId: Int): Boolean {
            val current = preferences(context).getString(sessionStateKey(sessionId), null)
            if (current == STATE_SUCCESS || current == STATE_FAILURE || current == STATE_USER_ACTION) {
                return false
            }
            updateSessionState(context, sessionId, STATE_USER_ACTION)
            return true
        }

        @Synchronized
        fun markUserActionLaunchFailed(context: Context, sessionId: Int) {
            val prefs = preferences(context)
            if (prefs.getString(sessionStateKey(sessionId), null) != STATE_USER_ACTION) return
            // updateSessionState intentionally blocks COMMIT_RETURNED after user action;
            // this is the one explicit rollback path for a failed UI handoff.
            prefs.edit()
                .putString(sessionStateKey(sessionId), STATE_COMMIT_RETURNED)
                .putLong(sessionUpdatedKey(sessionId), System.currentTimeMillis())
                .commit()
        }

        fun markSessionFailed(context: Context, sessionId: Int) {
            val prefs = preferences(context)
            val current = prefs.getString(sessionStateKey(sessionId), null)
            if (current == STATE_SUCCESS || current == STATE_FAILURE) return
            updateSessionState(context, sessionId, STATE_FAILURE)
        }

        private fun updateSessionState(context: Context, sessionId: Int, state: String) {
            val prefs = preferences(context)
            val current = prefs.getString(sessionStateKey(sessionId), null)
            // A callback may arrive before commit() returns to the worker thread. Never let
            // the worker's later bookkeeping move an already-terminal session backwards.
            if (current == STATE_SUCCESS || current == STATE_FAILURE) return
            if (current == STATE_USER_ACTION && state == STATE_COMMIT_RETURNED) return
            prefs.edit()
                .putString(sessionStateKey(sessionId), state)
                .putLong(sessionUpdatedKey(sessionId), System.currentTimeMillis())
                .commit()
        }

        /**
         * True when the latest installer session crossed or may have crossed the commit
         * boundary and has not delivered a terminal callback. Used when WorkManager reports
         * CANCELLED: cancellation alone is not evidence that package installation failed.
         */
        fun pendingSessionId(context: Context): Int? {
            val prefs = preferences(context)
            val sessionId = prefs.getInt(KEY_LATEST_SESSION_ID, INVALID_SESSION_ID)
            if (sessionId == INVALID_SESSION_ID) return null
            val updatedAt = prefs.getLong(sessionUpdatedKey(sessionId), 0L)
            val age = System.currentTimeMillis() - updatedAt
            if (updatedAt <= 0L || age !in 0L..MAX_RESULT_AGE_MS) {
                prefs.edit()
                    .remove(sessionStateKey(sessionId))
                    .remove(sessionUpdatedKey(sessionId))
                    .remove(KEY_LATEST_SESSION_ID)
                    .commit()
                return null
            }
            return when (prefs.getString(sessionStateKey(sessionId), null)) {
                STATE_COMMIT_REQUESTED, STATE_COMMIT_RETURNED, STATE_USER_ACTION -> sessionId
                else -> null
            }
        }

        fun hasPendingSession(context: Context): Boolean = pendingSessionId(context) != null

        data class InstallResult(val status: Int, val message: String)

        /** Returns and clears the last terminal result, if any. */
        fun consumePendingResult(context: Context): InstallResult? {
            val preferences = preferences(context)
            if (!preferences.contains(KEY_STATUS)) return null
            val recordedAt = preferences.getLong(KEY_RECORDED_AT, 0L)
            val ageMs = System.currentTimeMillis() - recordedAt
            if (recordedAt <= 0L || ageMs !in 0L..MAX_RESULT_AGE_MS) {
                preferences.edit()
                    .remove(KEY_STATUS)
                    .remove(KEY_MESSAGE)
                    .remove(KEY_RECORDED_AT)
                    .commit()
                return null
            }
            val result = InstallResult(
                status = preferences.getInt(KEY_STATUS, PackageInstaller.STATUS_FAILURE),
                message = preferences.getString(KEY_MESSAGE, "").orEmpty(),
            )
            preferences.edit()
                .remove(KEY_STATUS)
                .remove(KEY_MESSAGE)
                .remove(KEY_RECORDED_AT)
                .commit()
            return result
        }
    }
}
