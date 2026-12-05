package app.fjj.stun.util

/**
 * Implemented by the Application to defer all credential-encrypted startup
 * work until ACTION_USER_UNLOCKED.
 */
interface UserUnlockAwareApplication {
    fun onUserUnlocked()
}
