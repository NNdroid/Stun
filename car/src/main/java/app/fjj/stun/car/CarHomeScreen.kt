package app.fjj.stun.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.connection.CarConnection
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.remote.DiscoverySession
import app.fjj.stun.remote.RemoteDeviceInfo
import app.fjj.stun.remote.RemoteSyncManager
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android Auto is an IoT remote-control surface: it controls another Stun endpoint on the LAN.
 * The local VPN remains managed by the phone app; AAOS local VPN controls live in CarMainActivity.
 */
class CarHomeScreen(carContext: CarContext) : Screen(carContext) {

    private var connectionType = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    private var remoteDevices: List<RemoteDeviceInfo> = emptyList()
    private var discoverySession: DiscoverySession? = null

    init {
        CarConnection(carContext).type.observe(this) { type ->
            connectionType = type
            if (type == CarConnection.CONNECTION_TYPE_PROJECTION &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) {
                startDiscovery()
            } else {
                stopDiscovery()
            }
            invalidate()
        }

        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (connectionType == CarConnection.CONNECTION_TYPE_PROJECTION) startDiscovery()
                }
                Lifecycle.Event.ON_STOP -> stopDiscovery()
                Lifecycle.Event.ON_DESTROY -> stopDiscovery()
                else -> Unit
            }
        })
    }

    override fun onGetTemplate(): Template {
        return when (connectionType) {
            CarConnection.CONNECTION_TYPE_NATIVE -> buildNativeHostHint()
            CarConnection.CONNECTION_TYPE_PROJECTION -> buildProjectionDeviceList()
            else -> buildProjectionRequiredHint()
        }
    }

    private fun buildNativeHostHint(): Template {
        val list = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(CoreR.string.car_auto_native_hint))
                    .build()
            )
            .build()
        return ListTemplate.Builder()
            .setTitle(carContext.getString(CoreR.string.car_app_name))
            .setSingleList(list)
            .build()
    }

    private fun buildProjectionRequiredHint(): Template {
        val list = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(CoreR.string.car_auto_projection_required))
                    .build()
            )
            .build()
        return ListTemplate.Builder()
            .setTitle(carContext.getString(CoreR.string.car_app_name))
            .setSingleList(list)
            .build()
    }

    private fun buildProjectionDeviceList(): Template {
        val listBuilder = ItemList.Builder()
        if (remoteDevices.isEmpty()) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(CoreR.string.car_auto_no_devices))
                    .addText(carContext.getString(CoreR.string.car_auto_searching))
                    .build()
            )
        } else {
            remoteDevices.forEach { device ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(device.model.ifBlank { device.name })
                        .addText(device.host)
                        .addText(carContext.getString(CoreR.string.car_auto_open_device))
                        .setOnClickListener(
                            ParkedOnlyOnClickListener.create {
                                screenManager.push(CarRemoteDeviceScreen(carContext, device))
                            }
                        )
                        .build()
                )
            }
        }

        val refresh = Action.Builder()
            .setTitle(carContext.getString(CoreR.string.action_refresh))
            .setOnClickListener { refreshDiscovery() }
            .build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(CoreR.string.car_app_name))
            .setSingleList(listBuilder.build())
            .setActionStrip(ActionStrip.Builder().addAction(refresh).build())
            .build()
    }

    private fun startDiscovery() {
        if (discoverySession != null) return
        discoverySession = RemoteSyncManager.startDeviceDiscovery(carContext) { devices ->
            remoteDevices = devices.sortedBy { it.name.lowercase() }
            invalidate()
        }
    }

    private fun stopDiscovery() {
        discoverySession?.stop()
        discoverySession = null
    }

    private fun refreshDiscovery() {
        stopDiscovery()
        remoteDevices = emptyList()
        invalidate()
        startDiscovery()
    }
}

