package app.fjj.stun.util

import android.content.Context
import android.os.Build
import android.os.UserManager

/**
 * WorkManager persists its database in credential-encrypted storage and cannot
 * be initialized during Direct Boot. Treat pre-N devices as already unlocked;
 * on N+ require the system user-unlocked state before touching WorkManager.
 */
object UserUnlockState {
    fun isUserUnlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        return userManager?.isUserUnlocked == true
    }
}
