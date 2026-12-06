package app.fjj.stun.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.SystemClock
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import java.util.concurrent.atomic.AtomicLong

/**
 * A low-frequency, glanceable VPN status provider for arbitrary Wear OS watch faces.
 *
 * The complication is read-only: tapping it opens the app. Starting/stopping VPN still goes
 * through WearMainActivity's normal consent and notification permission flow.
 */
class StunComplicationDataSourceService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (!WearDeviceRuntime.supports(DeviceOperation.UPDATE_COMPLICATION)) return null
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        return buildStatusData()
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        if (!WearDeviceRuntime.supports(DeviceOperation.UPDATE_COMPLICATION)) return null
        if (type != ComplicationType.SHORT_TEXT) return null
        return buildStatusData(preview = true)
    }

    private fun buildStatusData(preview: Boolean = false): ShortTextComplicationData {
        val state = if (preview) VpnState.CONNECTED
            else StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        val (shortLabelRes, descriptionRes) = complicationTextResources(state)
        val shortLabel = getString(shortLabelRes)
        val description = getString(descriptionRes)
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
        private const val MIN_PUSH_INTERVAL_MS = 5 * 60 * 1000L
        private val lastPushAt = AtomicLong(0L)

        /**
         * Push only when the five-minute battery budget allows it. The system's own
         * UPDATE_PERIOD_SECONDS remains the fallback when transitions happen more frequently.
         */
        fun requestUpdate(context: Context) {
            val now = SystemClock.elapsedRealtime()
            while (true) {
                val previous = lastPushAt.get()
                if (previous != 0L && now - previous < MIN_PUSH_INTERVAL_MS) return
                if (lastPushAt.compareAndSet(previous, now)) break
            }
            runCatching {
                ComplicationDataSourceUpdateRequester.create(
                    context.applicationContext,
                    ComponentName(context, StunComplicationDataSourceService::class.java)
                ).requestUpdateAll()
            }
        }
    }
}


/** Keep complication labels semantic and independently testable without an Android runtime. */
internal fun complicationTextResources(state: VpnState): Pair<Int, Int> = when (state) {
    VpnState.CONNECTED -> CoreR.string.wear_complication_on to CoreR.string.main_connected
    VpnState.CONNECTING, VpnState.RECONNECTING ->
        CoreR.string.wear_complication_wait to CoreR.string.main_connecting
    VpnState.ERROR -> CoreR.string.wear_complication_error to CoreR.string.error_unknown
    VpnState.DISCONNECTED ->
        CoreR.string.wear_complication_off to CoreR.string.main_disconnected
}
