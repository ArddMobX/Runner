package com.runner.app.ui
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.ApiKeyPoolPolicy
import com.runner.app.data.KeyRotationMode
import com.runner.app.data.LocalEndpointPolicy
import com.runner.app.data.ProviderFallbackPolicy
import com.runner.app.data.ProviderStore
import com.runner.app.data.RateLimitStore
import com.runner.app.ui.components.BrandLogoOrMonogram
import com.runner.app.ui.components.ProviderLogos
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.util.PluralUtils
import com.runner.app.util.UrlSanitizer
import com.runner.app.util.tr
import com.runner.app.ui.components.RunnerIcons

/**
 * Редактирование одного провайдера: имя, Base URL, ключ и список моделей,
 * полученный из GET /models.
 */
@Composable
fun ProviderEditScreen(
    viewModel: MainViewModel,
    providerId: String,
    onDeleted: () -> Unit
) {
    val providers by viewModel.providers.collectAsState()
    val loadingFor by viewModel.modelsLoadingFor.collectAsState()
    val activeProviderId by viewModel.activeProviderId.collectAsState()
    val providerCooldowns by RateLimitStore.cooldowns.collectAsState()
    val modelCooldowns by RateLimitStore.modelCooldowns.collectAsState()
    val keyCooldowns by RateLimitStore.keyCooldowns.collectAsState()

    val provider = providers.firstOrNull { it.id == providerId } ?: return
    val context = LocalContext.current
    val nowMs = System.currentTimeMillis()

    var name by remember(providerId) { mutableStateOf(provider.name) }
    var baseUrl by remember(providerId) { mutableStateOf(provider.baseUrl) }
    var apiKey by remember(providerId) { mutableStateOf(provider.apiKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var showAddKeysBox by remember(providerId) { mutableStateOf(false) }
    var bulkKeysDraft by remember(providerId) { mutableStateOf("") }
    val status = remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val isActive = provider.id == activeProviderId
    val isDirty = name != provider.name || baseUrl != provider.baseUrl || apiKey != provider.apiKey
    val isLoadingModels = loadingFor == provider.id
    val isLocalDraft = LocalEndpointPolicy.isLocalOrLanUrl(UrlSanitizer.sanitizeBaseUrl(baseUrl))

    fun persistDraft(): Pair<String, String> {
        val cleanUrl = UrlSanitizer.sanitizeBaseUrl(baseUrl)
        val cleanKey = apiKey.trim()
        val cleanName = name.trim().ifBlank { tr("Без названия", "Untitled") }
        val mergedKeys = LinkedHashSet<String>().apply {
            if (cleanKey.isNotEmpty()) add(cleanKey)
            provider.extraApiKeys.forEach { extra ->
                val trimmed = extra.trim()
                if (trimmed.isNotEmpty()) add(trimmed)
            }
        }.toList()
        val resolvedPrimary = mergedKeys.firstOrNull().orEmpty()
        val resolvedExtras = mergedKeys.drop(1).take(ApiKeyPoolPolicy.MAX_EXTRA_KEYS)
        viewModel.saveProvider(
            provider.copy(
                name = cleanName,
                baseUrl = cleanUrl,
                apiKey = resolvedPrimary,
                extraApiKeys = resolvedExtras
            )
        )
        name = cleanName
        baseUrl = cleanUrl
        apiKey = resolvedPrimary
        return cleanUrl to resolvedPrimary
    }

    val providerLogo = remember(provider.id, name, baseUrl) {
        ProviderLogos.forProvider(provider.id, name, baseUrl)
    }
    val providerMonogram = remember(name, baseUrl) {
        ProviderLogos.monogramFor(providerName = name, baseUrl = baseUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingsCard {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RunnerShapes.small)
                            .background(
                                if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            .border(
                                BorderStroke(
                                    1.dp,
                                    if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                ),
                                RunnerShapes.small
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        BrandLogoOrMonogram(
                            logo = providerLogo,
                            monogram = providerMonogram,
                            tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            iconSize = 19.dp,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = name.ifBlank { tr("Провайдер", "Provider") },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isActive) {
                                tr("Активный провайдер", "Active provider")
                            } else {
                                tr("Настройка провайдера", "Provider settings")
                            },
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption
                        )
                    }

                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(StatusSuccess.copy(alpha = 0.12f))
                                .border(BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.25f)), RunnerShapes.tiny)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = tr("Активен", "Active"),
                                color = StatusSuccess,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = tr("Готовые шаблоны", "Presets"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderStore.PRESETS.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(
                                    BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    ),
                                    RunnerShapes.small
                                )
                                .clickable {
                                    name = preset.name
                                    baseUrl = preset.baseUrl
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = preset.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                FieldLabel(tr("Название", "Name"))
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RunnerShapes.small,
                    colors = providerFieldColors()
                )

                Spacer(modifier = Modifier.height(14.dp))
                FieldLabel(tr("Base URL (адрес API)", "Base URL"))
                TextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text("https://api.groq.com/openai/v1", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.label)
                    },
                    singleLine = true,
                    shape = RunnerShapes.small,
                    colors = providerFieldColors()
                )

                Spacer(modifier = Modifier.height(14.dp))
                FieldLabel(
                    if (isLocalDraft) tr("API-ключ (необязательно)", "API key (optional)")
                    else tr("API-ключ", "API key")
                )
                TextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        val isGemini = provider.id.contains("gemini", ignoreCase = true) || name.contains("gemini", ignoreCase = true)
                        val keyPlaceholder = when {
                            isLocalDraft -> tr("Для локального сервера можно оставить пустым", "Optional for local server")
                            isGemini -> "AIzaSy…"
                            provider.id.contains("anthropic", ignoreCase = true) -> "sk-ant-…"
                            provider.id.contains("openrouter", ignoreCase = true) -> "sk-or-…"
                            provider.id.contains("groq", ignoreCase = true) -> "gsk_…"
                            provider.id.contains("huggingface", ignoreCase = true) -> "hf_…"
                            provider.id.contains("openai", ignoreCase = true) -> "sk-…"
                            else -> tr("Введите API-ключ…", "Enter API key…")
                        }
                        Text(keyPlaceholder, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.label)
                    },
                    singleLine = true,
                    visualTransformation = if (keyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                imageVector = if (keyVisible) {
                                    RunnerIcons.VisibilityOff
                                } else {
                                    RunnerIcons.Visibility
                                },
                                contentDescription = if (keyVisible) {
                                    tr("Скрыть ключ", "Hide key")
                                } else {
                                    tr("Показать ключ", "Show key")
                                },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    },
                    shape = RunnerShapes.small,
                    colors = providerFieldColors()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isLocalDraft) {
                        tr(
                            "Локальный / LAN сервер: API-ключ не обязателен. Для ПК в домашней Wi-Fi сети укажите его IP (например http://192.168.1.50:11434/v1).",
                            "Local / LAN server: API key is optional. For a PC on your Wi-Fi network, enter its LAN IP (e.g. http://192.168.1.50:11434/v1)."
                        )
                    } else {
                        tr(
                            "Ключ хранится в зашифрованном виде через Android Keystore и не покидает устройство.",
                            "Encrypted with Android Keystore and never leaves your device."
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 15.sp
                )

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            val (cleanUrl, cleanKey) = persistDraft()
                            status.value = tr("Сохранено", "Saved")
                            // Подгружаем список моделей только после явного сохранения URL (и ключа для облака),
                            // чтобы при вводе нового ключа он не уходил на старый Base URL.
                            if (cleanUrl.isNotBlank() && (cleanKey.isNotBlank() || LocalEndpointPolicy.isLocalOrLanUrl(cleanUrl))) {
                                viewModel.fetchModels(provider.id, cleanUrl, cleanKey) { status.value = it }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        enabled = isDirty,
                        shape = RunnerShapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            disabledContentColor = MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Text(tr("Сохранить", "Save"), fontSize = TypeScale.label, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                    }

                    if (!isActive) {
                        OutlinedButton(
                            onClick = {
                                val wasDirty = isDirty
                                val savedCreds = if (wasDirty) persistDraft() else null
                                viewModel.selectProvider(provider.id)
                                status.value = if (wasDirty) {
                                    tr("Сохранено и выбрано активным", "Saved and set as active")
                                } else {
                                    tr("Провайдер стал активным", "Set as active provider")
                                }
                                if (savedCreds != null) {
                                    val (cleanUrl, cleanKey) = savedCreds
                                    val canFetch = cleanUrl.isNotBlank() &&
                                        (cleanKey.isNotBlank() || LocalEndpointPolicy.isLocalOrLanUrl(cleanUrl))
                                    if (canFetch && provider.models.isEmpty()) {
                                        viewModel.fetchModels(provider.id, cleanUrl, cleanKey) { status.value = it }
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            shape = RunnerShapes.small,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Text(
                                text = tr("Сделать активным", "Set as active"),
                                fontSize = TypeScale.label,
                                lineHeight = 15.sp,
                                maxLines = 2,
                                softWrap = true,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                status.value?.let { message ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.caption)
                }
            }
        }

        // --- Пул API-ключей провайдера (ротация при 429/401/402 или по кругу) ---
        if (!isLocalDraft || provider.allApiKeys.isNotEmpty()) SettingsCard {
            val allKeys = provider.allApiKeys
            val maxKeys = 1 + ApiKeyPoolPolicy.MAX_EXTRA_KEYS
            val providerActiveCooldownsCount =
                (if (providerCooldowns[provider.id]?.isActive(nowMs) == true) 1 else 0) +
                    keyCooldowns.values.count { it.providerId == provider.id && it.isActive(nowMs) } +
                    modelCooldowns.values.count { it.providerId == provider.id && it.isActive(nowMs) }

            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Пул API-ключей", "API key pool"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (allKeys.size <= 1) {
                                tr(
                                    "Запасные ключи для обхода лимитов 429 и ротации",
                                    "Backup keys for bypassing 429 limits and rotation"
                                )
                            } else {
                                tr(
                                    "Ключей в пуле: ${allKeys.size} из $maxKeys",
                                    "${allKeys.size} of $maxKeys keys in pool"
                                )
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                    if (allKeys.size > 1) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${allKeys.size}×",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    if (allKeys.size < maxKeys) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.small)
                                .background(
                                    if (showAddKeysBox) MaterialTheme.colorScheme.surfaceContainerHighest
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                )
                                .clickable { showAddKeysBox = !showAddKeysBox }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (showAddKeysBox) tr("Скрыть", "Hide") else tr("+ Добавить", "+ Add"),
                                color = if (showAddKeysBox) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.primary,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (allKeys.size > 1) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            KeyRotationMode.FAILOVER to tr("При сбое", "On failure"),
                            KeyRotationMode.ROUND_ROBIN to tr("По кругу", "Round-robin")
                        ).forEach { (mode, label) ->
                            val selected = provider.keyRotationMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RunnerShapes.small)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceContainer
                                    )
                                    .border(
                                        BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                        ),
                                        RunnerShapes.small
                                    )
                                    .clickable {
                                        if (isDirty) persistDraft()
                                        viewModel.setKeyRotationMode(provider.id, mode)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.caption,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (provider.keyRotationMode == KeyRotationMode.ROUND_ROBIN) {
                            tr(
                                "Запросы распределяются по кругу между живыми ключами — суммарный RPM выше.",
                                "Requests rotate across all healthy keys to multiply effective RPM."
                            )
                        } else {
                            tr(
                                "Держит ключ #1 (лучше для кэша промпта) и мгновенно переключается при 429/401/402.",
                                "Keeps key #1 (better for prompt cache) and rotates instantly on 429/401/402."
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.micro,
                        lineHeight = 14.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        allKeys.forEachIndexed { index, keyValue ->
                            val isPrimaryKey = index == 0
                            val fp = ApiKeyPoolPolicy.fingerprint(keyValue)
                            val keyWidePause = keyCooldowns[RateLimitStore.keyCooldownKey(provider.id, fp)]
                                ?.takeIf { it.isActive(nowMs) }
                            val keyModelPause = modelCooldowns.values
                                .filter { it.providerId == provider.id && it.keyFingerprint == fp && it.isActive(nowMs) }
                                .maxByOrNull { it.untilMillis }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RunnerShapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .border(
                                        BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                        RunnerShapes.small
                                    )
                                    .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RunnerShapes.tiny)
                                        .background(
                                            if (isPrimaryKey) StatusSuccess.copy(alpha = 0.14f)
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "#${index + 1}",
                                        color = if (isPrimaryKey) StatusSuccess else MaterialTheme.colorScheme.primary,
                                        fontSize = TypeScale.micro,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ApiKeyPoolPolicy.maskKey(keyValue),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = TypeScale.caption,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    when {
                                        keyWidePause != null -> {
                                            val sec = ((keyWidePause.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                                            Text(
                                                text = tr(
                                                    "Пауза ~${sec} с · ${keyWidePause.reason}",
                                                    "Cooldown ~${sec}s · ${keyWidePause.reason}"
                                                ),
                                                color = StatusWarning,
                                                fontSize = TypeScale.micro,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        keyModelPause != null -> {
                                            val sec = ((keyModelPause.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                                            Text(
                                                text = tr(
                                                    "Пауза ~${sec} с · ${formatModelName(keyModelPause.modelId)} (${keyModelPause.reason})",
                                                    "Cooldown ~${sec}s · ${formatModelName(keyModelPause.modelId)} (${keyModelPause.reason})"
                                                ),
                                                color = StatusWarning,
                                                fontSize = TypeScale.micro,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        isPrimaryKey -> {
                                            Text(
                                                text = tr("Основной", "Primary"),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = TypeScale.micro
                                            )
                                        }
                                    }
                                }

                                if (!isPrimaryKey) {
                                    IconButton(
                                        onClick = {
                                            if (isDirty) persistDraft()
                                            viewModel.promoteApiKey(provider.id, keyValue)
                                            apiKey = keyValue
                                            status.value = tr(
                                                "Основной ключ обновлён (${ApiKeyPoolPolicy.maskKey(keyValue)})",
                                                "Primary key updated (${ApiKeyPoolPolicy.maskKey(keyValue)})"
                                            )
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = RunnerIcons.ArrowUpward,
                                            contentDescription = tr("Сделать основным", "Set as primary"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isDirty) persistDraft()
                                            viewModel.removeApiKey(provider.id, keyValue)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = RunnerIcons.Close,
                                            contentDescription = tr("Удалить ключ", "Remove key"),
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showAddKeysBox) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TextField(
                        value = bulkKeysDraft,
                        onValueChange = { bulkKeysDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        placeholder = {
                            Text(
                                text = tr(
                                    "Вставьте один или несколько ключей (по одному на строку)…",
                                    "Paste one or more keys (one per line)…"
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption
                            )
                        },
                        shape = RunnerShapes.small,
                        colors = providerFieldColors()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (isDirty) persistDraft()
                                val added = viewModel.addApiKeys(provider.id, bulkKeysDraft)
                                if (added > 0) {
                                    val updatedProvider = viewModel.providers.value.firstOrNull { it.id == provider.id }
                                    if (updatedProvider != null && apiKey != updatedProvider.apiKey) {
                                        apiKey = updatedProvider.apiKey
                                    }
                                    bulkKeysDraft = ""
                                    showAddKeysBox = false
                                    Toast.makeText(
                                        context,
                                        tr("Добавлено ключей: $added", "Added $added key(s)"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        tr(
                                            "Новые ключи не добавлены (дубликаты или лимит пула)",
                                            "No new keys added (duplicates or pool limit reached)"
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = bulkKeysDraft.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 40.dp),
                            shape = RunnerShapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = tr("Добавить в пул", "Add to pool"),
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (providerActiveCooldownsCount > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        thickness = 0.5.dp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.clearCooldownsForProvider(provider.id) }
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Refresh,
                            contentDescription = null,
                            tint = StatusWarning,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr(
                                "Сбросить паузы провайдера ($providerActiveCooldownsCount)",
                                "Reset provider cooldowns ($providerActiveCooldownsCount)"
                            ),
                            color = StatusWarning,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        SettingsCard {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Модели", "Models"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = tr(
                                "${PluralUtils.models(provider.models.size)} в списке",
                                if (provider.models.size == 1) "1 model available" else "${provider.models.size} models available"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                    IconButton(
                        onClick = {
                            val cleanUrl = UrlSanitizer.sanitizeBaseUrl(baseUrl)
                            val cleanKey = apiKey.trim()
                            viewModel.fetchModels(provider.id, cleanUrl, cleanKey) { status.value = it }
                        },
                        enabled = !isLoadingModels
                    ) {
                        if (isLoadingModels) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(17.dp),
                                strokeWidth = 1.8.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = RunnerIcons.Refresh,
                                contentDescription = tr("Загрузить список", "Refresh models"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (provider.models.isEmpty()) {
                    Text(
                        text = if (isLoadingModels) {
                            tr("Загружаю список моделей…", "Loading models…")
                        } else {
                            tr(
                                "Список пуст. Нажмите «Сохранить» или кнопку обновления, " +
                                        "чтобы загрузить список моделей.",
                                "No models yet. Tap Save or refresh to fetch the model list."
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp
                    )
                } else {
                    if (provider.models.size > 1 || provider.fallbackModels.isNotEmpty()) {
                        val isCustomFallback = provider.fallbackModels.isNotEmpty()
                        val autoPreview = remember(
                            provider.id,
                            provider.baseUrl,
                            provider.models,
                            provider.selectedModel,
                            provider.fallbackModels
                        ) {
                            if (isCustomFallback) {
                                emptyList()
                            } else {
                                ProviderFallbackPolicy.orderedBackupModelsForProvider(
                                    provider = provider,
                                    currentModel = provider.activeModel,
                                    maxCandidates = 3
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RunnerShapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(
                                    BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                    RunnerShapes.small
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("Резерв при 429 / 503", "Backup on 429 / 503"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.caption,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCustomFallback) {
                                    Text(
                                        text = tr("Сбросить в Авто", "Reset to Auto"),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = TypeScale.micro,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RunnerShapes.tiny)
                                            .clickable {
                                                if (isDirty) persistDraft()
                                                viewModel.clearFallbackModels(provider.id)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(RunnerShapes.tiny)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = tr("Авто", "Auto"),
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = TypeScale.micro,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            if (!isCustomFallback) {
                                if (autoPreview.isNotEmpty()) {
                                    Text(
                                        text = autoPreview.joinToString(" → ") { formatModelName(it) },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = TypeScale.micro,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 15.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = tr(
                                            "Нажмите «+» у модели ниже, чтобы задать свой порядок.",
                                            "Tap '+' on a model below to set a custom order."
                                        ),
                                        color = MaterialTheme.colorScheme.outline,
                                        fontSize = TypeScale.micro,
                                        lineHeight = 14.sp
                                    )
                                } else {
                                    Text(
                                        text = tr(
                                            "Авто-подбор не нашёл подходящих резервных моделей. Выберите вручную кнопкой «+» ниже.",
                                            "Auto-selection found no matching backup models. Pick manually with '+' below."
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = TypeScale.micro,
                                        lineHeight = 14.sp
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    provider.fallbackModels.forEachIndexed { index, fallbackId ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RunnerShapes.tiny)
                                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                                .padding(start = 7.dp, end = 2.dp, top = 3.dp, bottom = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RunnerShapes.tiny)
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "#${index + 1}",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = TypeScale.micro,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = formatModelName(fallbackId),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = TypeScale.micro,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (provider.fallbackModels.size > 1) {
                                                IconButton(
                                                    onClick = {
                                                        if (isDirty) persistDraft()
                                                        viewModel.moveFallbackModel(provider.id, fallbackId, -1)
                                                    },
                                                    enabled = index > 0,
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = RunnerIcons.ArrowUpward,
                                                        contentDescription = tr("Выше", "Move up"),
                                                        tint = if (index > 0) MaterialTheme.colorScheme.onSurfaceVariant
                                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        if (isDirty) persistDraft()
                                                        viewModel.moveFallbackModel(provider.id, fallbackId, +1)
                                                    },
                                                    enabled = index < provider.fallbackModels.lastIndex,
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = RunnerIcons.ArrowDownward,
                                                        contentDescription = tr("Ниже", "Move down"),
                                                        tint = if (index < provider.fallbackModels.lastIndex) MaterialTheme.colorScheme.onSurfaceVariant
                                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (isDirty) persistDraft()
                                                    viewModel.toggleFallbackModel(provider.id, fallbackId)
                                                },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(
                                                    imageVector = RunnerIcons.Close,
                                                    contentDescription = tr("Убрать из резерва", "Remove from backup"),
                                                    tint = MaterialTheme.colorScheme.outline,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RunnerShapes.small)
                    ) {
                        LazyColumn {
                            items(provider.models, key = { it.id }) { model ->
                                val isSelected = model.id == provider.selectedModel
                                val modelNorm = RateLimitStore.normalizeModelId(model.id)
                                val fallbackIndex = provider.fallbackModels.indexOfFirst {
                                    RateLimitStore.normalizeModelId(it) == modelNorm
                                }
                                val activeModelCooldown = modelCooldowns[RateLimitStore.modelKey(provider.id, model.id)]
                                    ?.takeIf { it.isActive(nowMs) }
                                    ?: modelCooldowns.values
                                        .filter {
                                            it.providerId == provider.id &&
                                                RateLimitStore.normalizeModelId(it.modelId) == modelNorm &&
                                                it.isActive(nowMs)
                                        }
                                        .maxByOrNull { it.untilMillis }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (isDirty) persistDraft()
                                            viewModel.selectModel(provider.id, model.id)
                                            status.value = tr("Модель: ${model.id}", "Model: ${model.id}")
                                        }
                                        .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = model.label,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            fontSize = TypeScale.caption,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (model.name.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(1.dp))
                                            Text(
                                                text = model.id,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = TypeScale.micro,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (activeModelCooldown != null) {
                                            val remainingSec = ((activeModelCooldown.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                                            val keyHint = activeModelCooldown.keyMasked
                                                .takeIf { it.isNotEmpty() && provider.allApiKeys.size > 1 }
                                                ?.let { " · $it" }
                                                .orEmpty()
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = tr(
                                                    "Пауза ~${remainingSec} с · ${activeModelCooldown.reason}$keyHint",
                                                    "Cooldown ~${remainingSec}s · ${activeModelCooldown.reason}$keyHint"
                                                ),
                                                color = StatusWarning,
                                                fontSize = TypeScale.micro,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    model.contextBadge?.let { badge ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RunnerShapes.tiny)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .padding(horizontal = 5.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = badge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = TypeScale.micro,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }

                                    if (!isSelected && provider.models.size > 1) {
                                        val isBackup = fallbackIndex >= 0
                                        Box(
                                            modifier = Modifier
                                                .clip(RunnerShapes.tiny)
                                                .background(
                                                    if (isBackup) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                                )
                                                .border(
                                                    BorderStroke(
                                                        0.5.dp,
                                                        if (isBackup) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                                    ),
                                                    RunnerShapes.tiny
                                                )
                                                .clickable {
                                                    if (isDirty) persistDraft()
                                                    val toggled = viewModel.toggleFallbackModel(provider.id, model.id)
                                                    if (!toggled) {
                                                        Toast.makeText(
                                                            context,
                                                            tr(
                                                                "Можно выбрать до ${ProviderFallbackPolicy.MAX_CUSTOM_FALLBACK_MODELS} резервных моделей",
                                                                "Up to ${ProviderFallbackPolicy.MAX_CUSTOM_FALLBACK_MODELS} backup models allowed"
                                                            ),
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                                .padding(horizontal = 6.dp, vertical = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isBackup) {
                                                Text(
                                                    text = "#${fallbackIndex + 1}",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = TypeScale.micro,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = RunnerIcons.Add,
                                                    contentDescription = tr("В резерв", "Add to backup"),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(2.dp))
                                    }

                                    IconButton(
                                        onClick = {
                                            copyModelId(context, model.id)
                                            Toast.makeText(
                                                context,
                                                tr("ID скопирован в буфер", "Model ID copied"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = RunnerIcons.ContentCopy,
                                            contentDescription = tr("Скопировать ID", "Copy ID"),
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }

                                    if (isSelected) {
                                        Icon(
                                            imageVector = RunnerIcons.Check,
                                            contentDescription = tr("Выбрана", "Selected"),
                                            tint = StatusSuccess,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    thickness = 0.5.dp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (providers.size > 1) {
            TextButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Удалить провайдера", "Delete provider"), color = MaterialTheme.colorScheme.error, fontSize = TypeScale.label)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(tr("Удалить провайдера?", "Delete provider?"), color = MaterialTheme.colorScheme.onSurface, fontSize = TypeScale.title) },
            text = {
                Text(
                    text = tr(
                        "«${provider.name}» и его ключ будут удалены с устройства.",
                        "\"${provider.name}\" and its API key will be removed from this device."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteProvider(provider.id)
                    onDeleted()
                }) {
                    Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error, fontSize = TypeScale.body)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(tr("Отмена", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.body)
                }
            }
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = TypeScale.caption,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

private fun copyModelId(context: Context, modelId: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("Model ID", modelId))
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        shape = RunnerShapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        content()
    }
}

@Composable
private fun providerFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    focusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
)
