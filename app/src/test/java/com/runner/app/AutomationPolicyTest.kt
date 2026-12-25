package com.runner.app

import com.runner.app.data.AutomationAction
import com.runner.app.data.AutomationActionType
import com.runner.app.data.AutomationCondition
import com.runner.app.data.AutomationConditionType
import com.runner.app.data.AutomationDeviceSnapshot
import com.runner.app.data.AutomationEvent
import com.runner.app.data.AutomationJsonCodec
import com.runner.app.data.AutomationPolicy
import com.runner.app.data.AutomationRule
import com.runner.app.data.AutomationRunLog
import com.runner.app.data.AutomationRunStatus
import com.runner.app.data.AutomationTrigger
import com.runner.app.data.AutomationTriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AutomationPolicyTest {

    private fun baseSnapshot(
        hour: Int = 10,
        minute: Int = 30,
        dayOfWeekIso: Int = 3,
        isCharging: Boolean = false,
        batteryPercent: Int = 75,
        isWifiConnected: Boolean = true,
        isScreenUnlocked: Boolean = true
    ) = AutomationDeviceSnapshot(
        nowEpochMs = 1_766_600_000_000L,
        hour = hour,
        minute = minute,
        dayOfWeekIso = dayOfWeekIso,
        dateKey = "2026-12-25",
        isCharging = isCharging,
        batteryPercent = batteryPercent,
        isWifiConnected = isWifiConnected,
        isScreenUnlocked = isScreenUnlocked,
        foregroundPackage = "com.google.android.youtube",
        triggerAppName = "YouTube"
    )

    @Test
    fun overnightTimeWindow_evaluatesCorrectlyAcrossMidnight() {
        assertTrue(AutomationPolicy.isInsideTimeWindow(23, 0, 23, 0, 7, 0))
        assertTrue(AutomationPolicy.isInsideTimeWindow(2, 15, 23, 0, 7, 0))
        assertTrue(AutomationPolicy.isInsideTimeWindow(6, 59, 23, 0, 7, 0))
        assertFalse(AutomationPolicy.isInsideTimeWindow(7, 0, 23, 0, 7, 0))
        assertFalse(AutomationPolicy.isInsideTimeWindow(15, 0, 23, 0, 7, 0))
        assertFalse(AutomationPolicy.isInsideTimeWindow(22, 59, 23, 0, 7, 0))

        // Обычное дневное окно 09:00..18:00
        assertTrue(AutomationPolicy.isInsideTimeWindow(9, 0, 9, 0, 18, 0))
        assertTrue(AutomationPolicy.isInsideTimeWindow(17, 59, 9, 0, 18, 0))
        assertFalse(AutomationPolicy.isInsideTimeWindow(18, 0, 9, 0, 18, 0))
        assertFalse(AutomationPolicy.isInsideTimeWindow(8, 59, 9, 0, 18, 0))
    }

    @Test
    fun batteryAndAppTriggers_matchEdgeCrossingAndPackageOrLabel() {
        val lowBatteryRule = AutomationRule(
            id = "r1",
            name = "Low bat",
            trigger = AutomationTrigger(
                type = AutomationTriggerType.BATTERY_LEVEL,
                batteryThreshold = 15,
                batteryDirection = "below"
            )
        )
        // 16 -> 15 пересечение сверху вниз — должно сработать
        assertTrue(
            AutomationPolicy.matchesTrigger(
                lowBatteryRule,
                AutomationEvent(
                    type = AutomationTriggerType.BATTERY_LEVEL,
                    batteryPercent = 15,
                    previousBatteryPercent = 16
                )
            )
        )
        // 15 -> 14 уже ниже порога — не должно спамить повторно
        assertFalse(
            AutomationPolicy.matchesTrigger(
                lowBatteryRule,
                AutomationEvent(
                    type = AutomationTriggerType.BATTERY_LEVEL,
                    batteryPercent = 14,
                    previousBatteryPercent = 15
                )
            )
        )

        val highBatteryRule = lowBatteryRule.copy(
            trigger = lowBatteryRule.trigger.copy(batteryThreshold = 80, batteryDirection = "above")
        )
        assertTrue(
            AutomationPolicy.matchesTrigger(
                highBatteryRule,
                AutomationEvent(
                    type = AutomationTriggerType.BATTERY_LEVEL,
                    batteryPercent = 80,
                    previousBatteryPercent = 79
                )
            )
        )
        assertFalse(
            AutomationPolicy.matchesTrigger(
                highBatteryRule,
                AutomationEvent(
                    type = AutomationTriggerType.BATTERY_LEVEL,
                    batteryPercent = 81,
                    previousBatteryPercent = 80
                )
            )
        )

        val appRule = AutomationRule(
            id = "r2",
            name = "YouTube",
            trigger = AutomationTrigger(
                type = AutomationTriggerType.APP_OPENED,
                packageName = "com.google.android.youtube"
            )
        )
        assertTrue(
            AutomationPolicy.matchesTrigger(
                appRule,
                AutomationEvent(
                    type = AutomationTriggerType.APP_OPENED,
                    packageName = "com.google.android.youtube",
                    appLabel = "YouTube"
                )
            )
        )
        assertFalse(
            AutomationPolicy.matchesTrigger(
                appRule,
                AutomationEvent(
                    type = AutomationTriggerType.APP_OPENED,
                    packageName = "org.telegram.messenger",
                    appLabel = "Telegram"
                )
            )
        )
    }

    @Test
    fun evaluateConditions_checksAllConstraintsAndReturnsFailedCondition() {
        val conditions = listOf(
            AutomationCondition(
                type = AutomationConditionType.TIME_WINDOW,
                startHour = 23,
                startMinute = 0,
                endHour = 7,
                endMinute = 0
            ),
            AutomationCondition(
                type = AutomationConditionType.CHARGING_STATE,
                requireCharging = true
            ),
            AutomationCondition(
                type = AutomationConditionType.BATTERY_RANGE,
                minBattery = 10,
                maxBattery = 90
            ),
            AutomationCondition(
                type = AutomationConditionType.WIFI_REQUIRED,
                requireWifi = true
            )
        )

        val okSnap = baseSnapshot(hour = 1, minute = 0, isCharging = true, batteryPercent = 50, isWifiConnected = true)
        assertTrue(AutomationPolicy.evaluateConditions(conditions, okSnap).passed)

        val noWifiSnap = okSnap.copy(isWifiConnected = false)
        val failRes = AutomationPolicy.evaluateConditions(conditions, noWifiSnap)
        assertFalse(failRes.passed)
        assertEquals(AutomationConditionType.WIFI_REQUIRED, failRes.failedCondition?.type)
    }

    @Test
    fun rateLimits_enforceCooldownAndResetDailyCounterOnNewDate() {
        val now = 1_000_000L
        val rule = AutomationRule(
            id = "r1",
            name = "Rule",
            cooldownSeconds = 60,
            maxRunsPerDay = 2,
            lastTriggeredAt = now - 20_000L,
            runsTodayDate = "2026-12-25",
            runsTodayCount = 1
        )
        val cool = AutomationPolicy.checkRateLimits(rule, now, "2026-12-25")
        assertFalse(cool.allowed)
        assertEquals(AutomationRunStatus.SKIPPED_COOLDOWN, cool.status)
        assertEquals(40L, cool.retryAfterSeconds)

        val hitDaily = rule.copy(lastTriggeredAt = now - 120_000L, runsTodayCount = 2)
        val dailyRes = AutomationPolicy.checkRateLimits(hitDaily, now, "2026-12-25")
        assertFalse(dailyRes.allowed)
        assertEquals(AutomationRunStatus.SKIPPED_DAILY_LIMIT, dailyRes.status)

        // Следующий день — счётчик сбрасывается
        val nextDay = AutomationPolicy.checkRateLimits(hitDaily, now, "2026-12-26")
        assertTrue(nextDay.allowed)
    }

    @Test
    fun renderTemplate_substitutesBuiltInAndExtraVariables() {
        val snap = baseSnapshot(hour = 8, minute = 5, batteryPercent = 42, isCharging = true)
        val rendered = AutomationPolicy.renderTemplate(
            "Время {{time}} ({{date}}), заряд {{battery}}%, app={{app}}, extra={{custom}}, unknown={{nope}}",
            snap,
            extras = mapOf("custom" to "ok")
        )
        assertEquals(
            "Время 08:05 (2026-12-25), заряд 42%, app=YouTube, extra=ok, unknown={{nope}}",
            rendered
        )
    }

    @Test
    fun nextScheduleTriggerMillis_skipsPastTimeAndNonMatchingWeekdays() {
        val utc = ZoneId.of("UTC")
        // 2026-12-25 is Friday (dayOfWeek = 5), 09:00 UTC
        val fridayMorning = ZonedDateTime.of(2026, 12, 25, 9, 0, 0, 0, utc)
        // Хотим 08:00 только по будням (Пн..Пт) -> должен выбрать понедельник 2026-12-28 08:00 UTC!
        val nextMs = AutomationPolicy.nextScheduleTriggerMillis(
            hour = 8,
            minute = 0,
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            nowEpochMs = fridayMorning.toInstant().toEpochMilli(),
            zoneId = utc
        )
        val nextZdt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextMs), utc)
        assertEquals(2026, nextZdt.year)
        assertEquals(12, nextZdt.monthValue)
        assertEquals(28, nextZdt.dayOfMonth)
        assertEquals(8, nextZdt.hour)
        assertEquals(0, nextZdt.minute)
    }

    @Test
    fun jsonCodec_roundTripsRulesAndLogsLosslessly() {
        val rule = AutomationRule(
            id = "rule-42",
            name = "Night DND",
            description = "Test rule",
            enabled = true,
            trigger = AutomationTrigger(
                type = AutomationTriggerType.SCHEDULE,
                hour = 23,
                minute = 15,
                daysOfWeek = setOf(1, 3, 5)
            ),
            conditions = listOf(
                AutomationCondition(
                    type = AutomationConditionType.BATTERY_RANGE,
                    minBattery = 20,
                    maxBattery = 95
                )
            ),
            actions = listOf(
                AutomationAction(
                    id = "a1",
                    type = AutomationActionType.DEVICE_SETTING,
                    settingKey = "dnd",
                    settingValue = "priority"
                ),
                AutomationAction(
                    id = "a2",
                    type = AutomationActionType.CALL_MCP_TOOL,
                    mcpToolName = "mcp__ha__turn_off",
                    mcpArgsJson = """{"entity":"light.room"}"""
                )
            ),
            cooldownSeconds = 180,
            maxRunsPerDay = 5,
            createdAt = 123456789L
        )

        val encoded = AutomationJsonCodec.encodeRules(listOf(rule))
        val decoded = AutomationJsonCodec.decodeRules(encoded)
        assertEquals(1, decoded.size)
        assertEquals(rule, decoded.first())

        val log = AutomationRunLog(
            id = "log-1",
            ruleId = "rule-42",
            ruleName = "Night DND",
            timestampMs = 999999L,
            triggerSummary = "Schedule",
            status = AutomationRunStatus.SUCCESS,
            summary = "DND set",
            durationMs = 45L
        )
        val decodedLogs = AutomationJsonCodec.decodeLogs(AutomationJsonCodec.encodeLogs(listOf(log)))
        assertEquals(listOf(log), decodedLogs)
    }

    @Test
    fun validateRule_catchesMissingNameActionsAndTriggerFields() {
        val valid = AutomationRule(
            id = "ok",
            name = "Valid",
            trigger = AutomationTrigger(type = AutomationTriggerType.MANUAL),
            actions = listOf(
                AutomationAction(type = AutomationActionType.NOTIFY, title = "Hi", text = "Body")
            )
        )
        assertNull(AutomationPolicy.validateRule(valid))
        assertNotNull(AutomationPolicy.validateRule(valid.copy(name = "  ")))
        assertNotNull(AutomationPolicy.validateRule(valid.copy(actions = emptyList())))
        assertNotNull(
            AutomationPolicy.validateRule(
                valid.copy(trigger = AutomationTrigger(type = AutomationTriggerType.APP_OPENED, packageName = ""))
            )
        )
    }
}
