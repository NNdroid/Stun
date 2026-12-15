package app.fjj.stun.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class UpdateInstallStatusReceiverTest {
    private fun context() = RuntimeEnvironment.getApplication().also {
        it.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun committedSessionRemainsPendingUntilTerminalCallback() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 101)
        UpdateInstallStatusReceiver.markCommitRequested(context, 101)
        assertTrue(UpdateInstallStatusReceiver.hasPendingSession(context))

        UpdateInstallStatusReceiver.markCommitReturned(context, 101)
        assertTrue(UpdateInstallStatusReceiver.hasPendingSession(context))

        assertTrue(UpdateInstallStatusReceiver.markUserActionRequired(context, 101))
        assertFalse(UpdateInstallStatusReceiver.markUserActionRequired(context, 101))
        assertTrue(UpdateInstallStatusReceiver.hasPendingSession(context))

        UpdateInstallStatusReceiver.markSessionFailed(context, 101)
        assertFalse(UpdateInstallStatusReceiver.hasPendingSession(context))
    }

    @Test
    fun missingConfirmationIntentDoesNotConsumeUserActionRetry() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 151)
        UpdateInstallStatusReceiver.markCommitRequested(context, 151)

        UpdateInstallStatusReceiver().onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 151),
        )

        // Missing EXTRA_INTENT must leave the session eligible for a later valid callback.
        assertTrue(UpdateInstallStatusReceiver.markUserActionRequired(context, 151))
        UpdateInstallStatusReceiver.markUserActionLaunchFailed(context, 151)
        assertTrue(UpdateInstallStatusReceiver.markUserActionRequired(context, 151))
        assertFalse(UpdateInstallStatusReceiver.markUserActionRequired(context, 151))
    }

    @Test
    fun terminalCallbackIsSessionScopedAndDuplicateSafe() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 201)
        UpdateInstallStatusReceiver.recordSession(context, 202)

        val receiver = UpdateInstallStatusReceiver()
        receiver.onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 201)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS),
        )
        // A delayed result for an older session must not become the current UI result.
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))

        receiver.onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 202)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS),
        )
        assertEquals(
            PackageInstaller.STATUS_SUCCESS,
            UpdateInstallStatusReceiver.consumePendingResult(context)?.status,
        )

        // A duplicate failure callback cannot overwrite the first terminal success.
        receiver.onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 202)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
        )
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))
    }

 
    @Test
    fun reconciliationKeepsSessionsStillOwnedByPackageInstallerPending() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 301, 42L)
        UpdateInstallStatusReceiver.markCommitRequested(context, 301)

        UpdateInstallStatusReceiver.reconcileSessions(context, setOf(301), 41L)

        assertEquals(301, UpdateInstallStatusReceiver.pendingSessionId(context))
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))
    }

    @Test
    fun reconciliationRecoversSuccessOnlyWhenTargetVersionIsInstalled() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 302, 42L)
        UpdateInstallStatusReceiver.markCommitRequested(context, 302)

        UpdateInstallStatusReceiver.reconcileSessions(context, emptySet(), 42L)

        assertFalse(UpdateInstallStatusReceiver.hasPendingSession(context))
        assertEquals(
            PackageInstaller.STATUS_SUCCESS,
            UpdateInstallStatusReceiver.consumePendingResult(context)?.status,
        )
    }

    @Test
    fun reconciliationDoesNotReportSuccessWhenTargetVersionIsNotInstalled() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 303, 42L)
        UpdateInstallStatusReceiver.markCommitRequested(context, 303)

        UpdateInstallStatusReceiver.reconcileSessions(context, emptySet(), 41L)

        assertFalse(UpdateInstallStatusReceiver.hasPendingSession(context))
        assertNull("Unknown outcome must not be reported as success", UpdateInstallStatusReceiver.consumePendingResult(context))
    }

    @Test
    fun reconciliationTreatsLegacyRecordsWithoutTargetVersionAsUnknown() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 304)
        UpdateInstallStatusReceiver.markCommitReturned(context, 304)

        UpdateInstallStatusReceiver.reconcileSessions(context, emptySet(), 999L)

        assertFalse(UpdateInstallStatusReceiver.hasPendingSession(context))
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))
    }


    @Test
    fun lateTerminalCallbackResolvesPreviouslyUnknownSession() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 305, 42L)
        UpdateInstallStatusReceiver.markCommitReturned(context, 305)
        UpdateInstallStatusReceiver.reconcileSessions(context, emptySet(), 41L)

        UpdateInstallStatusReceiver().onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 305)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS),
        )

        assertEquals(
            PackageInstaller.STATUS_SUCCESS,
            UpdateInstallStatusReceiver.consumePendingResult(context)?.status,
        )
    }

    @Test
    fun reRecordingSessionWithoutTargetVersionClearsPreviousExpectedVersion() {
        val context = context()
        UpdateInstallStatusReceiver.recordSession(context, 306, 42L)
        UpdateInstallStatusReceiver.recordSession(context, 306)
        UpdateInstallStatusReceiver.markCommitReturned(context, 306)

        UpdateInstallStatusReceiver.reconcileSessions(context, emptySet(), 999L)

        assertFalse(UpdateInstallStatusReceiver.hasPendingSession(context))
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))
    }

    companion object {
        private const val PREFERENCES = "stun_update_install_result"
    }
}
