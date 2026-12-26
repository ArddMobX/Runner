package com.runner.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.runner.app.MainActivity
import com.runner.app.R
import com.runner.app.data.AutomationRule
import com.runner.app.data.AutomationStore
import com.runner.app.util.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Ярлыки автоматизаций на рабочем столе Android (Pinned Shortcuts).
 *
 * Каждый ярлык подписывается локальным секретом установки, чтобы сторонние
 * приложения не могли подделать Intent на запуск произвольного правила.
 */
object AutomationShortcuts {

    const val ACTION_RUN_SHORTCUT_RULE = "com.runner.app.action.RUN_SHORTCUT_RULE"
    const val EXTRA_SHORTCUT_RULE_ID = "extra_shortcut_rule_id"
    const val EXTRA_SHORTCUT_TOKEN = "extra_shortcut_token"

    private const val PREFS_NAME = "runner_automation_shortcuts"
    private const val KEY_SECRET = "shortcut_secret"

    fun pinRuleShortcut(context: Context, rule: AutomationRule): Boolean {
        val appCtx = context.applicationContext
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(appCtx)) {
            return false
        }
        val intent = Intent(appCtx, MainActivity::class.java).apply {
            action = ACTION_RUN_SHORTCUT_RULE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SHORTCUT_RULE_ID, rule.id)
            putExtra(EXTRA_SHORTCUT_TOKEN, signRuleId(appCtx, rule.id))
        }
        val shortLabel = rule.name.trim().ifBlank { tr("Автоматизация", "Automation") }.take(24)
        val longLabel = rule.name.trim().ifBlank { shortLabel }.take(48)

        val shortcut = ShortcutInfoCompat.Builder(appCtx, "runner_auto_${rule.id}")
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithResource(appCtx, R.drawable.ic_qs_runner))
            .setIntent(intent)
            .build()

        return runCatching {
            ShortcutManagerCompat.requestPinShortcut(appCtx, shortcut, null)
        }.getOrDefault(false)
    }

    /** Проверяет подпись Intent-а ярлыка и возвращает ID правила, если запуск легитимен. */
    fun extractVerifiedRuleId(context: Context, intent: Intent?): String? {
        if (intent?.action != ACTION_RUN_SHORTCUT_RULE) return null
        val ruleId = intent.getStringExtra(EXTRA_SHORTCUT_RULE_ID)?.trim().orEmpty()
        val token = intent.getStringExtra(EXTRA_SHORTCUT_TOKEN)?.trim().orEmpty()
        if (ruleId.isEmpty() || token.isEmpty()) return null
        val expected = signRuleId(context.applicationContext, ruleId)
        val valid = MessageDigest.isEqual(
            token.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
        return if (valid) ruleId else null
    }

    private fun signRuleId(context: Context, ruleId: String): String {
        val secret = getOrCreateSecret(context)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$secret:$ruleId".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun getOrCreateSecret(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_SECRET, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val fresh = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_SECRET, fresh).apply()
        return fresh
    }
}

/**
 * Плитка быстрых настроек Android (Quick Settings Tile) для запуска привязанного правила автоматизации.
 *
 * Работает отдельно от основной плитки ассистента ([RunnerTileService]): пользователь
 * назначает любое правило из раздела «Автоматизации» и запускает его в 1 тап из шторки.
 */
class AutomationTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisual()
    }

    override fun onClick() {
        super.onClick()
        val appCtx = applicationContext
        val rule = AutomationStore.get(appCtx).getQuickTileRule()
        if (rule == null) {
            showToast(tr("Сначала назначьте правило на плитку в разделе /auto", "Bind a rule to this tile in /auto first"))
            refreshTileVisual()
            return
        }
        val runAction = Runnable {
            tileScope.launch {
                val log = AutomationRuntime.runRuleManually(
                    context = appCtx,
                    ruleId = rule.id,
                    bypassConditions = true,
                    bypassRateLimits = true
                )
                val msg = if (log != null) {
                    "${rule.name}: ${log.summary}"
                } else {
                    tr("Правило не найдено", "Rule not found")
                }
                showToast(msg)
            }
        }
        if (isLocked) {
            unlockAndRun(runAction)
        } else {
            runAction.run()
        }
    }

    private fun refreshTileVisual() {
        val tile = qsTile ?: return
        val rule = AutomationStore.get(applicationContext).getQuickTileRule()
        if (rule != null) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = rule.name.take(24)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = tr("Запустить", "Run rule")
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = tr("Автоматизация", "Automation")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = tr("Не назначено", "Not bound")
            }
        }
        tile.updateTile()
    }

    private fun showToast(text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(applicationContext, text.take(120), Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun requestTileUpdate(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                requestListeningState(appCtx, ComponentName(appCtx, AutomationTileService::class.java))
            }
        }
    }
}
