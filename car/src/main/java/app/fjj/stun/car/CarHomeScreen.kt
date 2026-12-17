package app.fjj.stun.car

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.remote.BluetoothSyncManager
import app.fjj.stun.remote.TvStatusResponse
import app.fjj.stun.util.AppUtils
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Android Auto is a bonded-device IoT controller. It never toggles the phone's local VPN:
 * the target must be a paired AAOS Stun endpoint running the Bluetooth control service.
 * Native AAOS local VPN management remains in CarMainActivity.
 */
class CarHomeScreen(carContext: CarContext) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var connectionType = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    private var pairedDevices: List<BluetoothDevice> = emptyList()
    private var loading = false
    private var hasLoadedDevices = false
    private var permissionDenied = false

    init {
        CarConnection(carContext).type.observe(this) { type ->
            connectionType = type
            if (type == CarConnection.CONNECTION_TYPE_PROJECTION && hasBluetoothPermission() && !hasLoadedDevices) {
                loadPairedDevices()
            }
            invalidate()
        }
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) scope.cancel()
        })
    }

    private fun currentRuntime() = CarDeviceRuntime.create(
        connectionType,
        hasBluetoothPermission()
    )

    override fun onGetTemplate(): Template {
        val runtime = currentRuntime()
        return when {
            runtime.platform == DevicePlatform.ANDROID_AUTOMOTIVE -> buildNativeHostHint()
            runtime.platform == DevicePlatform.ANDROID_AUTO -> buildProjectionDeviceList(runtime)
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

    private fun buildProjectionDeviceList(runtime: app.fjj.stun.platform.DeviceRuntime): Template {
        val listBuilder = ItemList.Builder()
        when {
            loading -> listBuilder.addItem(
                Row.Builder().setTitle(carContext.getString(CoreR.string.car_auto_searching)).build()
            )
            permissionDenied -> listBuilder.addItem(
                Row.Builder().setTitle(carContext.getString(CoreR.string.car_auto_bluetooth_permission_denied)).build()
            )
            !hasLoadedDevices -> listBuilder.addItem(
                Row.Builder().setTitle(carContext.getString(CoreR.string.car_auto_select_device_hint)).build()
            )
            pairedDevices.isEmpty() -> listBuilder.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(CoreR.string.car_auto_no_paired_devices))
                    .addText(carContext.getString(CoreR.string.car_auto_pair_hint))
                    .build()
            )
            else -> pairedDevices.take(6).forEach { device ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(deviceLabel(device))
                        .addText(carContext.getString(CoreR.string.car_auto_open_device))
                        .setOnClickListener(
                            ParkedOnlyOnClickListener.create {
                                if (CarDeviceRuntime.supports(runtime, DeviceOperation.CONTROL_PAIRED_DEVICE)) {
                                    screenManager.push(CarRemoteDeviceScreen(carContext, device, runtime))
                                }
                            }
                        )
                        .build()
                )
            }
        }

        val chooseDevice = Action.Builder()
            .setTitle(carContext.getString(CoreR.string.car_bt_select_device))
            .setOnClickListener(
                ParkedOnlyOnClickListener.create { requestBluetoothPermissionAndLoad() }
            )
            .build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(CoreR.string.car_app_name))
            .setSingleList(listBuilder.build())
            .setActionStrip(ActionStrip.Builder().addAction(chooseDevice).build())
            .build()
    }

    private fun hasBluetoothPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                carContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED

    private fun requestBluetoothPermissionAndLoad() {
        if (!hasBluetoothPermission()) {
            carContext.requestPermissions(listOf(Manifest.permission.BLUETOOTH_CONNECT)) { granted, _ ->
                if (Manifest.permission.BLUETOOTH_CONNECT in granted) {
                    loadPairedDevices()
                } else {
                    permissionDenied = true
                    invalidate()
                }
            }
        } else {
            loadPairedDevices()
        }
    }

    private fun loadPairedDevices() {
        if (loading) return
        loading = true
        permissionDenied = false
        invalidate()
        scope.launch {
            pairedDevices = withContext(Dispatchers.IO) {
                BluetoothSyncManager.getPairedBluetoothDevices(carContext)
                    .sortedBy { deviceLabel(it).lowercase() }
            }
            hasLoadedDevices = true
            loading = false
            invalidate()
        }
    }

    private fun deviceLabel(device: BluetoothDevice): String {
        val name = runCatching { device.name }.getOrNull()?.trim().orEmpty()
        return name.ifBlank { carContext.getString(CoreR.string.car_auto_bluetooth_device, runCatching { device.address.takeLast(5) }.getOrDefault("")) }
    }

}

