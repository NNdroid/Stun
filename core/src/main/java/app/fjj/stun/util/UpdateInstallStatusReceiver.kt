package app.fjj.stun.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Receives PackageInstaller session status. Android's own confirmation activity is launched
 * only for STATUS_PENDING_USER_ACTION; all terminal outcomes are rebroadcast internally.
 */
class UpdateInstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateInstaller.ACTION_INSTALL_STATUS) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = if (android.os.Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            } ?: return
            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(confirmation)
            return
        }

        context.sendBroadcast(
            Intent(ACTION_INSTALL_RESULT)
                .setPackage(context.packageName)
                .putExtra(UpdateInstaller.EXTRA_STATUS, status)
                .putExtra(
                    UpdateInstaller.EXTRA_STATUS_MESSAGE,
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty(),
                ),
        )
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "app.fjj.stun.action.UPDATE_INSTALL_RESULT"
    }
}
