package com.runner.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.ModelCatalog
import com.runner.app.data.ModelInfo
import com.runner.app.data.Provider
import com.runner.app.data.ReasoningEffort
import com.runner.app.data.ReasoningEffortPolicy
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.bounceClick
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.util.tr

const val ALL_PROVIDERS_ID = "__ALL__"
const val FAVORITES_PROVIDER_ID = "__FAVORITES__"

private data class DisplayModel(
    val model: ModelInfo,
    val providerId: String,
    val providerName: String,
    val providerBaseUrl: String = ""
)

/**
 * Выбор модели: вкладка "Все" и отдельные провайдеры сверху, поиск, список
 * моделей с бейджем контекста, провайдера и копированием ID. Плюс режим
 * ручного ввода для кастомных моделей.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    providers: List<Provider>,
    activeProviderId: String,
    loadingProviderId: String?,
    favoriteModels: Set<String> = emptySet(),
    onToggleFavorite: (providerId: String, model: String) -> Unit = { _, _ -> },
    onSelectModel: (providerId: String, model: String) -> Unit,
    onRefresh: (providerId: String) -> Unit,
    onOpenProviderSettings: () -> Unit,
    onDismiss: () -> Unit,
    reasoningEffort: String = "",
    onSelectReasoningEffort: ((ReasoningEffort) -> Unit)? = null
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedProviderId by remember(activeProviderId) { mutableStateOf(activeProviderId) }
    var query by remember { mutableStateOf("") }
    var manualMode by remember { mutableStateOf(false) }
    var manualId by remember { mutableStateOf("") }

    val isFavoritesSelected = selectedProviderId == FAVORITES_PROVIDER_ID
    val isAllSelected = selectedProviderId == ALL_PROVIDERS_ID
    val activeProvider = providers.firstOrNull { it.id == activeProviderId } ?: providers.firstOrNull()
    val activeEffort = remember(activeProvider, reasoningEffort) {
        ReasoningEffortPolicy.resolve(provider = activeProvider, savedEffort = reasoningEffort)
    }
    val currentProvider = if (isAllSelected || isFavoritesSelected) null else (providers.firstOrNull { it.id == selectedProviderId } ?: providers.firstOrNull())
    val isLoading = if (isAllSelected || isFavoritesSelected) {
        loadingProviderId != null
    } else {
        currentProvider != null && loadingProviderId == currentProvider.id
    }

    val displayModels = remember(providers, selectedProviderId, query, favoriteModels) {
        if (isFavoritesSelected) {
            providers.flatMap { prov ->
                prov.models
                    .filter { model ->
                        favoriteModels.contains("${prov.id}:${model.id}") || favoriteModels.contains(model.id)
                    }
                    .map { DisplayModel(model = it, providerId = prov.id, providerName = prov.name, providerBaseUrl = prov.baseUrl) }
            }.filter { item ->
                if (query.isBlank()) true else {
                    val q = query.trim()
                    item.model.id.contains(q, ignoreCase = true) ||
                            item.model.label.contains(q, ignoreCase = true) ||
                            item.model.name.contains(q, ignoreCase = true) ||
                            item.providerName.contains(q, ignoreCase = true)
                }
            }
        } else if (isAllSelected) {
            val sourceProviders = providers.filter { it.apiKey.isNotBlank() }.ifEmpty { providers }
            sourceProviders.flatMap { prov ->
                prov.models
                    .filter { ModelCatalog.isChatAndToolModel(it.id, it.name) }
                    .map { DisplayModel(model = it, providerId = prov.id, providerName = prov.name, providerBaseUrl = prov.baseUrl) }
            }.filter { item ->
                if (query.isBlank()) true else {
                    val q = query.trim()
                    item.model.id.contains(q, ignoreCase = true) ||
                            item.model.label.contains(q, ignoreCase = true) ||
                            item.model.name.contains(q, ignoreCase = true) ||
                            item.providerName.contains(q, ignoreCase = true)
                }
            }
        } else if (currentProvider != null) {
            val provider = currentProvider
            provider.models
                .filter { ModelCatalog.isChatAndToolModel(it.id, it.name) }
                .filter { model ->
                    if (query.isBlank()) true else {
                        val q = query.trim()
                        model.id.contains(q, ignoreCase = true) ||
                                model.label.contains(q, ignoreCase = true) ||
                                model.name.contains(q, ignoreCase = true)
                    }
                }
                .map { DisplayModel(model = it, providerId = provider.id, providerName = provider.name, providerBaseUrl = provider.baseUrl) }
        } else {
            emptyList()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RunnerShapes.sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(32.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    targetState = manualMode,
                    transitionSpec = { MotionTokens.sharedAxisTitleTransition(forward = targetState) },
                    label = "model_picker_title",
                    modifier = Modifier.weight(1f)
                ) { isManual ->
                    Text(
                        text = if (isManual) tr("Свой ID модели", "Custom model ID") else tr("Модель", "Model"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (manualMode) {
                    TextButton(onClick = { manualMode = false }) {
                        Text(tr("К списку", "Back to list"), color = MaterialTheme.colorScheme.primary, fontSize = TypeScale.label)
                    }
                } else if (isAllSelected || currentProvider != null) {
                    IconButton(
                        onClick = {
                            if (isAllSelected) {
                                val refreshTargets = providers.filter { it.apiKey.isNotBlank() }.ifEmpty { providers }
                                refreshTargets.forEach { onRefresh(it.id) }
                            } else if (currentProvider != null) {
                                onRefresh(currentProvider.id)
                            }
                        },
                        enabled = !isLoading
                    ) {
                        AnimatedContent(
                            targetState = isLoading,
                            transitionSpec = { MotionTokens.iconSwapTransition() },
                            label = "model_picker_refresh"
                        ) { loading ->
                            if (loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 1.8.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = RunnerIcons.Refresh,
                                    contentDescription = tr("Обновить список", "Refresh list"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = manualMode,
                transitionSpec = { MotionTokens.sharedAxisXTransition(forward = targetState) },
                label = "model_picker_body",
                modifier = Modifier.weight(1f)
            ) { isManual ->
            if (isManual) {
                val targetProvider = currentProvider ?: activeProvider
                ManualIdEntry(
                    value = manualId,
                    onValueChange = { manualId = it },
                    onApply = {
                        val id = manualId.trim()
                        if (id.isNotBlank() && targetProvider != null) {
                            onSelectModel(targetProvider.id, id)
                        }
                    },
                    enabled = targetProvider != null
                )
            } else {
            Column(modifier = Modifier.fillMaxWidth()) {
            // Провайдеры
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Вкладка "Избранное"
                val favoritesSelected = isFavoritesSelected
                val favoriteCount = remember(favoriteModels, providers) {
                    providers.sumOf { prov ->
                        prov.models.count { favoriteModels.contains("${prov.id}:${it.id}") || favoriteModels.contains(it.id) }
                    }
                }
                val favBg by animateColorAsState(
                    targetValue = if (favoritesSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                    animationSpec = MotionTokens.effectsFast(),
                    label = "fav_tab_bg"
                )
                val favBorder by animateColorAsState(
                    targetValue = if (favoritesSelected) Color(0xFFFFB800).copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    animationSpec = MotionTokens.effectsFast(),
                    label = "fav_tab_border"
                )
                val favTint by animateColorAsState(
                    targetValue = if (favoritesSelected) Color(0xFFFFB800) else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = MotionTokens.effectsFast(),
                    label = "fav_tab_tint"
                )
                Box(
                    modifier = Modifier
                        .clip(RunnerShapes.small)
                        .background(favBg)
                        .border(BorderStroke(1.dp, favBorder), RunnerShapes.small)
                        .bounceClick(scaleDown = 0.95f) {
                            selectedProviderId = FAVORITES_PROVIDER_ID
                            query = ""
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = RunnerIcons.StarFilled,
                            contentDescription = null,
                            tint = favTint,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (favoriteCount > 0) tr("Избранное ($favoriteCount)", "Favorites ($favoriteCount)") else tr("Избранное", "Favorites"),
                            color = if (favoritesSelected) Color(0xFFFFB800) else MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.caption,
                            fontWeight = if (favoritesSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }

                // Вкладка "Все"
                val allSelected = isAllSelected
                val allBg by animateColorAsState(
                    targetValue = if (allSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                    animationSpec = MotionTokens.effectsFast(),
                    label = "all_tab_bg"
                )
                val allBorder by animateColorAsState(
                    targetValue = if (allSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    animationSpec = MotionTokens.effectsFast(),
                    label = "all_tab_border"
                )
                val allContentColor by animateColorAsState(
                    targetValue = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    animationSpec = MotionTokens.effectsFast(),
                    label = "all_tab_content"
                )
                Box(
                    modifier = Modifier
                        .clip(RunnerShapes.small)
                        .background(allBg)
                        .border(BorderStroke(1.dp, allBorder), RunnerShapes.small)
                        .bounceClick(scaleDown = 0.95f) {
                            selectedProviderId = ALL_PROVIDERS_ID
                            query = ""
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = RunnerIcons.Layers,
                            contentDescription = null,
                            tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("Все", "All"),
                            color = allContentColor,
                            fontSize = TypeScale.caption,
                            fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }

                providers.forEach { item ->
                    val isSelected = !isAllSelected && item.id == currentProvider?.id
                    val providerLogo = remember(item.id, item.name, item.baseUrl) {
                        ProviderLogos.forProvider(item.id, item.name, item.baseUrl)
                    }
                    val tabBg by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                        animationSpec = MotionTokens.effectsFast(),
                        label = "prov_tab_bg"
                    )
                    val tabBorder by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        animationSpec = MotionTokens.effectsFast(),
                        label = "prov_tab_border"
                    )
                    val tabText by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        animationSpec = MotionTokens.effectsFast(),
                        label = "prov_tab_text"
                    )

                    Box(
                        modifier = Modifier
                            .clip(RunnerShapes.small)
                            .background(tabBg)
                            .border(BorderStroke(1.dp, tabBorder), RunnerShapes.small)
                            .bounceClick(scaleDown = 0.95f) {
                                selectedProviderId = item.id
                                query = ""
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (providerLogo != null) {
                                Icon(
                                    imageVector = providerLogo,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else if (item.apiKey.isBlank()) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RunnerShapes.tiny)
                                        .background(MaterialTheme.colorScheme.outline)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else if (isSelected) {
                                Icon(
                                    imageVector = RunnerIcons.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = item.name,
                                color = tabText,
                                fontSize = TypeScale.caption,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        RunnerShapes.medium
                    ),
                placeholder = {
                    Text(
                        text = if (isAllSelected) tr("Поиск по всем моделям и провайдерам", "Search all models and providers") else tr("Поиск модели", "Search models"),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.label
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = RunnerIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(17.dp)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RunnerShapes.medium,
                colors = sheetFieldColors()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        manualId = (currentProvider ?: activeProvider)?.selectedModel.orEmpty()
                        manualMode = true
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = RunnerIcons.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(text = tr("Ввести ID вручную", "Enter ID manually"), color = MaterialTheme.colorScheme.primary, fontSize = TypeScale.label)
            }

            if (onSelectReasoningEffort != null && activeEffort.isSupported) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), thickness = 0.5.dp)
                ReasoningEffortStrip(
                    resolved = activeEffort,
                    onSelect = onSelectReasoningEffort
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), thickness = 0.5.dp)

            when {
                providers.isEmpty() -> SheetMessage(tr("Нет ни одного провайдера", "No providers configured"))

                isFavoritesSelected && displayModels.isEmpty() -> SheetMessage(
                    if (query.isBlank()) tr(
                        "В избранном пока нет моделей.\nНажмите на звёздочку ★ рядом с любой моделью, чтобы добавить её сюда.",
                        "No favorite models yet.\nTap the ★ star next to any model to pin it here."
                    )
                    else tr("Ничего не найдено в избранном", "No matching favorites")
                )

                !isAllSelected && !isFavoritesSelected && currentProvider == null -> SheetMessage(tr("Провайдер не найден", "Provider not found"))

                !isAllSelected && !isFavoritesSelected && currentProvider?.apiKey?.isBlank() == true -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Text(
                        text = tr(
                            "У провайдера ${currentProvider.name} не задан ключ, список моделей недоступен.",
                            "No API key set for ${currentProvider.name}; model list is unavailable."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.label
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(onClick = onOpenProviderSettings) {
                        Text(tr("Открыть провайдеры", "Open providers"), color = MaterialTheme.colorScheme.primary, fontSize = TypeScale.label)
                    }
                }

                displayModels.isEmpty() -> SheetMessage(
                    if (query.isBlank()) tr("Список пуст. Нажмите кнопку обновления сверху.", "List is empty. Tap refresh above.") else tr("Ничего не найдено", "Nothing found")
                )

                else -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(
                        items = displayModels,
                        key = { "${it.providerId}:${it.model.id}" }
                    ) { item ->
                        val isActive = item.providerId == activeProviderId && item.model.id == activeProvider?.selectedModel
                        val isFavorite = favoriteModels.contains("${item.providerId}:${item.model.id}") ||
                                favoriteModels.contains(item.model.id)
                        ModelRow(
                            model = item.model,
                            providerId = item.providerId,
                            providerName = item.providerName,
                            providerBaseUrl = item.providerBaseUrl,
                            isActive = isActive,
                            isFavorite = isFavorite,
                            showProviderBadge = isAllSelected || isFavoritesSelected,
                            onSelect = { onSelectModel(item.providerId, item.model.id) },
                            onToggleFavorite = { onToggleFavorite(item.providerId, item.model.id) },
                            onCopy = {
                                copyToClipboard(context, item.model.id)
                                Toast.makeText(context, tr("ID скопирован в буфер", "Model ID copied"), Toast.LENGTH_SHORT).show()
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), thickness = 0.5.dp)
                    }
                }
            }
            }
            }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModelRow(
    model: ModelInfo,
    providerId: String,
    providerName: String,
    providerBaseUrl: String = "",
    isActive: Boolean,
    isFavorite: Boolean = false,
    showProviderBadge: Boolean = false,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit
) {
    val hasReadableName = model.name.isNotBlank() || model.label != model.id
    val modelLogo = remember(model.id, providerId, providerName, providerBaseUrl) {
        ProviderLogos.forModelOrProvider(
            modelId = model.id,
            providerId = providerId,
            providerName = providerName,
            baseUrl = providerBaseUrl
        )
    }
    val modelMonogram = remember(model.id, providerName, providerBaseUrl) {
        ProviderLogos.monogramFor(
            modelId = model.id,
            providerName = providerName,
            baseUrl = providerBaseUrl
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onToggleFavorite
            )
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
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
                logo = modelLogo,
                monogram = modelMonogram,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                iconSize = 16.dp,
                fontSize = 10.sp
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.label,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showProviderBadge || hasReadableName) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showProviderBadge) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = providerName,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                fontSize = TypeScale.micro,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    if (showProviderBadge && hasReadableName) {
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    if (hasReadableName) {
                        Text(
                            text = model.id,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }
        }

        model.contextBadge?.let { badge ->
            Box(
                modifier = Modifier
                    .clip(RunnerShapes.tiny)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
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

        AnimatedVisibility(
            visible = isActive,
            enter = if (MotionSettings.enabled) {
                scaleIn(initialScale = 0.72f, animationSpec = MotionTokens.spatialFast()) + fadeIn(MotionTokens.effectsFast())
            } else {
                EnterTransition.None
            },
            exit = if (MotionSettings.enabled) {
                scaleOut(targetScale = 0.72f, animationSpec = MotionTokens.spatialFast()) + fadeOut(MotionTokens.effectsFast())
            } else {
                ExitTransition.None
            }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = RunnerIcons.Check,
                    contentDescription = tr("Выбрана", "Selected"),
                    tint = StatusSuccess,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.size(34.dp)
        ) {
            AnimatedContent(
                targetState = isFavorite,
                transitionSpec = { MotionTokens.iconSwapTransition() },
                label = "model_favorite_star"
            ) { fav ->
                Icon(
                    imageVector = if (fav) RunnerIcons.StarFilled else RunnerIcons.Star,
                    contentDescription = if (fav) tr("Удалить из избранного", "Remove from favorites") else tr("В избранное", "Add to favorites"),
                    tint = if (fav) Color(0xFFFFB800) else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        IconButton(
            onClick = onCopy,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = RunnerIcons.ContentCopy,
                contentDescription = tr("Скопировать ID", "Copy ID"),
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun ManualIdEntry(
    value: String,
    onValueChange: (String) -> Unit,
    onApply: () -> Unit,
    enabled: Boolean
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = tr(
                "Провайдер должен поддерживать tool calling, иначе агент не сможет вызывать инструменты.",
                "The model must support tool calling, otherwise the agent won't be able to run tools."
            ),
            color = MaterialTheme.colorScheme.outline,
            fontSize = TypeScale.caption,
            lineHeight = 16.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    RunnerShapes.medium
                ),
            placeholder = {
                Text("meta-llama/llama-3.3-70b-instruct", color = MaterialTheme.colorScheme.outline, fontSize = TypeScale.label)
            },
            singleLine = true,
            shape = RunnerShapes.medium,
            colors = sheetFieldColors()
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onApply,
            enabled = enabled && value.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RunnerShapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContentColor = MaterialTheme.colorScheme.outline
            )
        ) {
            Text(tr("Использовать этот ID", "Use this ID"), fontSize = TypeScale.label, fontWeight = FontWeight.Medium)
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun SheetMessage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = MaterialTheme.colorScheme.outline, fontSize = TypeScale.label)
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("Model ID", text))
}

@Composable
private fun sheetFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
)
