package app.fjj.stun.wear

import android.content.ComponentName
import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Builds the tile layout from explicit inputs. Top level on purpose: the live service and the
 * Android Studio tile preview must render the exact same layout - a preview that duplicates the
 * layout code would silently drift from what ships.
 */
internal fun buildStunTile(
    statusText: String,
    statusColor: Int,
    packageName: String,
    toggleText: String = "Open",
): TileBuilders.Tile {
    // 1. Large prominent icon (52dp x 52dp)
    val iconElement = LayoutElementBuilders.Image.Builder()
        .setResourceId(StunTileResources.ICON_ID)
        .setWidth(dp(52f))
        .setHeight(dp(52f))
        .build()

    // 2. Status Label with bold typography
    val textElement = LayoutElementBuilders.Text.Builder()
        .setText(statusText)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(sp(14f))
                .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                .setColor(argb(statusColor))
                .build()
        )
        .build()

    // 3. Spacing
    val spacer = LayoutElementBuilders.Spacer.Builder()
        .setHeight(dp(8f))
        .build()

    // The status area opens the full app.
    val activityComponent = ComponentName(
        packageName,
        "app.fjj.stun.wear.WearMainActivity"
    )
    val launchAction = ActionBuilders.launchAction(activityComponent)
    val openModifier = ModifiersBuilders.Modifiers.Builder()
        .setClickable(
            ModifiersBuilders.Clickable.Builder()
                .setOnClick(launchAction)
                .setId("action_open_app")
                .build()
        )
        .build()

    // The lower action opens the app with an explicit toggle request. WearMainActivity
    // reuses the normal VPN consent and notification permission flow before starting a service.
    val toggleAction = ActionBuilders.launchAction(
        activityComponent,
        mapOf(
            WearMainActivity.EXTRA_TILE_ACTION to
                ActionBuilders.stringExtra(WearMainActivity.ACTION_TOGGLE_VPN)
        )
    )
    val toggleModifier = ModifiersBuilders.Modifiers.Builder()
        .setClickable(
            ModifiersBuilders.Clickable.Builder()
                .setOnClick(toggleAction)
                .setId("action_toggle_vpn")
                .build()
        )
        .build()

    val statusRow = LayoutElementBuilders.Row.Builder()
        .setModifiers(openModifier)
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .addContent(iconElement)
        .addContent(
            LayoutElementBuilders.Spacer.Builder()
                .setWidth(dp(8f))
                .build()
        )
        .addContent(textElement)
        .build()

    val toggleTextElement = LayoutElementBuilders.Text.Builder()
        .setText(toggleText)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(sp(13f))
                .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                .setColor(argb(statusColor))
                .build()
        )
        .build()
    val toggleButton = LayoutElementBuilders.Box.Builder()
        .setModifiers(toggleModifier)
        .setWidth(dp(120f))
        .setHeight(dp(48f))
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .addContent(toggleTextElement)
        .build()

    val column = LayoutElementBuilders.Column.Builder()
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .addContent(statusRow)
        .addContent(spacer)
        .addContent(toggleButton)
        .build()

    val layout = LayoutElementBuilders.Layout.Builder()
        .setRoot(column)
        .build()

    val timelineEntry = TimelineBuilders.TimelineEntry.Builder()
        .setLayout(layout)
        .build()

    val timeline = TimelineBuilders.Timeline.Builder()
        .addTimelineEntry(timelineEntry)
        .build()

    return TileBuilders.Tile.Builder()
        .setResourcesVersion(StunTileResources.VERSION)
        .setFreshnessIntervalMillis(30_000L)
        .setTileTimeline(timeline)
        .build()
}

/** Resource mapping shared by the live service and the preview. */
internal fun buildStunTileResources(): ResourceBuilders.Resources {
    val imageResource = ResourceBuilders.ImageResource.Builder()
        .setAndroidResourceByResId(
            ResourceBuilders.AndroidImageResourceByResId.Builder()
                .setResourceId(CoreR.drawable.ic_fox_logo)
                .build()
        )
        .build()

    return ResourceBuilders.Resources.Builder()
        .setVersion(StunTileResources.VERSION)
        .addIdToImageMapping(StunTileResources.ICON_ID, imageResource)
        .build()
}

internal object StunTileResources {
    const val VERSION = "3"
    const val ICON_ID = "stun_wear_tile_icon"

    const val CONNECTED_COLOR = 0xFF10B981.toInt()
    const val CONNECTING_COLOR = 0xFFF59E0B.toInt()
    // 断开=红，与应用内状态点同一语义（原来是蓝色，和应用内红点互相矛盾）
    const val DISCONNECTED_COLOR = 0xFFF44336.toInt()
}

internal fun wearTileStatusResource(state: VpnState): Int = when (state) {
    VpnState.CONNECTED -> CoreR.string.wear_tile_connected
    VpnState.CONNECTING, VpnState.RECONNECTING -> CoreR.string.main_connecting
    VpnState.ERROR -> CoreR.string.wear_tile_error
    VpnState.DISCONNECTED -> CoreR.string.wear_tile_disconnected
}

internal fun wearTileToggleResource(state: VpnState): Int = when (state) {
    VpnState.CONNECTED -> CoreR.string.car_power_button_disconnect
    // The same action cancels a pending connection through the existing stop path.
    VpnState.CONNECTING, VpnState.RECONNECTING -> CoreR.string.cancel
    VpnState.ERROR, VpnState.DISCONNECTED -> CoreR.string.car_power_button_connect
}

class StunWearTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        val statusText = getString(wearTileStatusResource(state))
        val statusColor = when (state) {
            VpnState.CONNECTED -> StunTileResources.CONNECTED_COLOR
            VpnState.CONNECTING, VpnState.RECONNECTING -> StunTileResources.CONNECTING_COLOR
            VpnState.ERROR, VpnState.DISCONNECTED -> StunTileResources.DISCONNECTED_COLOR
        }
        val toggleText = getString(wearTileToggleResource(state))

        return Futures.immediateFuture(buildStunTile(statusText, statusColor, packageName, toggleText))
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(buildStunTileResources())

    companion object {

        /**
         * VPN 状态变化后主动请求系统刷新 Tile。默认 30s freshness 意味着手机/手表上
         * 连接后表盘最长 30s 还显示旧状态，所以观察者里每个状态变化都推一次。
         */
        fun requestTileUpdate(context: Context) {
            if (!WearDeviceRuntime.supports(DeviceOperation.USE_TILE)) return
            runCatching {
                TileService.getUpdater(context).requestUpdate(StunWearTileService::class.java)
            }
        }
    }
}
