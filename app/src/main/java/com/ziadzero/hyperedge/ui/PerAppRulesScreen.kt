package com.ziadzero.hyperedge.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.ziadzero.hyperedge.R
import com.ziadzero.hyperedge.core.config.AppRule
import com.ziadzero.hyperedge.core.config.AppRuleMode
import com.ziadzero.hyperedge.core.config.EdgeConfig
import com.ziadzero.hyperedge.core.config.RuleTemplate
import com.ziadzero.hyperedge.core.config.EdgePrefs
import com.ziadzero.hyperedge.ui.components.HyperIconBadge
import com.ziadzero.hyperedge.ui.components.HyperIcons
import com.ziadzero.hyperedge.ui.theme.LocalHyperColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppRuleTarget(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val isGame: Boolean,
)

private enum class AppFilterTab {
    ALL,
    GAMES,
    CONFIGURED,
}

@Composable
fun PerAppRulesScreen(
    config: EdgeConfig,
    onBack: () -> Unit,
    onSelectApp: (AppRuleTarget) -> Unit,
    onConfigChange: (EdgeConfig) -> Unit = {},
) {
    val context = LocalContext.current
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary

    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(AppFilterTab.ALL) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showTemplateSheet by remember { mutableStateOf(false) }
    var namingTemplate by remember { mutableStateOf(false) }
    var templateNameInput by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<AppRuleTarget>?>(null) }

    LaunchedEffect(config.appRules.keys.toSet()) {
        val loaded = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val seen = HashSet<String>()
            val result = ArrayList<AppRuleTarget>()

            val queries = listOf(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            )
            for (intent in queries) {
                val resolved = pm.queryIntentActivities(intent, 0)
                for (ri in resolved) {
                    val ai = ri.activityInfo?.applicationInfo ?: continue
                    val pkg = ai.packageName ?: continue
                    if (pkg == EdgePrefs.MODULE_PACKAGE || !seen.add(pkg)) continue
                    val label = ri.loadLabel(pm).toString().ifBlank { pkg }
                    val bmp = runCatching {
                        ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
                    }.getOrNull()
                    // Resolve the game flag from the package record, not the launcher entry:
                    // the launcher's ApplicationInfo can miss FLAG_IS_GAME, which made the list and
                    // the hooked process disagree about which apps the game template covers.
                    val sysAi = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: ai
                    result.add(
                        AppRuleTarget(
                            packageName = pkg,
                            label = label,
                            icon = bmp,
                            isGame = isGameAppInfo(sysAi),
                        )
                    )
                }
            }

            // Ensure any pre-existing configured rule remains visible even if hidden from queries.
            for (pkg in config.appRules.keys) {
                if (!seen.add(pkg)) continue
                val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                val label = ai?.let { pm.getApplicationLabel(it).toString().ifBlank { pkg } } ?: pkg
                val bmp = ai?.let {
                    runCatching { pm.getApplicationIcon(it).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                }
                result.add(
                    AppRuleTarget(
                        packageName = pkg,
                        label = label,
                        icon = bmp,
                        isGame = ai != null && isGameAppInfo(ai),
                    )
                )
            }

            result.sortedBy { it.label.lowercase() }
        }
        apps = loaded
    }

    val defaultTemplateNameFallback = stringResource(R.string.template_default_name)

    val filteredApps = remember(apps, query, filterTab, config.appRules, config.customGamePackages) {
        val list = apps ?: return@remember emptyList()
        val q = query.trim()
        list.filter { entry ->
            val rule = config.appRules[entry.packageName]
            val passesTab = when (filterTab) {
                AppFilterTab.ALL -> true
                AppFilterTab.GAMES -> config.isGamePackage(entry.packageName, entry.isGame)
                AppFilterTab.CONFIGURED -> rule != null && !rule.isEffectiveNoOp()
            }
            val passesQuery = q.isEmpty() ||
                entry.label.contains(q, ignoreCase = true) ||
                entry.packageName.contains(q, ignoreCase = true)
            passesTab && passesQuery
        }.sortedWith(
            compareByDescending<AppRuleTarget> { entry ->
                val r = config.appRules[entry.packageName]
                r != null && !r.isEffectiveNoOp()
            }.thenBy { it.label.lowercase() }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, hyper.cardBorder),
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = HyperIcons.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.per_app_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            FilterChipPill(
                label = stringResource(R.string.template_title_row, config.templates.size),
                selected = selection.isNotEmpty(),
                onClick = { if (selection.isEmpty()) showTemplateSheet = true else showTemplateSheet = true },
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.75.dp, hyper.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = HyperIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.per_app_search),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = HyperIcons.Cancel,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { query = "" },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChipPill(
                label = stringResource(R.string.per_app_filter_all),
                selected = filterTab == AppFilterTab.ALL,
                onClick = { filterTab = AppFilterTab.ALL },
            )
            FilterChipPill(
                label = stringResource(R.string.per_app_filter_games),
                selected = filterTab == AppFilterTab.GAMES,
                onClick = { filterTab = AppFilterTab.GAMES },
            )
            FilterChipPill(
                label = stringResource(R.string.per_app_filter_configured, config.appRules.size),
                selected = filterTab == AppFilterTab.CONFIGURED,
                onClick = { filterTab = AppFilterTab.CONFIGURED },
            )
        }

        if (apps == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(30.dp), color = primary)
            }
        } else if (filteredApps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.per_app_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            if (selection.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = primary.copy(alpha = if (hyper.isDark) 0.18f else 0.10f),
                    border = BorderStroke(0.75.dp, primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.template_selected_count, selection.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = primary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selection = emptySet() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredApps, key = { it.packageName }) { entry ->
                    val isSelected = selection.contains(entry.packageName)
                    val entryRule = config.appRules[entry.packageName]
                    val entryIsGame = config.isGamePackage(entry.packageName, entry.isGame)
                    val gameTemplate = config.templateById(config.gameTemplateId)
                    val gameTemplateName = if (entryIsGame && gameTemplate != null && isCoveredByTemplate(entryRule, gameTemplate)) {
                        gameTemplate.name
                    } else {
                        null
                    }
                    PerAppRow(
                        entry = entry,
                        rule = entryRule,
                        isGame = entryIsGame,
                        gameTemplateName = gameTemplateName,
                        selected = isSelected,
                        selecting = selection.isNotEmpty(),
                        onClick = {
                            if (selection.isEmpty()) {
                                onSelectApp(entry)
                            } else {
                                selection = if (isSelected) selection - entry.packageName else selection + entry.packageName
                            }
                        },
                        onLongClick = {
                            selection = if (isSelected) selection - entry.packageName else selection + entry.packageName
                        },
                    )
                }
            }
        }
    }

    if (namingTemplate) {
        AlertDialog(
            onDismissRequest = { namingTemplate = false },
            title = { Text(stringResource(R.string.template_name_title)) },
            text = {
                BasicTextField(
                    value = templateNameInput,
                    onValueChange = { templateNameInput = it.take(24) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    decorationBox = { inner ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                if (templateNameInput.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.template_name_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val seed = selection.firstNotNullOfOrNull { pkg -> config.appRules[pkg] }
                        if (seed != null) {
                            val name = templateNameInput.trim()
                                .ifEmpty { defaultTemplateNameFallback }
                            onConfigChange(config.saveTemplate(name, seed).first)
                        }
                        namingTemplate = false
                    },
                ) { Text(stringResource(R.string.template_create)) }
            },
            dismissButton = {
                TextButton(onClick = { namingTemplate = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showTemplateSheet) {
        TemplateSheet(
            config = config,
            selectedCount = selection.size,
            onDismiss = { showTemplateSheet = false },
            onApply = { templateId ->
                if (selection.isNotEmpty()) {
                    onConfigChange(config.applyTemplate(templateId, selection))
                    selection = emptySet()
                }
                showTemplateSheet = false
            },
            onDelete = { templateId ->
                onConfigChange(config.deleteTemplate(templateId))
            },
            onCreateFrom = {
                // Seed a template from the first selected app that already has a rule.
                val seed = selection.firstNotNullOfOrNull { pkg -> config.appRules[pkg] }
                if (seed != null) {
                    templateNameInput = ""
                    namingTemplate = true
                }
            },
            onMarkGames = {
                var next = config
                for (pkg in selection) next = next.setCustomGamePackage(pkg, true)
                onConfigChange(next)
                selection = emptySet()
                showTemplateSheet = false
            },
            onSetGameTemplate = { templateId ->
                onConfigChange(config.copy(gameTemplateId = templateId))
            },
        )
    }
}

@Composable
private fun TemplateSheet(
    config: EdgeConfig,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
    onDelete: (String) -> Unit,
    onCreateFrom: (String) -> Unit,
    onMarkGames: () -> Unit,
    onSetGameTemplate: (String?) -> Unit,
) {
    val defaultTemplateName = stringResource(R.string.template_default_name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.template_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selectedCount > 0) {
                    Text(
                        text = stringResource(R.string.template_selected_count, selectedCount),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(R.string.template_mark_games),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onMarkGames)
                            .padding(vertical = 6.dp),
                    )
                }
                if (config.templates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.template_empty),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    for (t in config.templates) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onApply(t.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = t.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (config.gameTemplateId == t.id) {
                                    stringResource(R.string.template_game_active)
                                } else {
                                    stringResource(R.string.template_set_game)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSetGameTemplate(if (config.gameTemplateId == t.id) null else t.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Text(
                                text = stringResource(R.string.template_delete),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDelete(t.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                if (selectedCount > 0) {
                    Text(
                        text = stringResource(R.string.template_save_from_selection),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onCreateFrom(defaultTemplateName) }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = if (selected) primary.copy(alpha = if (hyper.isDark) 0.22f else 0.12f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) primary else hyper.cardBorder,
        ),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun PerAppRow(
    entry: AppRuleTarget,
    rule: AppRule?,
    isGame: Boolean = entry.isGame,
    gameTemplateName: String? = null,
    selected: Boolean = false,
    selecting: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val hyper = LocalHyperColors.current
    val primary = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    val statusText: String
    val statusColor: Color
    val statusBg: Color
    when {
        rule?.mode != AppRuleMode.CUSTOM && rule?.mode != AppRuleMode.DISABLE &&
            gameTemplateName != null -> {
            statusText = stringResource(R.string.per_app_status_game_template, gameTemplateName)
            statusColor = primary
            statusBg = primary.copy(alpha = if (hyper.isDark) 0.18f else 0.10f)
        }
        rule?.mode == AppRuleMode.DISABLE -> {
            statusText = stringResource(R.string.per_app_status_disabled)
            statusColor = errorColor
            statusBg = errorColor.copy(alpha = if (hyper.isDark) 0.18f else 0.10f)
        }
        rule?.mode == AppRuleMode.CUSTOM && !rule.isEffectiveNoOp() -> {
            statusText = stringResource(R.string.per_app_status_custom, rule.totalOverrideCount())
            statusColor = primary
            statusBg = primary.copy(alpha = if (hyper.isDark) 0.18f else 0.10f)
        }
        else -> {
            statusText = stringResource(R.string.per_app_status_default)
            statusColor = MaterialTheme.colorScheme.onSurfaceVariant
            statusBg = hyper.subtleFill
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.dp else 0.75.dp, if (selected) primary else hyper.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (entry.icon != null) {
                Image(
                    bitmap = entry.icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                HyperIconBadge(
                    icon = HyperIcons.Apps,
                    tint = primary,
                    modifier = Modifier.size(38.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isGame) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF7B61FF).copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = stringResource(R.string.per_app_badge_game),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF7B61FF),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = entry.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = statusBg,
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
/**
 * A game is shown as running the game template when it has no rule of its own, was applied from
 * that template, or - the case that confused the list - carries a hand-made rule whose content is
 * exactly what the template now holds (it is the template's source).
 */
private fun isCoveredByTemplate(rule: AppRule?, template: RuleTemplate): Boolean {
    if (rule == null || rule.mode == AppRuleMode.INHERIT) return true
    if (rule.mode == AppRuleMode.DISABLE) return false
    if (rule.templateId == template.id) return true
    // Compare normalized copies: the stored rule may hold values the template sanitized away.
    val a = rule.copy(templateId = null).sanitized()
    val b = template.rule.copy(templateId = null).sanitized()
    return a == b
}

private fun isGameAppInfo(ai: ApplicationInfo): Boolean {
    return (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0 ||
        ai.category == ApplicationInfo.CATEGORY_GAME
}
