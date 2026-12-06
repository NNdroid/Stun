package app.fjj.stun.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState

internal object StunWearComplicationStatus {
    fun shortText(state: VpnState): String = when (state) {
        VpnState.CONNECTED -> "ON"
        VpnState.CONNECTING, VpnState.RECONNECTING -> "WAIT"
        VpnState.ERROR -> "ERR"
        VpnState.DISCONNECTED -> "OFF"
    }
}

class StunWearComplicationDataSourceService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData {
        if (request.complicationType != ComplicationType.SHORT_TEXT) {
            return NoDataComplicationData()
        }
        val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        return buildData(
            shortText = StunWearComplicationStatus.shortText(state),
            description = descriptionFor(state)
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        if (type != ComplicationType.SHORT_TEXT) return null
        return buildData(
            shortText = StunWearComplicationStatus.shortText(VpnState.DISCONNECTED),
            description = getString(CoreR.string.wear_tile_disconnected)
        )
    }

    private fun buildData(shortText: String, description: String): ShortTextComplicationData {
        val text = PlainComplicationText.Builder(shortText).build()
        val contentDescription = PlainComplicationText.Builder(description).build()
        val openAppIntent = Intent(this, WearMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val tapAction = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return ShortTextComplicationData.Builder(text, contentDescription)
            .setTitle(PlainComplicationText.Builder(getString(CoreR.string.wear_app_name)).build())
            .setTapAction(tapAction)
            .build()
    }

    private fun descriptionFor(state: VpnState): String = when (state) {
        VpnState.CONNECTED -> getString(CoreR.string.wear_tile_connected)
        VpnState.CONNECTING, VpnState.RECONNECTING -> getString(CoreR.string.main_connecting)
        VpnState.ERROR -> getString(CoreR.string.error_unknown)
        VpnState.DISCONNECTED -> getString(CoreR.string.wear_tile_disconnected)
    }

    companion object {
        /** Called on VPN state transitions; updates only active watch-face slots using this source. */
        fun requestUpdate(context: android.content.Context) {
            runCatching {
                ComplicationDataSourceUpdateRequester.create(
                    context.applicationContext,
                    ComponentName(context, StunWearComplicationDataSourceService::class.java)
                ).requestUpdateAll()
            }
        }
    }
}