private const val PROFILES_PER_PAGE = 3

private class CarRemoteDeviceScreen(
    carContext: CarContext,
    private val device: BluetoothDevice,
    private val runtime: app.fjj.stun.platform.DeviceRuntime
) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var status: TvStatusResponse? = null
    private var errorMessage: String? = null
    private var loading = false
    private var commandInFlight = false
    private var statusPollJob: Job? = null
    private var profilePage = 0

    init {
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    refreshStatus()
                    if (statusPollJob?.isActive != true) {
                        statusPollJob = scope.launch {
                            // Refresh only while this device detail screen is visible. Android Auto
                            // projection can be suspended by the host, so do not poll in background.
                            while (true) {
                                delay(5_000L)
                                refreshStatus()
                            }
                        }
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    statusPollJob?.cancel()
                    statusPollJob = null
                }
                Lifecycle.Event.ON_DESTROY -> {
                    statusPollJob?.cancel()
                    scope.cancel()
                }
                else -> Unit
            }
        })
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
            val remoteState = parseCarRemoteVpnStatus(remote.vpnState)
            val connected = remoteState == CarRemoteVpnStatus.CONNECTED
            val transitioning = remoteState == CarRemoteVpnStatus.CONNECTING
            val stateText = when (remoteState) {
                CarRemoteVpnStatus.CONNECTED -> carContext.getString(CoreR.string.main_connected)
                CarRemoteVpnStatus.CONNECTING -> carContext.getString(CoreR.string.main_connecting)
                CarRemoteVpnStatus.DISCONNECTED -> carContext.getString(CoreR.string.main_disconnected)
                CarRemoteVpnStatus.ERROR, CarRemoteVpnStatus.UNKNOWN -> carContext.getString(CoreR.string.error_unknown)
            }
            list.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(CoreR.string.car_auto_vpn_status, stateText))
                    .build()
            )
            remote.currentProfileName?.let { name ->
                list.addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(CoreR.string.car_auto_current_profile, name.take(48)))
                        .build()
                )
            }
            remote.publicIp?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }?.let { ip ->
                list.addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(CoreR.string.car_auto_public_ip, ip.take(64)))
                        .build()
                )
            }
            if (connected) {
                list.addItem(
                    Row.Builder()
                        .setTitle(
                            carContext.getString(
                                CoreR.string.traffic_up_format,
                                AppUtils.formatBytes(remote.txRate)
                            )
                        )
                        .addText(
                            carContext.getString(
                                CoreR.string.traffic_down_format,
                                AppUtils.formatBytes(remote.rxRate)
                            )
                        )
                        .build()
                )
            }
            val profiles = remote.profiles.orEmpty()
            val pageCount = (profiles.size + PROFILES_PER_PAGE - 1) / PROFILES_PER_PAGE
            profilePage = profilePage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (profiles.isEmpty()) {
                list.addItem(Row.Builder().setTitle(carContext.getString(CoreR.string.main_empty_profiles)).build())
            } else {
                profiles.drop(profilePage * PROFILES_PER_PAGE).take(PROFILES_PER_PAGE).forEach { profile ->
                    val selected = profile.id == remote.currentProfileId
                    val row = Row.Builder()
                        .setTitle(if (selected) "✓ ${profile.name.take(48)}" else profile.name.take(48))
                        .addText(profile.tunnelType)
                    if (CarDeviceRuntime.supports(runtime, DeviceOperation.SELECT_PROFILE) &&
                        remoteState in setOf(CarRemoteVpnStatus.DISCONNECTED, CarRemoteVpnStatus.ERROR)
                    ) {
                        row.setOnClickListener(
                            ParkedOnlyOnClickListener.create {
                                sendRemoteCommand("select_profile", profile.id)
                            }
                        )
                    }
                    list.addItem(row.build())
                }
            }
        }

        val actionStrip = ActionStrip.Builder()
        status?.let { remote ->
            val remoteState = parseCarRemoteVpnStatus(remote.vpnState)
            val connected = remoteState == CarRemoteVpnStatus.CONNECTED
            val transitioning = remoteState == CarRemoteVpnStatus.CONNECTING
            val stateAllowsControl = remoteState in setOf(
                CarRemoteVpnStatus.CONNECTED,
                CarRemoteVpnStatus.DISCONNECTED,
                CarRemoteVpnStatus.ERROR
            )
            val profileCount = remote.profiles.orEmpty().size
            val pageCount = (profileCount + PROFILES_PER_PAGE - 1) / PROFILES_PER_PAGE
            if (profilePage > 0) {
                actionStrip.addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(CoreR.string.car_auto_previous_profiles))
                        .setOnClickListener(
                            ParkedOnlyOnClickListener.create {
                                profilePage = (profilePage - 1).coerceAtLeast(0)
                                invalidate()
                            }
                        )
                        .build()
                )
            }
            if (profilePage < pageCount - 1) {
                actionStrip.addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(CoreR.string.car_auto_next_profiles))
                        .setOnClickListener(
                            ParkedOnlyOnClickListener.create {
                                profilePage = (profilePage + 1).coerceAtMost(pageCount - 1)
                                invalidate()
                            }
                        )
                        .build()
                )
            }
            if (CarDeviceRuntime.supports(runtime, DeviceOperation.CONTROL_PAIRED_DEVICE) &&
                !commandInFlight &&
                ((stateAllowsControl && (connected || !remote.currentProfileId.isNullOrBlank())) || transitioning)
            ) {
                val shouldStop = connected || transitioning
                val actionTitle = when {
                    connected -> CoreR.string.car_power_button_disconnect
                    transitioning -> CoreR.string.cancel
                    else -> CoreR.string.car_power_button_connect
                }
                val action = Action.Builder()
                    .setTitle(carContext.getString(actionTitle))
                    .setBackgroundColor(if (shouldStop) CarColor.RED else CarColor.GREEN)
                    .setOnClickListener(
                        ParkedOnlyOnClickListener.create {
                            if (!commandInFlight) {
                                sendRemoteCommand(
                                    if (shouldStop) "stop_vpn" else "start_vpn",
                                    if (shouldStop) null else remote.currentProfileId
                                )
                            }
                        }
                    )
                    .build()
                actionStrip.addAction(action)
            }
        }
        val refresh = Action.Builder()
            .setTitle(carContext.getString(CoreR.string.refresh))
            .setOnClickListener { refreshStatus() }
            .build()
        actionStrip.addAction(refresh)

        return ListTemplate.Builder()
            .setTitle(deviceLabel(device))
            .setSingleList(list.build())
            .setActionStrip(actionStrip.build())
            .build()
    }

    private fun refreshStatus() {
        if (loading || commandInFlight) return
        loading = true
        errorMessage = null
        invalidate()
        scope.launch {
            try {
                status = withContext(Dispatchers.IO) {
                    val request = JSONObject().put("action", "get_tv_status")
                    val response = JSONObject(BluetoothSyncManager.sendBluetoothCommand(device, request.toString()))
                    check(response.optString("status") == "ok") {
                        response.optString("message", "Invalid Bluetooth status response")
                    }
                    val payload = response.optJSONObject("tvStatus")
                        ?: error("Missing remote status payload")
                    Gson().fromJson(payload.toString(), TvStatusResponse::class.java)
                }
            } catch (error: Exception) {
                android.util.Log.w("CarRemote", "Unable to read paired Stun device status", error)
                status = null
                errorMessage = carContext.getString(CoreR.string.car_auto_remote_unavailable)
            } finally {
                loading = false
                invalidate()
            }
        }
    }

    private fun sendRemoteCommand(action: String, profileId: String?) {
        if (!CarDeviceRuntime.supports(runtime, DeviceOperation.CONTROL_PAIRED_DEVICE)) return
        if (commandInFlight || loading) return
        commandInFlight = true
        errorMessage = null
        invalidate()
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    val request = JSONObject().put("action", action)
                    if (profileId != null) request.put("profileId", profileId)
                    JSONObject(BluetoothSyncManager.sendBluetoothCommand(device, request.toString()))
                }
                if (response.optString("status") == "success") {
                    commandInFlight = false
                    delay(500L)
                    refreshStatus()
                } else {
                    val reason = response.optString("message")
                    errorMessage = if (reason == "vpn_consent_required_or_profile_missing") {
                        carContext.getString(CoreR.string.car_vpn_consent_required)
                    } else {
                        carContext.getString(CoreR.string.car_auto_control_failed)
                    }
                }
            } catch (error: Exception) {
                android.util.Log.w("CarRemote", "Bluetooth remote command failed: $action", error)
                errorMessage = carContext.getString(CoreR.string.car_auto_control_failed)
            } finally {
                commandInFlight = false
                invalidate()
            }
        }
    }

    private fun deviceLabel(device: BluetoothDevice): String {
        val name = runCatching { device.name }.getOrNull()?.trim().orEmpty()
        return name.ifBlank { carContext.getString(CoreR.string.car_auto_bluetooth_device, runCatching { device.address.takeLast(5) }.getOrDefault("")) }
    }
}
