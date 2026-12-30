package com.swordfish.lemuroid.app.mobile.feature.help

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.console.ReadinessStatusPill
import com.swordfish.lemuroid.app.mobile.feature.console.StatusTone
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.lib.library.NativeGameSystems

/**
 * Dedicated offline native Help Centre (FINISH-QA-02H / 02I).
 * Supports instant offline search, categorised browsing, common setup tasks, troubleshooting,
 * contextual deep-linking, related articles, functional destination actions, and Support access.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HelpCentreScreen(
    modifier: Modifier = Modifier,
    initialArticleId: String? = null,
    initialCategory: String? = null,
    actionNotice: String? = null,
    onDismissActionNotice: (() -> Unit)? = null,
    onAction: (HelpActionTarget) -> Unit = {},
    onOpenSupport: () -> Unit = { onAction(HelpActionTarget.OPEN_SUPPORT) },
    onBack: (() -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategoryName by rememberSaveable {
        mutableStateOf(HelpCentreCatalog.findCategory(initialCategory)?.name)
    }
    var activeArticleId by rememberSaveable {
        mutableStateOf(HelpCentreCatalog.findById(initialArticleId)?.id)
    }

    LaunchedEffect(initialArticleId, initialCategory) {
        HelpCentreCatalog.findById(initialArticleId)?.let { activeArticleId = it.id }
        HelpCentreCatalog.findCategory(initialCategory)?.let { selectedCategoryName = it.name }
    }

    val activeArticle = remember(activeArticleId) { productArticle(activeArticleId) }
    val selectedCategory = remember(selectedCategoryName) { HelpCentreCatalog.findCategory(selectedCategoryName) }

    val browserScroll = rememberScrollState()
    val articleScroll =
        rememberSaveable(activeArticleId, saver = androidx.compose.foundation.ScrollState.Saver) {
            androidx.compose.foundation.ScrollState(0)
        }
    BackHandler(enabled = activeArticle != null) {
        activeArticleId = null
    }

    CartdeckSafeSaveTheme {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(if (activeArticle == null) browserScroll else articleScroll)
                        .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!actionNotice.isNullOrBlank()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = actionNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            if (onDismissActionNotice != null) {
                                TextButton(onClick = onDismissActionNotice) { Text("OK") }
                            }
                        }
                    }
                }
                if (activeArticle != null) {
                    HelpArticleReader(
                        article = activeArticle,
                        onBackToList = { activeArticleId = null },
                        onOpenRelated = { activeArticleId = it },
                        onAction = onAction,
                        onOpenSupport = onOpenSupport,
                    )
                } else {
                    HelpCentreBrowser(
                        query = query,
                        onQueryChange = { query = it },
                        selectedCategory = selectedCategory,
                        onSelectCategory = { selectedCategoryName = it?.name },
                        onOpenArticle = { activeArticleId = it.id },
                        onOpenSupport = onOpenSupport,
                        onBack = onBack,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HelpCentreBrowser(
    query: String,
    onQueryChange: (String) -> Unit,
    selectedCategory: HelpCategory?,
    onSelectCategory: (HelpCategory?) -> Unit,
    onOpenArticle: (HelpArticle) -> Unit,
    onOpenSupport: () -> Unit,
    onBack: (() -> Unit)?,
) {
    val results =
        remember(query, selectedCategory) {
            HelpCentreCatalog.search(query, selectedCategory).mapNotNull { productArticle(it.id) }
        }
    val commonSetupTasks =
        remember {
            HelpCentreCatalog.commonSetupTaskIds.mapNotNull(::productArticle)
        }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Help Centre",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "Offline CARTDECK setup, console management, features & troubleshooting",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ReadinessStatusPill(label = "Offline ready", tone = StatusTone.POSITIVE)
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                label = { Text("Search Help Centre") },
                placeholder = { Text("e.g. Vita setup, SafeSave, CARTLINK, controllers") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (query.isNotBlank()) {
                TextButton(onClick = { onQueryChange("") }) {
                    Text("Clear search")
                }
            }
            if (onBack != null) {
                TextButton(onClick = onBack) {
                    Text("Back")
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedCategory == null,
            onClick = { onSelectCategory(null) },
            label = {
                Text(
                    "All (${HelpCentreCatalog.articles.count { productArticle(it.id) != null }})",
                    maxLines = 1,
                    softWrap = false,
                )
            },
            modifier = Modifier.heightIn(min = 44.dp),
        )
        HelpCategory.entries.forEach { category ->
            FilterChip(
                selected = selectedCategory == category,
                onClick = { onSelectCategory(category) },
                label = { Text(category.title, maxLines = 1, softWrap = false) },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }

    if (query.isBlank() && selectedCategory == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Common setup tasks",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    commonSetupTasks.forEach { article ->
                        OutlinedButton(
                            onClick = { onOpenArticle(article) },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text(article.title)
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onSelectCategory(HelpCategory.TROUBLESHOOTING_SUPPORT) },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text("Troubleshooting")
                    }
                    Button(
                        onClick = onOpenSupport,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text("Report a Problem")
                    }
                }
            }
        }
    }

    Text(
        text =
            if (selectedCategory != null) {
                "${selectedCategory.title} · ${results.size} article(s)"
            } else if (query.isNotBlank()) {
                "Search results · ${results.size} article(s)"
            } else {
                "All Help articles · ${results.size}"
            },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )

    if (results.isEmpty()) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "No matching Help Centre articles.",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Try a different keyword or report the issue directly to Support with diagnostics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    onQueryChange("")
                    onSelectCategory(null)
                }) { Text("Show all articles") }
                Button(
                    onClick = onOpenSupport,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text("Report a Problem")
                }
            }
        }
    } else {
        results.forEach { article ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenArticle(article) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = article.category.title.uppercase(java.util.Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = article.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HelpArticleReader(
    article: HelpArticle,
    onBackToList: () -> Unit,
    onOpenRelated: (String) -> Unit,
    onAction: (HelpActionTarget) -> Unit,
    onOpenSupport: () -> Unit,
) {
    TextButton(
        onClick = onBackToList,
        modifier = Modifier.heightIn(min = 44.dp),
    ) {
        Text("‹ Back to Help Centre")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReadinessStatusPill(label = article.category.title, tone = StatusTone.INFO)
            Text(
                text = article.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = article.summary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider()
            article.body.forEach { paragraph ->
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (article.id == "cartlink_creator") {
                val context = androidx.compose.ui.platform.LocalContext.current
                for ((label, value) in listOf(
                    "JSON example" to HelpCentreCatalog.creatorExample,
                    "Dashboard JSON" to HelpCentreCatalog.panelExample,
                    "AI prompt" to HelpCentreCatalog.creatorPrompt,
                )) {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(value) }
                    androidx.compose.material3.OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
                    }) { Text("Copy $label") }
                }
            }
            if (article.actions.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = "Quick actions",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    article.actions.forEachIndexed { index, target ->
                        if (index == 0) {
                            Button(
                                onClick = { onAction(target) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(target.label)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onAction(target) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(target.label)
                            }
                        }
                    }
                }
            }
        }
    }

    val related =
        remember(article.id) {
            article.relatedIds.mapNotNull(::productArticle)
        }
    if (related.isNotEmpty()) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Related articles",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                related.forEach { rel ->
                    OutlinedButton(
                        onClick = { onOpenRelated(rel.id) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    ) {
                        Text(rel.title)
                    }
                }
            }
        }
    }

    OutlinedButton(
        onClick = onOpenSupport,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text("Still stuck? Report a Problem")
    }
}

private val suspendedHelp = Regex("PS3|PlayStation 3|ARMSX3|RPCS3", RegexOption.IGNORE_CASE)

internal fun productArticle(id: String?): HelpArticle? {
    val article = HelpCentreCatalog.findById(id) ?: return null
    if (NativeGameSystems.ps3Active) return article
    if (id in setOf("ps3_setup", "experimental_console_permissions", "experimental_access")) return null
    val body = article.body.filterNot(suspendedHelp::containsMatchIn)
    return article.copy(
        summary = article.summary.takeUnless(suspendedHelp::containsMatchIn) ?: article.title,
        body = body.ifEmpty { listOf("Open the console in CARTVAULT to check installation and setup.") },
        keywords = article.keywords.filterNot(suspendedHelp::containsMatchIn),
        actions = article.actions - HelpActionTarget.OPEN_PS3_MANAGEMENT,
    )
}

@Composable
internal fun TopicHelp(
    id: String,
    label: String,
    inGameplay: Boolean = false,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    TextButton(
        modifier = Modifier.heightIn(min = 48.dp),
        onClick = {
            context.startActivity(
                HelpCentreActivity.intent(context, articleId = id, inGameplay = inGameplay),
            )
        },
    ) { Text(label) }
}
