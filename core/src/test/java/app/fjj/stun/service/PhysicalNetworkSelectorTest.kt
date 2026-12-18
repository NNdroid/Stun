package app.fjj.stun.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicalNetworkSelectorTest {

    private fun candidate(
        id: String,
        transport: PhysicalTransport,
        validated: Boolean = true,
        notSuspended: Boolean = true,
        hasIp: Boolean = true,
        systemActive: Boolean = false,
    ) = PhysicalNetworkCandidate(
        network = id,
        stableId = id,
        isValidated = validated,
        isNotSuspended = notSuspended,
        hasLinkAddresses = hasIp,
        transport = transport,
        isSystemActive = systemActive,
    )

    @Test
    fun `unvalidated wifi does not preempt validated cellular during handover`() {
        val cellular = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true)
        val connectingWifi = candidate("wifi-2", PhysicalTransport.WIFI, validated = false)

        val selected = PhysicalNetworkSelector.select(
            candidates = listOf(cellular, connectingWifi),
            current = "cell-1",
        )
        assertEquals("cell-1", selected)
    }

    @Test
    fun `validated wifi upgrades smoothly from validated cellular`() {
        val cellular = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true)
        val validatedWifi = candidate("wifi-2", PhysicalTransport.WIFI, validated = true)

        val selected = PhysicalNetworkSelector.select(
            candidates = listOf(cellular, validatedWifi),
            current = "cell-1",
        )
        assertEquals("wifi-2", selected)
    }

    @Test
    fun `dropping wifi falls back cleanly to remaining cellular network`() {
        val cellular = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true)

        val selected = PhysicalNetworkSelector.select(
            candidates = listOf(cellular),
            current = "wifi-2",
        )
        assertEquals("cell-1", selected)
    }

    @Test
    fun `only unvalidated wifi still binds when cellular is already gone`() {
        val connectingWifi = candidate("wifi-2", PhysicalTransport.WIFI, validated = false)

        val selected = PhysicalNetworkSelector.select(
            candidates = listOf(connectingWifi),
            current = "cell-1",
        )
        assertEquals("wifi-2", selected)
    }

    @Test
    fun `ethernet beats wifi which beats cellular when all validated`() {
        val cellular = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true)
        val wifi = candidate("wifi-2", PhysicalTransport.WIFI, validated = true)
        val ethernet = candidate("eth-3", PhysicalTransport.ETHERNET, validated = true)

        assertEquals(
            "eth-3",
            PhysicalNetworkSelector.select(listOf(cellular, wifi, ethernet), current = "wifi-2"),
        )
        assertEquals(
            "wifi-2",
            PhysicalNetworkSelector.select(listOf(cellular, wifi), current = "cell-1"),
        )
    }

    @Test
    fun `equal score tie keeps current physical network to avoid flapping`() {
        val wifiA = candidate("wifi-a", PhysicalTransport.WIFI, validated = true)
        val wifiB = candidate("wifi-b", PhysicalTransport.WIFI, validated = true)

        assertEquals(
            "wifi-a",
            PhysicalNetworkSelector.select(listOf(wifiA, wifiB), current = "wifi-a"),
        )
        assertEquals(
            "wifi-b",
            PhysicalNetworkSelector.select(listOf(wifiA, wifiB), current = "wifi-b"),
        )
    }

    @Test
    fun `suspended network loses to active lower-transport fallback`() {
        val suspendedWifi = candidate("wifi-2", PhysicalTransport.WIFI, validated = true, notSuspended = false)
        val activeCell = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true, notSuspended = true)

        assertEquals(
            "cell-1",
            PhysicalNetworkSelector.select(listOf(suspendedWifi, activeCell), current = "wifi-2"),
        )
    }

    @Test
    fun `orderedForBind tries selected network first then descending backups`() {
        val cellular = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true)
        val unvalidatedWifi = candidate("wifi-old", PhysicalTransport.WIFI, validated = false)
        val ethernet = candidate("eth-3", PhysicalTransport.ETHERNET, validated = true)

        val order = PhysicalNetworkSelector.orderedForBind(
            candidates = listOf(unvalidatedWifi, cellular, ethernet),
            preferred = "cell-1",
        )
        assertEquals(listOf("eth-3", "cell-1", "wifi-old"), order)
    }

    @Test
    fun `empty candidates return null selection and empty bind order`() {
        assertNull(PhysicalNetworkSelector.select(emptyList<PhysicalNetworkCandidate<String>>(), current = "cell-1"))
        assertEquals(
            emptyList<String>(),
            PhysicalNetworkSelector.orderedForBind(emptyList<PhysicalNetworkCandidate<String>>(), preferred = "cell-1"),
        )
    }

    @Test
    fun `default non-vpn network change switches binding away from stale physical transport`() {
        val wifi = candidate("wifi-1", PhysicalTransport.WIFI, validated = true, systemActive = false)
        val cellularDefault = candidate("cell-2", PhysicalTransport.CELLULAR, validated = true, systemActive = true)

        assertEquals(
            "cell-2",
            PhysicalNetworkSelector.select(listOf(wifi, cellularDefault), current = "wifi-1"),
        )
    }

    @Test
    fun `cellular transport is metered while wifi ethernet usb and other are unmetered`() {
        assertTrue(PhysicalNetworkSelector.isMetered(candidate("cell", PhysicalTransport.CELLULAR)))
        assertFalse(PhysicalNetworkSelector.isMetered(candidate("wifi", PhysicalTransport.WIFI)))
        assertFalse(PhysicalNetworkSelector.isMetered(candidate("eth", PhysicalTransport.ETHERNET)))
        assertFalse(PhysicalNetworkSelector.isMetered(candidate("usb", PhysicalTransport.USB)))
        assertFalse(PhysicalNetworkSelector.isMetered(candidate("other", PhysicalTransport.OTHER)))
        assertFalse(PhysicalNetworkSelector.isMetered<String>(null))
    }

    @Test
    fun `strict mode never falls back to other transports when locked network is absent`() {
        val wifi = candidate("wifi-1", PhysicalTransport.WIFI, validated = true, systemActive = true)
        val ethernet = candidate("eth-1", PhysicalTransport.ETHERNET, validated = true)
        val usb = PhysicalNetworkCandidate(
            network = "eth-usb",
            stableId = "eth-usb",
            isValidated = true,
            isNotSuspended = true,
            hasLinkAddresses = true,
            transport = PhysicalTransport.ETHERNET,
            isSystemActive = false,
            interfaceName = "usb0",
        )

        // Locked to cellular when only Wi-Fi/Ethernet exist -> fail closed (null / empty)
        assertNull(
            PhysicalNetworkSelector.select(
                candidates = listOf(wifi, ethernet),
                current = null,
                requiredMode = "cellular",
            )
        )
        assertEquals(
            emptyList<String>(),
            PhysicalNetworkSelector.orderedForBind(
                candidates = listOf(wifi, ethernet),
                preferred = "wifi-1",
                requiredMode = "cellular",
            )
        )

        // Locked to cellular alongside cellular candidate -> selects ONLY cellular even when Wi-Fi is systemActive
        val cell = candidate("cell-1", PhysicalTransport.CELLULAR, validated = true, systemActive = false)
        assertEquals(
            "cell-1",
            PhysicalNetworkSelector.select(
                candidates = listOf(wifi, cell),
                current = "wifi-1",
                requiredMode = "cellular",
            )
        )
        assertEquals(
            listOf("cell-1"),
            PhysicalNetworkSelector.orderedForBind(
                candidates = listOf(wifi, cell),
                preferred = "wifi-1",
                requiredMode = "cellular",
            )
        )

        // Locked to USB matches usb0 interface even if reported under TRANSPORT_ETHERNET
        assertEquals(
            "eth-usb",
            PhysicalNetworkSelector.select(
                candidates = listOf(wifi, ethernet, usb),
                current = null,
                requiredMode = "usb",
            )
        )
    }
}