private class CarRemoteDeviceScreen(
    carContext: CarContext,
    private val device: RemoteDeviceInfo
) : Screen(carContext) {

    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate
    )

    private var status: app.fjj.stun.remote.TvStatusResponse? = null
    private var errorMessage: String? = null
    private var loading = false
    private var commandInFlight = false

    init {
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) scope.cancel()
        })
        refreshStatus()
    }

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        if (loading) {
            list.addItem(Row.Builder().setTitle(carContext.getString(CoreR.string.car_auto_searching)).build())
        }
        errorMessage?.let { message ->
            list.addItem(Row.Builder().setTitle(message.take(100)).build())
        }

        status?.let { remote ->
            val connected = remote.vpnState.equals("CONNECTED", ignoreCase = true)
            val stateText = when {
                connected -> carContext.getString(CoreR.string.main_connected)
                remote.vpnState.equals("CONNECTING", ignoreCase = true) ||
                    remote.vpnState.equals("RECONNECTING", ignoreCase = true) -> carContext.getString(CoreR.string.main_connecting)
                else -> carContext.getString(CoreR.string.main_disconnected)
            }
            list.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(CoreR.string.car_auto_vpn_status, stateText))
                    .build()
            )
            remote.currentProfileName?.let { name ->
                list.addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(CoreR.string.car_auto_current_profile, name))
                        .build()
                )
            }
            val transitioning = remote.vpnState.equals("CONNECTING", ignoreCase = true) ||
                remote.vpnState.equals("RECONNECTING", ignoreCase = true)
            remote.profiles.orEmpty().forEach { profile ->
                val selected = profile.id == remote.currentProfileId
                val row = Row.Builder()
                    .setTitle(if (selected) "✓ ${profile.name}" else profile.name)
                    .addText(profile.tunnelType)
                if (!connected && !transitioning) {
                    row.setOnClickListener(
                        ParkedOnlyOnClickListener.create {
                            sendRemoteCommand("select_profile", profile.id)
                        }
                    )
                }
                list.addItem(row.build())
            }
        }

        val actionStrip = ActionStrip.Builder()
        status?.let { remote ->
            val connected = remote.vpnState.equals("CONNECTED", ignoreCase = true)
            val transitioning = remote.vpnState.equals("CONNECTING", ignoreCase = true) ||
                remote.vpnState.equals("RECONNECTING", ignoreCase = true)
            if (!transitioning && !commandInFlight) {
                val action = Action.Builder()
                .setTitle(
                    carContext.getString(
                        if (connected) CoreR.string.car_power_button_disconnect
                        else CoreR.string.car_power_button_connect
                    )
                )
                .setBackgroundColor(if (connected) CarColor.RED else CarColor.GREEN)
                .setOnClickListener(
                    ParkedOnlyOnClickListener.create {
                        if (!commandInFlight) {
                            sendRemoteCommand(
                                if (connected) "stop_vpn" else "start_vpn",
                                if (connected) null else remote.currentProfileId
                            )
                        }
                    }
                )
                .build()
                actionStrip.addAction(action)
            }
        }
        val refresh = Action.Builder()
            .setTitle(carContext.getString(CoreR.string.action_refresh))
            .setOnClickListener { refreshStatus() }
            .build()
        actionStrip.addAction(refresh)

        return ListTemplate.Builder()
            .setTitle(device.model.ifBlank { device.name })
            .setSingleList(list.build())
            .setActionStrip(actionStrip.build())
            .build()
    }

    private fun refreshStatus() {
        if (loading) return
        loading = true
        errorMessage = null
        invalidate()
        scope.launch {
            val result = withContext(kotlinx.coroutines.Dispatchers.IO) {
                RemoteSyncManager.getTvStatus(device.host, device.port)
            }
            status = result
            loading = false
            if (result == null) {
                errorMessage = carContext.getString(CoreR.string.car_auto_remote_unavailable)
            }
            invalidate()
        }
    }

    private fun sendRemoteCommand(action: String, profileId: String?) {
        if (commandInFlight) return
        commandInFlight = true
        errorMessage = null
        invalidate()
        scope.launch {
            val success = withContext(kotlinx.coroutines.Dispatchers.IO) {
                RemoteSyncManager.sendRemoteControl(device.host, device.port, action, profileId)
            }
            commandInFlight = false
            if (success) {
                refreshStatus()
            } else {
                errorMessage = carContext.getString(CoreR.string.car_auto_control_failed)
                invalidate()
            }
        }
    }
}
