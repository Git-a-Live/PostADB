package com.gitalive.domain

import org.junit.Assert.assertEquals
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
            query = "id=1&from=test"
        )

        val command = DeeplinkCommandCodec.buildCommand(fields)
        assertEquals("am start -a android.intent.action.VIEW -d \"demo://open.example.com/detail/1?id=1&from=test\"", command)
        assertEquals(fields, DeeplinkCommandCodec.parse(command))
    }

    @Test
    fun deeplinkBuildUriToleratesTrailingSchemeAndLeadingSeparators() {
        val uri = DeeplinkCommandCodec.buildUri(
            DeeplinkFields(scheme = "demo://", host = "host", path = "/path", query = "?q=1")
        )
        assertEquals("demo://host/path?q=1", uri)
    }

    @Test
    fun deeplinkEmptyFieldsProduceEmptyCommand() {
        assertTrue(DeeplinkCommandCodec.buildCommand(DeeplinkFields(action = "android.intent.action.VIEW")).isEmpty())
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
            options = "--pct-touch 60 --ignore-security-exceptions"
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
    fun monkeyFailedOutputDetection() {
        assertTrue(MonkeyCommandCodec.isFailedOutput(""))
        assertTrue(MonkeyCommandCodec.isFailedOutput("** Monkey aborted due to error."))
        assertTrue(MonkeyCommandCodec.isFailedOutput("Error: device not found"))
        org.junit.Assert.assertFalse(
            MonkeyCommandCodec.isFailedOutput("Events injected: 500\n** Monkey finished")
        )
    }
}
