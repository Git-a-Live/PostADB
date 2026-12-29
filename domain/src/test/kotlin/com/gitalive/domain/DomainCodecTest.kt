package com.gitalive.domain

import com.gitalive.MyMessageBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainCodecTest {

    @Test
    fun intentBroadcastBuildAndParseRoundTrip() {
        val fields = IntentFields(
            command = IntentCommand.BROADCAST,
            action = "com.example.ACTION",
            data = "demo://open?x=1",
            mimeType = "text/plain",
            category = "android.intent.category.DEFAULT",
            component = "com.example.app/.Receiver",
            packageName = "com.example.app",
            flags = "0x10000000",
            extras = listOf(
                IntentExtra("--es", "key", "value"),
                IntentExtra("--ei", "count", "3")
            )
        )

        val command = IntentCommandCodec.build(fields)
        assertEquals(
            "am broadcast -a com.example.ACTION -d \"demo://open?x=1\" -t text/plain " +
                "-c android.intent.category.DEFAULT -n com.example.app/.Receiver -p com.example.app " +
                "-f 0x10000000 --es key value --ei count 3",
            command
        )
        assertEquals(fields, IntentCommandCodec.parse(command))
    }

    @Test
    fun intentBuildReturnsBaseCommandWhenEmpty() {
        assertEquals("am broadcast", IntentCommandCodec.baseCommand(IntentCommand.BROADCAST))
        assertEquals(
            "am startservice",
            IntentCommandCodec.build(IntentFields(command = IntentCommand.START_SERVICE))
        )
        assertEquals(
            "am start-foreground-service",
            IntentCommandCodec.baseCommand(IntentCommand.START_FOREGROUND_SERVICE)
        )
        assertTrue(IntentCommandCodec.isEmpty(IntentFields(command = IntentCommand.START)))
        assertTrue(IntentCommandCodec.isEmpty(IntentFields(extras = listOf(IntentExtra()))))
    }

    @Test
    fun intentParsePreservesQuotedDataExtrasAndLegacyOptions() {
        val parsed = IntentCommandCodec.parse(
            "am broadcast -a com.example.ACTION -d \"a b\" --ez flag true --user 0 --exclude-stopped-packages"
        )
        assertEquals(IntentCommand.BROADCAST, parsed.command)
        assertEquals("com.example.ACTION", parsed.action)
        assertEquals("a b", parsed.data)
        assertEquals(listOf(IntentExtra("--ez", "flag", "true")), parsed.extras)
        assertEquals("--user 0 --exclude-stopped-packages", parsed.options)
    }

    @Test
    fun intentStartRoundTripWithQuotedExtraValueAndNegativeNumber() {
        val fields = IntentFields(
            command = IntentCommand.START,
            action = "android.intent.action.VIEW",
            data = "demo://host/path?q=1",
            component = "com.example/.MainActivity",
            extras = listOf(
                IntentExtra("--es", "title", "two words"),
                IntentExtra("--ei", "offset", "-5"),
                IntentExtra("--esn", "empty", ""),
                IntentExtra("--eia", "nums", "1,2,3")
            )
        )

        val command = IntentCommandCodec.build(fields)
        assertEquals(
            "am start -a android.intent.action.VIEW -d \"demo://host/path?q=1\" " +
                "-n com.example/.MainActivity --es title \"two words\" --ei offset -5 " +
                "--esn empty --eia nums 1,2,3",
            command
        )
        assertEquals(fields, IntentCommandCodec.parse(command))
    }

    @Test
    fun legacyBroadcastHistoryParsesIntoIntentFields() {
        val fields = IntentCommandCodec.parse("am broadcast -a com.example.ACTION --es key value --ei count 3")
        assertEquals(IntentCommand.BROADCAST, fields.command)
        assertEquals(
            listOf(IntentExtra("--es", "key", "value"), IntentExtra("--ei", "count", "3")),
            fields.extras
        )
        assertEquals(
            "am broadcast -a com.example.ACTION --es key value --ei count 3",
            IntentCommandCodec.build(fields)
        )
    }

    @Test
    fun deeplinkBuildAndParseRoundTrip() {
        val fields = DeeplinkFields(
            action = "android.intent.action.VIEW",
            scheme = "demo",
            host = "open.example.com",
            path = "detail/1",
            queryParams = listOf(
                DeeplinkQueryParam("id", "1"),
                DeeplinkQueryParam("from", "test"),
            )
        )

        val command = DeeplinkCommandCodec.buildCommand(fields)
        assertEquals("am start -a android.intent.action.VIEW -d \"demo://open.example.com/detail/1?id=1&from=test\"", command)
        assertEquals(fields, DeeplinkCommandCodec.parse(command))
    }

    @Test
    fun deeplinkBuildUriToleratesTrailingSchemeAndLeadingSeparators() {
        val uri = DeeplinkCommandCodec.buildUri(
            DeeplinkFields(
                scheme = "demo://",
                host = "host",
                path = "/path",
                queryParams = listOf(DeeplinkQueryParam("q", "1"))
            )
        )
        assertEquals("demo://host/path?q=1", uri)
    }

    @Test
    fun deeplinkQueryParamsSkipBlankKeysAndKeepKeyOnlyValues() {
        val params = listOf(
            DeeplinkQueryParam("", "ignored"),
            DeeplinkQueryParam("flag"),
            DeeplinkQueryParam("id", "1"),
        )
        assertEquals("flag&id=1", DeeplinkCommandCodec.buildQuery(params))
        assertEquals(
            listOf(DeeplinkQueryParam("flag"), DeeplinkQueryParam("id", "1")),
            DeeplinkCommandCodec.parseQuery("?flag&id=1")
        )
        assertEquals(emptyList<DeeplinkQueryParam>(), DeeplinkCommandCodec.parseQuery("?"))
    }

    @Test
    fun deeplinkEmptyFieldsProduceEmptyCommand() {
        assertTrue(DeeplinkCommandCodec.buildCommand(DeeplinkFields(action = "android.intent.action.VIEW")).isEmpty())
    }

    @Test
    fun deeplinkExtraOptionsRoundTrip() {
        val fields = DeeplinkFields(
            action = "android.intent.action.VIEW",
            scheme = "demo",
            host = "host",
            path = "p",
            queryParams = listOf(DeeplinkQueryParam("q", "1")),
            displayId = "4",
            extraOptions = "-p com.example.app -f 0x10000000 -W"
        )
        val command = DeeplinkCommandCodec.buildCommand(fields)
        assertEquals(
            "am start -a android.intent.action.VIEW --display 4 -d \"demo://host/p?q=1\" -p com.example.app -f 0x10000000 -W",
            command
        )
        assertEquals(fields, DeeplinkCommandCodec.parse(command))
    }

    @Test
    fun deeplinkParseKeepsQuotedExtraOptionTokens() {
        val fields = DeeplinkCommandCodec.parse(
            "am start -a android.intent.action.VIEW -d \"demo://host/p\" --es key \"hello world\" -f 0x10000000"
        )
        assertEquals("--es key \"hello world\" -f 0x10000000", fields.extraOptions)
        assertEquals("demo", fields.scheme)
    }

    @Test
    fun inputTextEscaperMatchesAdbInputRules() {
        assertEquals("hello%sworld", InputTextEscaper.escape("hello world"))
        assertEquals("it'\\''s", InputTextEscaper.escape("it's"))
        assertEquals("a\\\"b", InputTextEscaper.escape("a\"b"))
    }

    @Test
    fun tokenizerHandlesQuotesAndEscapes() {
        assertEquals(
            listOf("am", "start", "-d", "demo://a/b?x=1"),
            CommandTokenizer.tokenize("am start -d \"demo://a/b?x=1\"")
        )
        assertEquals(listOf("a\"b", "c"), CommandTokenizer.tokenize("\"a\\\"b\" c"))
    }

    @Test
    fun monkeyBuildAndParseRoundTrip() {
        val fields = MonkeyFields(
            packageName = "com.example.app",
            eventCount = "500",
            seed = "42",
            throttle = "100",
            verbosity = 2,
            ignoreCrashes = true,
            ignoreTimeouts = true,
            options = listOf(
                MonkeyOption("--pct-touch", "60"),
                MonkeyOption("--ignore-security-exceptions")
            )
        )

        val command = MonkeyCommandCodec.build(fields)
        assertEquals(
            "monkey -p com.example.app -s 42 --throttle 100 -v -v " +
                "--ignore-crashes --ignore-timeouts --pct-touch 60 --ignore-security-exceptions 500",
            command
        )
        assertEquals(fields, MonkeyCommandCodec.parse(command))
    }

    @Test
    fun monkeyBuildWithDefaultsAndEmptyEventCount() {
        assertTrue(MonkeyCommandCodec.isEmpty(MonkeyFields(packageName = "com.example.app")))
        assertEquals(
            "monkey -p com.example.app -v 500",
            MonkeyCommandCodec.build(MonkeyFields(packageName = "com.example.app", eventCount = "500"))
        )
        assertEquals(
            "monkey 1000",
            MonkeyCommandCodec.build(MonkeyFields(eventCount = "1000", verbosity = 0))
        )
    }

    @Test
    fun monkeyStructuredOptionsHandleSwitchesCustomFlagsAndQuotedValues() {
        val fields = MonkeyFields(
            eventCount = "500",
            verbosity = 0,
            options = listOf(
                MonkeyOption("--pct-touch", "60"),
                MonkeyOption("--match-description", "network error"),
                MonkeyOption("--ignore-security-exceptions", "ignored"),
                MonkeyOption("--custom-flag", "x"),
                MonkeyOption(),
                MonkeyOption("")
            )
        )
        val command = MonkeyCommandCodec.build(fields)
        assertEquals(
            "monkey --pct-touch 60 --match-description \"network error\" " +
                "--ignore-security-exceptions --custom-flag x 500",
            command
        )
        assertEquals(
            listOf(
                MonkeyOption("--pct-touch", "60"),
                MonkeyOption("--match-description", "network error"),
                MonkeyOption("--ignore-security-exceptions"),
                MonkeyOption("--custom-flag", "x")
            ),
            MonkeyCommandCodec.parse(command).options
        )
        assertFalse(MonkeyCommandCodec.optionTakesValue("--ignore-security-exceptions"))
        assertTrue(MonkeyCommandCodec.optionTakesValue("--pct-touch"))
        assertTrue(MonkeyCommandCodec.optionTakesValue("--custom-flag"))
    }

    @Test
    fun monkeyOptionCatalogCoversEveryFlagWithLocalizedLabel() {
        assertEquals(34, MonkeyCommandCodec.OPTION_FLAGS.size)
        assertEquals(MonkeyCommandCodec.OPTION_FLAGS.size, MonkeyCommandCodec.OPTION_FLAGS.toSet().size)
        MonkeyCommandCodec.OPTION_FLAGS.forEach { flag ->
            val key = MonkeyCommandCodec.optionLabelKey(flag)
            assertTrue("Missing label key for $flag", key != null)
            val label = "${MyMessageBundle.message(key!!)}：$flag"
            assertEquals(flag, MonkeyCommandCodec.optionFromLabel(label))
        }
        listOf("-p", "-s", "--throttle", "-v", "--ignore-crashes", "--ignore-timeouts").forEach { flag ->
            assertFalse("Dedicated flag $flag should not be an option row", flag in MonkeyCommandCodec.OPTION_FLAGS)
        }
        assertNull(MonkeyCommandCodec.optionLabelKey("--custom-flag"))
        assertEquals("--custom-flag", MonkeyCommandCodec.optionFromLabel("--custom-flag"))
        assertEquals("-c", MonkeyCommandCodec.optionFromLabel("-c"))
    }

    @Test
    fun monkeyFailedOutputDetection() {
        assertTrue(MonkeyCommandCodec.isFailedOutput(""))
        assertTrue(MonkeyCommandCodec.isFailedOutput("** Monkey aborted due to error."))
        assertTrue(MonkeyCommandCodec.isFailedOutput("Error: device not found"))
        org.junit.Assert.assertFalse(
            MonkeyCommandCodec.isFailedOutput("Events injected: 500\n** Monkey finished")
        )
    }

    @Test
    fun contentBuildAndParseRoundTrip() {
        val fields = ContentFields(
            command = ContentCommand.QUERY,
            uri = "content://settings/secure",
            user = "0",
            projection = "name:value",
            where = "name='new_setting'",
            sort = "name ASC",
            binds = listOf(ContentBind("extra", "s", "a b"))
        )
        val command = "content query --uri content://settings/secure --user 0 --projection name:value " +
            "--where \"name='new_setting'\" --sort \"name ASC\" --extra \"extra:s:a b\""
        assertEquals(command, ContentCommandCodec.build(fields))
        assertEquals(fields, ContentCommandCodec.parse(command))
    }

    @Test
    fun contentBindFlagDependsOnSubcommand() {
        val insert = ContentFields(
            command = ContentCommand.INSERT,
            uri = "content://settings/secure",
            binds = listOf(ContentBind("name", "s", "new_setting"), ContentBind("flag", "b", "true"))
        )
        assertEquals(
            "content insert --uri content://settings/secure --bind name:s:new_setting --bind flag:b:true",
            ContentCommandCodec.build(insert)
        )
        assertEquals(insert, ContentCommandCodec.parse(ContentCommandCodec.build(insert)))

        val delete = ContentFields(
            command = ContentCommand.DELETE,
            uri = "content://settings/secure",
            where = "name='new_setting'",
            binds = listOf(ContentBind("key", "s", "value"))
        )
        assertEquals(
            "content delete --uri content://settings/secure --where \"name='new_setting'\" --extra key:s:value",
            ContentCommandCodec.build(delete)
        )
        assertEquals(delete, ContentCommandCodec.parse(ContentCommandCodec.build(delete)))

        val call = ContentFields(
            command = ContentCommand.CALL,
            uri = "content://settings/secure",
            user = "10",
            method = "ping",
            arg = "hello"
        )
        assertEquals(
            "content call --uri content://settings/secure --method ping --arg hello",
            ContentCommandCodec.build(call)
        )
        assertTrue(ContentCommandCodec.isEmpty(ContentFields(command = ContentCommand.QUERY)))
    }

    @Test
    fun permissionBuildAndParseRoundTrip() {
        val fields = PermissionFields(
            action = PermissionAction.REVOKE,
            packageName = "com.example.app",
            permission = "android.permission.CAMERA",
            user = "10"
        )
        val command = "pm revoke --user 10 com.example.app android.permission.CAMERA"
        assertEquals(command, PermissionCommandCodec.build(fields))
        assertEquals(fields, PermissionCommandCodec.parse(command))
        assertTrue(PermissionCommandCodec.isEmpty(PermissionFields()))
    }
    @Test
    fun inputBuildAndParseRoundTrip() {
        val fields = InputFields(
            gesture = InputGesture.SWIPE,
            source = InputSource.TOUCHSCREEN,
            x = "100", y = "200", x2 = "300", y2 = "400", durationMs = "500"
        )
        val command = "input touchscreen swipe 100 200 300 400 500"
        assertEquals(command, InputCommandCodec.build(fields))
        assertEquals(fields, InputCommandCodec.parse(command))
        assertTrue(InputCommandCodec.isEmpty(InputFields()))
    }

    @Test
    fun inputGestureCatalogContainsOnlyGestures() {
        assertEquals(
            listOf("tap", "swipe", "draganddrop", "roll", "motionevent"),
            InputGesture.entries.map { it.subcommand }
        )
    }

    @Test
    fun inputRollAndMotionEventRoundTrip() {
        val roll = InputFields(gesture = InputGesture.ROLL, x = "0", y = "-120")
        assertEquals("input roll 0 -120", InputCommandCodec.build(roll))
        assertEquals(roll, InputCommandCodec.parse("input roll 0 -120"))

        val motion = InputFields(
            gesture = InputGesture.MOTIONEVENT,
            source = InputSource.TOUCHSCREEN,
            action = "MOVE",
            x = "120", y = "340",
            displayId = "2"
        )
        val command = "input touchscreen -d 2 motionevent MOVE 120 340"
        assertEquals(command, InputCommandCodec.build(motion))
        assertEquals(motion, InputCommandCodec.parse(command))
        assertEquals(
            "input motionevent DOWN",
            InputCommandCodec.build(InputFields(gesture = InputGesture.MOTIONEVENT))
        )
    }

    @Test
    fun wmSizeBuildAndParseRoundTrip() {
        val fields = WmFields(
            type = WmCommandType.SIZE, action = WmAction.SET,
            width = "1080", height = "1920", dp = true
        )
        assertEquals("wm size 1080x1920dp", WmCommandCodec.build(fields))
        assertEquals(fields, WmCommandCodec.parse("wm size 1080x1920dp"))
        assertEquals("wm size reset", WmCommandCodec.build(WmFields(type = WmCommandType.SIZE, action = WmAction.RESET)))
        assertEquals("wm size", WmCommandCodec.build(WmFields(type = WmCommandType.SIZE, action = WmAction.QUERY)))
        assertTrue(WmCommandCodec.isEmpty(WmFields(type = WmCommandType.SIZE, action = WmAction.SET)))
        assertEquals("wm dismiss-keyguard",
            WmCommandCodec.build(WmFields(type = WmCommandType.DISMISS_KEYGUARD)))
    }


    @Test
    fun displayTargetRoundTripsForStructuredCommands() {
        val input = InputFields(
            gesture = InputGesture.SWIPE, source = InputSource.TOUCHSCREEN,
            x = "10", y = "20", x2 = "30", y2 = "40", displayId = "2"
        )
        assertEquals("input touchscreen -d 2 swipe 10 20 30 40", InputCommandCodec.build(input))
        assertEquals(input, InputCommandCodec.parse("input touchscreen -d 2 swipe 10 20 30 40"))

        val intent = IntentFields(
            command = IntentCommand.START, action = "com.example.ACTION", displayId = "3"
        )
        assertEquals("am start --display 3 -a com.example.ACTION", IntentCommandCodec.build(intent))
        val parsedIntent = IntentCommandCodec.parse("am start --display 3 -a com.example.ACTION")
        assertEquals("3", parsedIntent.displayId)
        assertEquals("com.example.ACTION", parsedIntent.action)
        assertEquals(
            "am broadcast -a com.example.ACTION",
            IntentCommandCodec.build(IntentFields(command = IntentCommand.BROADCAST, action = "com.example.ACTION", displayId = "3"))
        )

        val deeplink = DeeplinkFields(
            action = "android.intent.action.VIEW", scheme = "demo", host = "host", path = "p",
            queryParams = listOf(DeeplinkQueryParam("q", "1")), displayId = "4"
        )
        assertEquals(
            "am start -a android.intent.action.VIEW --display 4 -d \"demo://host/p?q=1\"",
            DeeplinkCommandCodec.buildCommand(deeplink)
        )
        assertEquals(
            deeplink,
            DeeplinkCommandCodec.parse("am start -a android.intent.action.VIEW --display 4 -d \"demo://host/p?q=1\"")
        )

        val wmSize = WmFields(type = WmCommandType.SIZE, action = WmAction.SET, width = "1080", height = "1920", displayId = "5")
        assertEquals("wm size 1080x1920 -d 5", WmCommandCodec.build(wmSize))
        assertEquals(wmSize, WmCommandCodec.parse("wm size 1080x1920 -d 5"))
        val wmDensity = WmFields(type = WmCommandType.DENSITY, action = WmAction.SET, density = "420", displayId = "5")
        assertEquals("wm density 420 -d 5", WmCommandCodec.build(wmDensity))
        assertEquals(wmDensity, WmCommandCodec.parse("wm density 420 -d 5"))
        assertEquals(
            "wm scaling auto -d 5",
            WmCommandCodec.build(WmFields(type = WmCommandType.SCALING, action = WmAction.SET, scaling = "auto", displayId = "5"))
        )
    }

    @Test
    fun keyInputCommandCodecBuildsAndParsesBothModes() {
        val single = KeyInputFields(
            keys = "4",
            delayMs = "100",
            durationMs = "500",
            displayId = "2",
            options = setOf(KeyEventOption.LONG_PRESS, KeyEventOption.ASYNC)
        )
        val singleCommand = "input -d 2 keyevent --longpress --async --delay 100 --duration 500 4"
        assertEquals(singleCommand, KeyInputCommandCodec.build(single))
        assertEquals(single, KeyInputCommandCodec.parse(singleCommand))
        assertEquals(
            "--longpress --async --delay 100 --duration 500 4",
            KeyInputCommandCodec.arguments(single)
        )
        assertEquals(
            "input keyevent --doubletap 29",
            KeyInputCommandCodec.build(KeyInputFields(keys = "A", options = setOf(KeyEventOption.DOUBLE_TAP))) { "29" }
        )

        val combination = KeyInputFields(
            combination = true,
            keys = "113 29",
            durationMs = "3000",
            displayId = "3"
        )
        val combinationCommand = "input -d 3 keycombination -t 3000 113 29"
        assertEquals(combinationCommand, KeyInputCommandCodec.build(combination))
        assertEquals(combination, KeyInputCommandCodec.parse(combinationCommand))
        assertEquals(
            "-t 3000 113 29",
            KeyInputCommandCodec.arguments(combination)
        )
        assertTrue(KeyInputCommandCodec.isEmpty(KeyInputFields(keys = "  ")))
        assertEquals(KeyInputFields(), KeyInputCommandCodec.parse("input"))
    }

    @Test
    fun keyInputCodecCountsWhitespaceSeparatedKeys() {
        assertEquals(0, KeyInputCommandCodec.keyCount(KeyInputFields(keys = "  ")))
        assertEquals(1, KeyInputCommandCodec.keyCount(KeyInputFields(combination = true, keys = "CTRL_LEFT")))
        assertEquals(2, KeyInputCommandCodec.keyCount(KeyInputFields(combination = true, keys = "CTRL_LEFT A")))
        assertEquals(2, KeyInputCommandCodec.keyCount(KeyInputFields(combination = true, keys = " CTRL_LEFT\t A ")))
        assertEquals(2, KeyInputCommandCodec.MIN_COMBINATION_KEYS)
    }
}
