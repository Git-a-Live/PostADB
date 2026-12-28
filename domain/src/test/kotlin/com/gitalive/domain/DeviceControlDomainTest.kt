package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceControlDomainTest {

    @Test
    fun deviceSwitchCodecParsesStates() {
        assertTrue(DeviceSwitchCodec.parseSystemPropertyFlag("true\n"))
        assertTrue(DeviceSwitchCodec.parseSystemPropertyFlag("1"))
        assertFalse(DeviceSwitchCodec.parseSystemPropertyFlag(""))
        assertFalse(DeviceSwitchCodec.parseSystemPropertyFlag("false"))

        assertTrue(DeviceSwitchCodec.parseAirplaneMode("enabled"))
        assertTrue(DeviceSwitchCodec.parseAirplaneMode("Airplane mode is ON"))
        assertFalse(DeviceSwitchCodec.parseAirplaneMode("disabled"))

        assertTrue(DeviceSwitchCodec.parseSettingsFlag("1"))
        assertFalse(DeviceSwitchCodec.parseSettingsFlag("0"))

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
    fun developerOptionSettingsParse() {
        assertTrue(DeviceSwitchCodec.parseSystemFlag("1"))
        assertFalse(DeviceSwitchCodec.parseSystemFlag("0"))
        assertTrue(DeviceSwitchCodec.parseSystemFlag("true"))
        assertEquals(true, DeviceSwitchCodec.parseForceRtlGlobal("1"))
        assertEquals(false, DeviceSwitchCodec.parseForceRtlGlobal("0"))
        assertEquals(null, DeviceSwitchCodec.parseForceRtlGlobal("null"))
        assertTrue(DeviceSwitchCodec.parseForceRtlProperty("true"))
        assertFalse(DeviceSwitchCodec.parseForceRtlProperty(""))
        assertTrue(DeviceSwitchCodec.parseStayAwake("15"))
        assertTrue(DeviceSwitchCodec.parseStayAwake("3"))
        assertFalse(DeviceSwitchCodec.parseStayAwake("0"))
        assertFalse(DeviceSwitchCodec.parseStayAwake("null"))
        assertFalse(DeviceSwitchCodec.parseStayAwake(""))
    }

    @Test
    fun nightModeParsingAndCommands() {
        assertEquals(NightMode.NIGHT, DeviceSwitchCodec.parseNightMode("Night mode: yes"))
        assertEquals(NightMode.DAY, DeviceSwitchCodec.parseNightMode("Night mode: no\n"))
        assertEquals(NightMode.AUTO, DeviceSwitchCodec.parseNightMode("Night mode: auto"))
        assertEquals(NightMode.CUSTOM, DeviceSwitchCodec.parseNightMode("Night mode: custom_schedule"))
        assertEquals(NightMode.CUSTOM, DeviceSwitchCodec.parseNightMode("Night mode: custom_bedtime"))
        assertEquals(NightMode.UNKNOWN, DeviceSwitchCodec.parseNightMode("Night mode: unknown"))
        assertEquals(NightMode.UNKNOWN, DeviceSwitchCodec.parseNightMode("ERROR: adb exited with code 1"))
        assertEquals(NightMode.UNKNOWN, DeviceSwitchCodec.parseNightMode(""))
        assertEquals("cmd uimode night", AdbShellCommands.READ_NIGHT_MODE)
        assertEquals("cmd uimode night no", AdbShellCommands.DAY_MODE)
        assertEquals("cmd uimode night yes", AdbShellCommands.NIGHT_MODE)
        assertEquals("cmd uimode night auto", AdbShellCommands.AUTO_MODE)
    }

    @Test
    fun switchSnapshotCommandAndParserReadAllFieldsInOneCall() {
        val marker = AdbShellCommands.SnapshotMarker
        val command = AdbShellCommands.READ_SWITCH_SNAPSHOT
        assertEquals(14, marker.ALL.size)
        marker.ALL.forEach { assertTrue("missing marker $it", command.contains("echo $it")) }
        assertTrue(command.startsWith("echo ${marker.WIFI}; settings get global wifi_on"))
        assertTrue(command.endsWith("echo ${marker.ANIMATION_SCALES}; ${AdbShellCommands.READ_ANIMATION_SCALES}"))

        val output = listOf(
            marker.WIFI to "1",
            marker.MOBILE_DATA to "0",
            marker.AIRPLANE_MODE to "Airplane mode is ON",
            marker.BLUETOOTH to "1",
            marker.PRIVATE_DNS_MODE to "hostname",
            marker.PRIVATE_DNS_SPECIFIER to "dns.example.com",
            marker.SHOW_TOUCHES to "1",
            marker.POINTER_LOCATION to "0",
            marker.FORCE_RTL_GLOBAL to "null",
            marker.FORCE_RTL_PROPERTY to "true",
            marker.STAY_AWAKE to "15",
            marker.NIGHT_MODE to "Night mode: custom_schedule",
            marker.ALWAYS_FINISH_ACTIVITIES to "1",
            marker.ANIMATION_SCALES to "0\n0.0\n0",
        ).joinToString("\n") { (key, value) -> "$key\n$value" }

        assertEquals(
            DeviceSwitchSnapshot(
                wifi = true,
                mobileData = false,
                airplaneMode = true,
                bluetooth = true,
                privateDnsMode = "hostname",
                privateDnsSpecifier = "dns.example.com",
                showTouches = true,
                pointerLocation = false,
                forceRtl = true,
                stayAwake = true,
                nightMode = NightMode.CUSTOM,
                dontKeepActivities = true,
                animationsDisabled = true,
            ),
            DeviceSwitchCodec.parseSwitchSnapshot(output)
        )

        assertEquals(null, DeviceSwitchCodec.parseSwitchSnapshot(""))
        assertEquals(null, DeviceSwitchCodec.parseSwitchSnapshot("ERROR: adb exited with code 1"))
        assertEquals(
            null,
            DeviceSwitchCodec.parseSwitchSnapshot("${marker.WIFI}\n1")
        )
        assertEquals(
            null,
            DeviceSwitchCodec.parseSwitchSnapshot("$output\n${marker.WIFI}\n1")
        )
    }

    @Test
    fun networkDiagnosticCommands() {
        assertEquals("dumpsys connectivity", DeviceDebugCodec.CONNECTIVITY_DIAGNOSTIC_COMMAND)
        assertEquals("dumpsys netstats detail", DeviceDebugCodec.NETWORK_STATS_COMMAND)
    }

    @Test
    fun activityAndAnimationTogglesParseAndBuildCommands() {
        assertEquals("settings get global always_finish_activities", AdbShellCommands.READ_ALWAYS_FINISH_ACTIVITIES)
        assertEquals("settings put global always_finish_activities 1", AdbShellCommands.setAlwaysFinishActivities(true))
        assertEquals("settings put global always_finish_activities 0", AdbShellCommands.setAlwaysFinishActivities(false))

        assertEquals(
            "settings get global window_animation_scale; " +
                "settings get global transition_animation_scale; " +
                "settings get global animator_duration_scale",
            AdbShellCommands.READ_ANIMATION_SCALES
        )
        assertEquals(
            "settings put global window_animation_scale 0; " +
                "settings put global transition_animation_scale 0; " +
                "settings put global animator_duration_scale 0",
            AdbShellCommands.setAnimationsDisabled(true)
        )
        assertEquals(
            "settings put global window_animation_scale 1; " +
                "settings put global transition_animation_scale 1; " +
                "settings put global animator_duration_scale 1",
            AdbShellCommands.setAnimationsDisabled(false)
        )

        assertTrue(DeviceSwitchCodec.parseAnimationsDisabled("0\n0.0\n0\n"))
        assertFalse(DeviceSwitchCodec.parseAnimationsDisabled("0\n1.0\n0"))
        assertFalse(DeviceSwitchCodec.parseAnimationsDisabled("0.5\n0.5\n0.5"))
        assertFalse(DeviceSwitchCodec.parseAnimationsDisabled("0\n0"))
        assertFalse(DeviceSwitchCodec.parseAnimationsDisabled("0\nnull\n0"))
    }

    @Test
    fun developerOptionCommandsUseSettingsAndProperty() {
        assertEquals("settings put system show_touches 1", AdbShellCommands.setShowTouches(true))
        assertEquals("settings put system show_touches 0", AdbShellCommands.setShowTouches(false))
        assertEquals("settings put system pointer_location 1", AdbShellCommands.setPointerLocation(true))
        assertEquals(
            "settings put global debug.force_rtl 1; setprop debug.force_rtl true; service call activity 1599295570",
            AdbShellCommands.setForceRtl(true)
        )
        assertEquals(
            "settings put global debug.force_rtl 0; setprop debug.force_rtl false; service call activity 1599295570",
            AdbShellCommands.setForceRtl(false)
        )
        assertEquals("settings put global stay_on_while_plugged_in 15", AdbShellCommands.setStayAwake(true))
        assertEquals("settings put global stay_on_while_plugged_in 0", AdbShellCommands.setStayAwake(false))
        assertEquals("settings get system show_touches", AdbShellCommands.READ_SHOW_TOUCHES)
        assertEquals("settings get system pointer_location", AdbShellCommands.READ_POINTER_LOCATION)
        assertEquals("settings get global debug.force_rtl", AdbShellCommands.READ_FORCE_RTL)
        assertEquals("settings get global stay_on_while_plugged_in", AdbShellCommands.READ_STAY_AWAKE)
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
