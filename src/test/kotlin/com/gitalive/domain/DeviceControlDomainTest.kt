package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceControlDomainTest {

    @Test
    fun deviceSwitchCodecParsesStates() {
        assertTrue(DeviceSwitchCodec.parseLayoutBounds("true\n"))
        assertTrue(DeviceSwitchCodec.parseLayoutBounds("1"))
        assertFalse(DeviceSwitchCodec.parseLayoutBounds(""))
        assertFalse(DeviceSwitchCodec.parseLayoutBounds("false"))

        assertTrue(DeviceSwitchCodec.parseAirplaneMode("enabled"))
        assertTrue(DeviceSwitchCodec.parseAirplaneMode("Airplane mode is ON"))
        assertFalse(DeviceSwitchCodec.parseAirplaneMode("disabled"))

        assertTrue(DeviceSwitchCodec.parseBluetooth("Bluetooth is enabled"))
        assertFalse(DeviceSwitchCodec.parseBluetooth("Bluetooth is disabled"))
        assertFalse(DeviceSwitchCodec.parseBluetooth(""))

        assertTrue(DeviceSwitchCodec.parseSettingsFlag("1"))
        assertFalse(DeviceSwitchCodec.parseSettingsFlag("0"))
        assertFalse(DeviceSwitchCodec.parseSettingsFlag("null"))

        assertEquals("off", DeviceSwitchCodec.parsePrivateDnsMode("null"))
        assertEquals("off", DeviceSwitchCodec.parsePrivateDnsMode("off"))
        assertEquals("hostname", DeviceSwitchCodec.parsePrivateDnsMode("hostname"))
        assertEquals("opportunistic", DeviceSwitchCodec.parsePrivateDnsMode("opportunistic"))
        assertEquals("", DeviceSwitchCodec.parsePrivateDnsSpecifier("null"))
        assertEquals("dns.example.com", DeviceSwitchCodec.parsePrivateDnsSpecifier(" dns.example.com "))
    }

    @Test
    fun hostnameValidation() {
        assertTrue(DeviceSwitchCodec.isValidHostname("dns.google"))
        assertTrue(DeviceSwitchCodec.isValidHostname("example.dns.example.com"))
        assertTrue(DeviceSwitchCodec.isValidHostname("a-b.c1."))
        assertFalse(DeviceSwitchCodec.isValidHostname(""))
        assertFalse(DeviceSwitchCodec.isValidHostname("not a host"))
        assertFalse(DeviceSwitchCodec.isValidHostname("-bad.com"))
        assertFalse(DeviceSwitchCodec.isValidHostname("bad-.com"))
        assertFalse(DeviceSwitchCodec.isValidHostname("a..b"))
    }

    @Test
    fun systemInfoReportParsesProbeOutputInOrder() {
        val output = """
[ro.build.version.release]: 15
[ro.build.version.security_patch]: 2026-01-01
[ro.build.display.id]: AP4A.2026
[ro.build.type]: user
[ro.build.fingerprint]: google/pixel/pixel:15/AP4A
[ro.product.manufacturer]: Google
[ro.product.brand]: google
[ro.product.model]: Pixel 9
[ro.product.device]: pixel
[ro.product.board]: board
[ro.hardware]: platform
[ro.product.cpu.abi]: arm64-v8a
[ro.serialno]: SERIAL123
[ro.kernel.version]: 
___CPU_MODEL___ ARMv8 Processor
___CPU_CORES___ 8
___MEM_TOTAL___ 8123456
___WM_SIZE___ Physical size: 1080x2400;Override size: 720x1600;
___WM_DENSITY___ Physical density: 420
""".trimIndent()
        val labels = { key: String -> "L:$key" }
        val items = SystemInfoReport.parse(output, labels)

        assertEquals(listOf("L:android_version", "L:security_patch", "L:build_number", "L:build_type",
            "L:build_fingerprint", "L:manufacturer", "L:brand", "L:model", "L:device", "L:board", "L:hardware",
            "L:cpu_abi", "L:serial", "L:cpu_model", "L:cpu_cores", "L:total_memory", "L:display_size",
            "L:display_density"), items.map { it.label })
        assertEquals("15", items.first().value)
        assertEquals("Pixel 9", items.first { it.label == "L:model" }.value)
        assertEquals("ARMv8 Processor", items.first { it.label == "L:cpu_model" }.value)
        assertEquals("8", items.first { it.label == "L:cpu_cores" }.value)
        assertEquals("7.75 GB", items.first { it.label == "L:total_memory" }.value)
        assertEquals("720x1600", items.first { it.label == "L:display_size" }.value)
        assertEquals("420", items.first { it.label == "L:display_density" }.value)
    }

    @Test
    fun probeCommandQuotesAllPropertiesAndMarksSections() {
        val command = SystemInfoReport.buildProbeCommand()
        assertTrue(command.contains("[ro.build.version.release]"))
        assertTrue(command.contains("getprop ro.product.model"))
        assertTrue(command.contains("___CPU_MODEL___"))
        assertTrue(command.contains("___WM_DENSITY___"))
        assertTrue(command.contains("wm density"))
        assertTrue(command.contains("MemTotal"))
    }

}
