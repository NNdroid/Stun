package app.fjj.stun.xr.horizon

import android.content.Context
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.remote.TvStatusResponse
import app.fjj.stun.remote.TvStatusSource
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.util.AppUtils
import app.fjj.stun.util.RootShell
import androidx.lifecycle.Observer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

interface HorizonVpnHost {
    val modeSwitchLabelRes: Int?
    fun startVpn()
    fun stopVpn()
    fun switchMode()
}

@Composable
fun HorizonDashboard(context: Context, host: HorizonVpnHost) {
    var status by remember { mutableStateOf<TvStatusResponse?>(null) }
    var loadError by remember { mutableStateOf(false) }
    var selectingProfile by remember { mutableStateOf(false) }
    var hasRoot by remember { mutableStateOf(false) }
    var rootProbeDenied by remember { mutableStateOf(false) }
    var serviceMode by remember { mutableStateOf(SettingsManager.getServiceMode(context)) }
    var engineError by remember { mutableStateOf(StunRepository.engineError.value?.takeIf { it.isNotBlank() }) }
    val scope = rememberCoroutineScope()


    // Room-backed profile metadata is refreshed infrequently. Live tunnel state and rates
    // arrive through process-local LiveData observers, avoiding a full database snapshot every
    // second while keeping the spatial dashboard responsive.
    LaunchedEffect(context) {
        while (isActive) {
            try {
                val snapshot = withContext(Dispatchers.IO) { TvStatusSource.build(context) }
                status = snapshot.copy(
                    vpnState = StunRepository.vpnState.value?.name ?: snapshot.vpnState,
                    txRate = StunRepository.txRate.value ?: snapshot.txRate,
                    rxRate = StunRepository.rxRate.value ?: snapshot.rxRate
                )
                loadError = false
            } catch (_: Exception) {
                loadError = true
            }
            delay(15_000L)
        }
    }

    DisposableEffect(context) {
        val refreshFromRoom: () -> Unit = {
            scope.launch {
                try {
                    val snapshot = withContext(Dispatchers.IO) { TvStatusSource.build(context) }
                    status = snapshot.copy(
                        vpnState = StunRepository.vpnState.value?.name ?: snapshot.vpnState,
                        txRate = StunRepository.txRate.value ?: snapshot.txRate,
                        rxRate = StunRepository.rxRate.value ?: snapshot.rxRate,
                        txTotal = StunRepository.txTotal.value ?: snapshot.txTotal,
                        rxTotal = StunRepository.rxTotal.value ?: snapshot.rxTotal
                    )
                    loadError = false
                } catch (_: Exception) {
                    loadError = true
                }
            }
        }
        val vpnObserver = Observer<VpnState> { state ->
            status = status?.copy(vpnState = state.name)
        }
        val txObserver = Observer<Long> { rate ->
            status = status?.copy(txRate = rate)
        }
        val rxObserver = Observer<Long> { rate ->
            status = status?.copy(rxRate = rate)
        }
        val txTotalObserver = Observer<Long> { total ->
            status = status?.copy(txTotal = total)
        }
        val rxTotalObserver = Observer<Long> { total ->
            status = status?.copy(rxTotal = total)
        }
        val errObserver = Observer<String?> { err ->
            engineError = err?.takeIf { it.isNotBlank() }
        }
        val selectedObserver = Observer<String?> {
            refreshFromRoom()
        }
        val profilesLiveData = ProfileManager.getProfilesLiveData(context)
        val profilesObserver = Observer<List<Profile>> {
            refreshFromRoom()
        }
        StunRepository.vpnState.observeForever(vpnObserver)
        StunRepository.txRate.observeForever(txObserver)
        StunRepository.rxRate.observeForever(rxObserver)
        StunRepository.txTotal.observeForever(txTotalObserver)
        StunRepository.rxTotal.observeForever(rxTotalObserver)
        StunRepository.engineError.observeForever(errObserver)
        StunRepository.selectedProfileId.observeForever(selectedObserver)
        profilesLiveData.observeForever(profilesObserver)
        onDispose {
            StunRepository.vpnState.removeObserver(vpnObserver)
            StunRepository.txRate.removeObserver(txObserver)
            StunRepository.rxRate.removeObserver(rxObserver)
            StunRepository.txTotal.removeObserver(txTotalObserver)
            StunRepository.rxTotal.removeObserver(rxTotalObserver)
            StunRepository.engineError.removeObserver(errObserver)
            StunRepository.selectedProfileId.removeObserver(selectedObserver)
            profilesLiveData.removeObserver(profilesObserver)
        }
    }

    val vpnUiState = HorizonVpnUiState.parse(status?.vpnState)
    val connected = vpnUiState == HorizonVpnUiState.CONNECTED
    val transitioning = vpnUiState == HorizonVpnUiState.CONNECTING
    val stateLabel = when (vpnUiState) {
        HorizonVpnUiState.CONNECTED -> stringResource(CoreR.string.main_connected)
        HorizonVpnUiState.CONNECTING -> stringResource(CoreR.string.main_connecting)
        HorizonVpnUiState.DISCONNECTED -> stringResource(CoreR.string.main_disconnected)
        HorizonVpnUiState.ERROR -> stringResource(CoreR.string.xr_horizon_status_error)
        HorizonVpnUiState.UNKNOWN -> stringResource(CoreR.string.xr_horizon_status_unknown)
    }
    val canStart = status?.currentProfileId?.isNotBlank() == true
    val startOperation = if (serviceMode == SettingsManager.SERVICE_MODE_TPROXY) {
        DeviceOperation.START_TPROXY
    } else {
        DeviceOperation.START_VPN
    }
    val canToggle = status != null && when (vpnUiState) {
        HorizonVpnUiState.CONNECTED, HorizonVpnUiState.CONNECTING ->
            HorizonDeviceRuntime.supports(DeviceOperation.STOP_ACTIVE_SERVICE)
        HorizonVpnUiState.DISCONNECTED, HorizonVpnUiState.ERROR ->
            canStart && (
                HorizonDeviceRuntime.supports(startOperation, isRooted = hasRoot) ||
                    (startOperation == DeviceOperation.START_TPROXY && !rootProbeDenied)
                )
        HorizonVpnUiState.UNKNOWN -> false
    }
    val canSelectProfile = vpnUiState in setOf(
        HorizonVpnUiState.DISCONNECTED,
        HorizonVpnUiState.ERROR
    ) && !selectingProfile && HorizonDeviceRuntime.supports(DeviceOperation.SELECT_PROFILE)

    val colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colorScheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(28.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(
                    modifier = Modifier.weight(0.95f).fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "STUN",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp
                        )
                        host.modeSwitchLabelRes
                            ?.takeIf { HorizonDeviceRuntime.supports(DeviceOperation.SHOW_SPATIAL_CONTROLS) }
                            ?.let { labelRes ->
                                TextButton(onClick = host::switchMode) {
                                    Text(stringResource(labelRes))
                                }
                            }
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(CoreR.string.service_mode),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    enabled = !connected && !transitioning,
                                    onClick = {
                                        serviceMode = SettingsManager.SERVICE_MODE_VPN
                                        SettingsManager.saveServiceMode(context, serviceMode)
                                    }
                                ) {
                                    Text(
                                        text = stringResource(CoreR.string.service_mode_vpn),
                                        fontWeight = if (serviceMode == SettingsManager.SERVICE_MODE_VPN) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                                TextButton(
                                    enabled = !connected && !transitioning,
                                    onClick = {
                                        if (hasRoot) {
                                            serviceMode = SettingsManager.SERVICE_MODE_TPROXY
                                            SettingsManager.saveServiceMode(context, serviceMode)
                                        } else {
                                            // Request/check root only after the user explicitly chooses
                                            // TProxy; do not trigger a superuser prompt on app launch.
                                            scope.launch {
                                                hasRoot = withContext(Dispatchers.IO) { RootShell.isRoot() }
                                                rootProbeDenied = !hasRoot
                                                if (hasRoot) {
                                                    serviceMode = SettingsManager.SERVICE_MODE_TPROXY
                                                    SettingsManager.saveServiceMode(context, serviceMode)
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        text = stringResource(CoreR.string.service_mode_tproxy),
                                        fontWeight = if (serviceMode == SettingsManager.SERVICE_MODE_TPROXY) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                            if (serviceMode == SettingsManager.SERVICE_MODE_TPROXY && rootProbeDenied) {
                                Text(
                                    text = stringResource(CoreR.string.xr_horizon_tproxy_root_required),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(CoreR.string.xr_horizon_vpn_status, stateLabel),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            status?.currentProfileName?.let { name ->
                                Text(
                                    text = stringResource(CoreR.string.xr_horizon_current_profile, name),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            if (vpnUiState == HorizonVpnUiState.ERROR && !engineError.isNullOrBlank()) {
                                Text(
                                    text = engineError.orEmpty(),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            if (loadError) {
                                Text(
                                    text = stringResource(CoreR.string.error_unknown),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (connected || transitioning) {
                                host.stopVpn()
                            } else if (serviceMode == SettingsManager.SERVICE_MODE_TPROXY && !hasRoot) {
                                scope.launch {
                                    hasRoot = withContext(Dispatchers.IO) { RootShell.isRoot() }
                                    rootProbeDenied = !hasRoot
                                    if (hasRoot && HorizonDeviceRuntime.supports(DeviceOperation.START_TPROXY, isRooted = true)) {
                                        host.startVpn()
                                    }
                                }
                            } else {
                                host.startVpn()
                            }
                        },
                        enabled = canToggle,
                        modifier = Modifier.fillMaxWidth().height(68.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (connected || transitioning) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    connected -> CoreR.string.car_power_button_disconnect
                                    transitioning -> CoreR.string.cancel
                                    else -> CoreR.string.car_power_button_connect
                                }
                            ),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(CoreR.string.xr_horizon_upload),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = AppUtils.formatSpeed(status?.txRate ?: 0L),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(CoreR.string.xr_horizon_download),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = AppUtils.formatSpeed(status?.rxRate ?: 0L),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1.05f).fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(CoreR.string.nav_nodes),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (status?.profiles.isNullOrEmpty()) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(CoreR.string.main_empty_profiles),
                                modifier = Modifier.padding(20.dp),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(status?.profiles.orEmpty(), key = { it.id }) { profile ->
                                val selected = profile.id == status?.currentProfileId
                                Card(
                                    modifier = Modifier.fillMaxWidth().clickable(
                                        enabled = canSelectProfile
                                    ) {
                                        selectingProfile = true
                                        scope.launch {
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    SettingsManager.setSelectedProfileId(context, profile.id)
                                                }
                                                status = status?.copy(
                                                    currentProfileId = profile.id,
                                                    currentProfileName = profile.name,
                                                    currentProfileType = profile.tunnelType
                                                )
                                            } finally {
                                                selectingProfile = false
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = profile.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = profile.tunnelType,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selected) {
                                            Text(
                                                text = "✓",
                                                color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.titleLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
