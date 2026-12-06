package app.fjj.stun.car

import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import androidx.car.app.connection.CarConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarDeviceRuntimeTest {

    @Test
    fun projectionOnlyExposesPairedRemoteControlWhenPermissionAndSyncAreEnabled() {
        val ready = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_PROJECTION,
            hasBluetoothConnectPermission = true,
            remoteSyncEnabled = true
        )
        val denied = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_PROJECTION,
            hasBluetoothConnectPermission = false,
            remoteSyncEnabled = true
        )
        val disabled = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_PROJECTION,
            hasBluetoothConnectPermission = true,
            remoteSyncEnabled = false
        )

        assertEquals(DevicePlatform.ANDROID_AUTO, ready.platform)
        assertTrue(CarDeviceRuntime.supports(ready, DeviceOperation.CONTROL_PAIRED_DEVICE))
        assertTrue(CarDeviceRuntime.supports(ready, DeviceOperation.SELECT_PROFILE))
        assertFalse(CarDeviceRuntime.supports(denied, DeviceOperation.CONTROL_PAIRED_DEVICE))
        assertFalse(CarDeviceRuntime.supports(disabled, DeviceOperation.CONTROL_PAIRED_DEVICE))
        assertFalse(CarDeviceRuntime.supports(ready, DeviceOperation.START_VPN))
    }

    @Test
    fun automotiveExposesLocalVpnButNotProjectionRemoteControl() {
        val runtime = CarDeviceRuntime.automotive()

        assertEquals(DevicePlatform.ANDROID_AUTOMOTIVE, runtime.platform)
        assertTrue(CarDeviceRuntime.supports(runtime, DeviceOperation.START_VPN))
        assertTrue(CarDeviceRuntime.supports(runtime, DeviceOperation.START_TPROXY))
        assertFalse(CarDeviceRuntime.supports(runtime, DeviceOperation.CONTROL_PAIRED_DEVICE))
    }

    @Test
    fun unknownConnectionIsNotAssumedToBeAutomotive() {
        val runtime = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_NOT_CONNECTED,
            hasBluetoothConnectPermission = true,
            remoteSyncEnabled = true
        )
        assertEquals(DevicePlatform.PHONE, runtime.platform)
        assertFalse(CarDeviceRuntime.supports(runtime, DeviceOperation.START_VPN))
    }
}
