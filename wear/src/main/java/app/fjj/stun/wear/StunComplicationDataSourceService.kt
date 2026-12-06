package app.fjj.stun.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState

/**
 * A low-frequency, glanceable VPN status provider for arbitrary Wear OS watch faces.
 *
 * The complication is read-only: tapping it opens the app. Starting/stopping VPN still goes
 * through WearMainActivity's normal consent and notification permission flow.
 */
class StunComplicationDataSourceService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        return buildStatusData()
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        if (type != ComplicationType.SHORT_TEXT) return null
        return buildStatusData(preview = true)
    }

    private fun buildStatusData(preview: Boolean = false): ShortTextComplicationData {
        val state = if (preview) VpnState.CONNECTED
            else StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        val (shortLabel, description) = when (state) {
            VpnState.CONNECTED -> getString(CoreR.string.wear_complication_on) to
                getString(CoreR.string.main_connected)
            VpnState.CONNECTING, VpnState.RECONNECTING -> getString(CoreR.string.wear_complication_wait) to
                getString(CoreR.string.main_connecting)
            VpnState.ERROR -> getString(CoreR.string.wear_complication_error) to
                getString(CoreR.string.main_disconnected)
            else -> getString(CoreR.string.wear_complication_off) to
                getString(CoreR.string.main_disconnected)
        }
        val launchIntent = Intent(this, WearMainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val tapAction = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = PlainComplicationText.Builder(shortLabel).build()
        return ShortTextComplicationData.Builder(
            text,
            PlainComplicationText.Builder(description).build()
        )
            .setTitle(PlainComplicationText.Builder(getString(CoreR.string.app_name)).build())
            .setMonochromaticImage(
                MonochromaticImage.Builder(
                    Icon.createWithResource(this, R.drawable.ic_complication_stun)
                ).build()
            )
            .setTapAction(tapAction)
            .build()
    }

    companion object {
        /** Push a state change to active watch-face slots without polling faster than needed. */
        fun requestUpdate(context: Context) {
            runCatching {
                ComplicationDataSourceUpdateRequester.create(
                    context.applicationContext,
                    ComponentName(context, StunComplicationDataSourceService::class.java)
                ).requestUpdateAll()
            }
        }
    }
}
