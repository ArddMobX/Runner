package com.runner.app

import com.runner.app.tools.SystemTools
import com.runner.app.tools.ToolDispatcher
import com.runner.app.util.SharePayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SystemToolsAndShareTest {

    @Test
    fun parseWeekdaySupportsRussianEnglishAndIsoNumbers() {
        assertEquals(Calendar.MONDAY, SystemTools.parseWeekday("mon"))
        assertEquals(Calendar.MONDAY, SystemTools.parseWeekday("ПН"))
        assertEquals(Calendar.MONDAY, SystemTools.parseWeekday("1"))
        assertEquals(Calendar.WEDNESDAY, SystemTools.parseWeekday("среда"))
        assertEquals(Calendar.FRIDAY, SystemTools.parseWeekday("Friday"))
        assertEquals(Calendar.SUNDAY, SystemTools.parseWeekday("7"))
        assertEquals(Calendar.SUNDAY, SystemTools.parseWeekday("вс"))
        assertNull(SystemTools.parseWeekday("funday"))
    }

    @Test
    fun parseAlarmArgsValidatesBoundsAndDeduplicatesDays() {
        val ok = SystemTools.parseAlarmArgs(
            hour = 7,
            minute = 30,
            label = "  Подъём  ",
            rawDays = listOf("пн", "mon", "ср"),
            skipUi = true
        )
        assertTrue(ok.isSuccess)
        val alarm = ok.getOrThrow()
        assertEquals(7, alarm.hour)
        assertEquals(30, alarm.minute)
        assertEquals("Подъём", alarm.label)
        assertEquals(listOf(Calendar.MONDAY, Calendar.WEDNESDAY), alarm.days)

        assertTrue(SystemTools.parseAlarmArgs(24, 0, "", emptyList(), true).isFailure)
        assertTrue(SystemTools.parseAlarmArgs(-1, 0, "", emptyList(), true).isFailure)
        assertTrue(SystemTools.parseAlarmArgs(8, 60, "", emptyList(), true).isFailure)
        assertTrue(SystemTools.parseAlarmArgs(8, 15, "", listOf("invalid_day"), true).isFailure)
    }

    @Test
    fun resolveTimerSecondsHandlesSecondsMinutesAndLimits() {
        assertEquals(90, SystemTools.resolveTimerSeconds(seconds = 90, minutes = null).getOrThrow())
        assertEquals(90, SystemTools.resolveTimerSeconds(seconds = null, minutes = 1.5).getOrThrow())
        assertTrue(SystemTools.resolveTimerSeconds(seconds = 0, minutes = null).isFailure)
        assertTrue(SystemTools.resolveTimerSeconds(seconds = null, minutes = -5.0).isFailure)
        assertTrue(SystemTools.resolveTimerSeconds(seconds = SystemTools.MAX_TIMER_SECONDS + 1, minutes = null).isFailure)
    }

    @Test
    fun normalizeMediaActionMapsAliasesAndRejectsUnknown() {
        assertEquals("toggle", SystemTools.normalizeMediaAction("play-pause"))
        assertEquals("previous", SystemTools.normalizeMediaAction("prev"))
        assertEquals("volume_up", SystemTools.normalizeMediaAction("vol_up"))
        assertEquals("volume_down", SystemTools.normalizeMediaAction("quieter"))
        assertEquals("mute", SystemTools.normalizeMediaAction("MUTE"))
        assertNull(SystemTools.normalizeMediaAction("destroy_speakers"))
    }

    @Test
    fun parseDateTimeMillisParsesIsoAndLocalFormats() {
        val utc = TimeZone.getTimeZone("UTC")
        val local = SystemTools.parseDateTimeMillis("2026-12-21 15:30", timeZone = utc)
        val isoUtc = SystemTools.parseDateTimeMillis("2026-12-21T15:30:00Z", timeZone = utc)
        val isoOffset = SystemTools.parseDateTimeMillis("2026-12-21T18:30:00+03:00", timeZone = utc)
        assertNotNull(local)
        assertEquals(local, isoUtc)
        assertEquals(local, isoOffset)

        assertNotNull(SystemTools.parseDateTimeMillis("2026-12-25", timeZone = utc))
        assertEquals(1_700_000_000_000L, SystemTools.parseDateTimeMillis("1700000000"))
        assertNull(SystemTools.parseDateTimeMillis("завтра вечером"))
    }

    @Test
    fun parseDeviceSettingRequestValidatesAllowlistAndRanges() {
        val vol = SystemTools.parseDeviceSettingRequest("volume_media", "75%").getOrThrow()
        assertEquals("volume_media", vol.key)
        assertEquals(75, vol.percentValue)

        val autoBright = SystemTools.parseDeviceSettingRequest("brightness", "AUTO").getOrThrow()
        assertEquals("auto", autoBright.modeValue)

        val dnd = SystemTools.parseDeviceSettingRequest("do_not_disturb", "приоритет").getOrThrow()
        assertEquals("dnd", dnd.key)
        assertEquals("priority", dnd.modeValue)

        val ringer = SystemTools.parseDeviceSettingRequest("ringer_mode", "вибрация").getOrThrow()
        assertEquals("vibrate", ringer.modeValue)

        assertTrue(SystemTools.parseDeviceSettingRequest("volume_media", "150").isFailure)
        assertTrue(SystemTools.parseDeviceSettingRequest("brightness", "-10").isFailure)
        assertTrue(SystemTools.parseDeviceSettingRequest("dnd", "invalid").isFailure)
        assertTrue(SystemTools.parseDeviceSettingRequest("factory_reset", "now").isFailure)
    }

    @Test
    fun securityPoliciesClassifyMutatingVsReadOnlySystemTools() {
        val mutating = listOf(
            "set_alarm",
            "set_timer",
            "calendar_create_event",
            "media_control",
            "set_device_setting"
        )
        val readOnly = listOf(
            "device_status",
            "calendar_list_events"
        )

        mutating.forEach { name ->
            assertTrue("$name must be in DANGEROUS_OPERATIONS", ToolDispatcher.isCriticalOperation(name))
            assertTrue("$name must be in CORE_TOOL_NAMES", name in ToolDispatcher.CORE_TOOL_NAMES)
        }
        readOnly.forEach { name ->
            assertFalse("$name must stay read-only", ToolDispatcher.isCriticalOperation(name))
            assertTrue("$name must be in CORE_TOOL_NAMES", name in ToolDispatcher.CORE_TOOL_NAMES)
        }
    }

    @Test
    fun sharePayloadComposesTextAndMergesIntoDraftCleanly() {
        assertEquals(
            "Статья\nhttps://example.com",
            SharePayload.composeSharedText("Статья", "https://example.com")
        )
        // Если заголовок уже есть в теле — не дублируем.
        assertEquals(
            "Статья: https://example.com",
            SharePayload.composeSharedText("Статья", "Статья: https://example.com")
        )
        assertEquals("только текст", SharePayload.composeSharedText(null, "  только текст "))

        // Слияние с черновиком
        assertEquals("https://example.com", SharePayload.mergeIntoDraft("", "https://example.com"))
        assertEquals(
            "Переведи это:\n\nhttps://example.com",
            SharePayload.mergeIntoDraft("Переведи это:", "https://example.com")
        )
        // Повторная вставка того же фрагмента не дублирует его.
        assertEquals(
            "Переведи это:\n\nhttps://example.com",
            SharePayload.mergeIntoDraft("Переведи это:\n\nhttps://example.com", "https://example.com")
        )
    }
}
