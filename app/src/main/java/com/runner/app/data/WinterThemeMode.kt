package com.runner.app.data

import java.util.Calendar

/**
 * Режим сезонного зимнего оформления интерфейса Runner.
 * - [AUTO] — включается автоматически в декабре и январе.
 * - [ON] — включено всегда.
 * - [OFF] — полностью выключено (нулевая нагрузка на рендер).
 */
enum class WinterThemeMode(val code: String) {
    OFF("off"),
    AUTO("auto"),
    ON("on");

    companion object {
        fun fromCode(raw: String?): WinterThemeMode =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
    }
}

/**
 * Pure-Kotlin проверка активности зимнего оформления (напрямую покрывается JVM-тестами).
 */
object WinterThemePolicy {
    fun currentMonthOneBased(): Int = Calendar.getInstance().get(Calendar.MONTH) + 1

    fun isActive(
        mode: WinterThemeMode,
        monthOneBased: Int = currentMonthOneBased()
    ): Boolean = when (mode) {
        WinterThemeMode.OFF -> false
        WinterThemeMode.ON -> true
        WinterThemeMode.AUTO -> monthOneBased == 12 || monthOneBased == 1
    }
}
