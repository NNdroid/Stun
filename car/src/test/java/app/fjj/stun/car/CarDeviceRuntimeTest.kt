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
    fun projectionOnlyExposesPairedRemoteControlWhenPermissionIsGranted() {
        val ready = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_PROJECTION,
            hasBluetoothConnectPermission = true
        )
        val denied = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_PROJECTION,
            hasBluetoothConnectPermission = false
        )
        assertEquals(DevicePlatform.ANDROID_AUTO, ready.platform)
        assertTrue(CarDeviceRuntime.supports(ready, DeviceOperation.CONTROL_PAIRED_DEVICE))
        assertTrue(CarDeviceRuntime.supports(ready, DeviceOperation.SELECT_PROFILE))
        assertFalse(CarDeviceRuntime.supports(denied, DeviceOperation.CONTROL_PAIRED_DEVICE))
        assertFalse(CarDeviceRuntime.supports(ready, DeviceOperation.START_VPN))
    }

    @Test
    fun automotiveExposesLocalVpnButNotProjectionRemoteControl() {
        val runtime = CarDeviceRuntime.automotive()

        assertEquals(DevicePlatform.ANDROID_AUTOMOTIVE, runtime.platform)
        assertTrue(CarDeviceRuntime.supports(runtime, DeviceOperation.START_VPN))
        assertFalse(CarDeviceRuntime.supports(runtime, DeviceOperation.START_TPROXY))
        val rootedRuntime = CarDeviceRuntime.automotive(isRooted = true)
        assertTrue(CarDeviceRuntime.supports(rootedRuntime, DeviceOperation.START_TPROXY))
        assertFalse(CarDeviceRuntime.supports(runtime, DeviceOperation.CONTROL_PAIRED_DEVICE))
    }

    @Test
    fun nativeActivityKeepsLocalVpnAvailableOnPhoneAndAAOSBuilds() {
        val phone = CarDeviceRuntime.localHost(isAutomotive = false)
        val automotive = CarDeviceRuntime.localHost(isAutomotive = true)
        assertFalse(CarDeviceRuntime.supports(automotive, DeviceOperation.START_TPROXY))

        assertEquals(DevicePlatform.PHONE, phone.platform)
        assertEquals(DevicePlatform.ANDROID_AUTOMOTIVE, automotive.platform)
        assertTrue(CarDeviceRuntime.supports(phone, DeviceOperation.START_VPN))
        assertTrue(CarDeviceRuntime.supports(automotive, DeviceOperation.START_VPN))
    }

    @Test
    fun unknownConnectionIsNotAssumedToBeAutomotive() {
        val runtime = CarDeviceRuntime.create(
            CarConnection.CONNECTION_TYPE_NOT_CONNECTED,
            hasBluetoothConnectPermission = true
        )
        assertEquals(DevicePlatform.PHONE, runtime.platform)
        assertFalse(CarDeviceRuntime.supports(runtime, DeviceOperation.START_VPN))
    }
}
