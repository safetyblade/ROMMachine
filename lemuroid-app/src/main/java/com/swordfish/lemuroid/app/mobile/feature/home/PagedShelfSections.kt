package com.swordfish.lemuroid.app.mobile.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalGoToSection
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalOrganisation
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalSectionFocus
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfSections
import com.swordfish.lemuroid.app.mobile.feature.shelf.SectionSurface
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfLayout
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfOrganisation
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfControl
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.shared.input.PhysicalControllerInput.Control
import com.swordfish.lemuroid.app.shared.input.controllerFocusRing
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PagedShelfSections(
    layout: ShelfLayout,
    modifier: Modifier,
    enabled: Boolean,
    editing: Boolean = false,
    subHeader: @Composable () -> Unit = {},
    content: @Composable (ShelfLayout, Modifier, String) -> Unit,
) {
    val sections = layout.sections
    val session = remember(editing) { ShelfOrganisation() }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val initialPage = sections.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initialPage, pageCount = { sections.size })
    val scope = rememberCoroutineScope()
    val tabs = rememberScrollState()
    val ids = sections.map { it.id }
    val tabFocus = remember(ids) { ids.map { FocusRequester() } }
    val go: (String) -> Unit = { id ->
        val index = ids.indexOf(id)
        if (index >= 0) scope.launch { pager.scrollToPage(index) }
    }
    LaunchedEffect(layout.revision) {
        session.held = null
        session.tabHover = null
    }
    val multiple = enabled && sections.size > 1
    val focus = LocalSectionFocus.current
    LaunchedEffect(enabled, ids, pager.settledPage) {
        if (enabled) focus?.value = ids.getOrNull(pager.settledPage)
    }
    if (multiple) {
        LaunchedEffect(pager, ids) {
            selectedId?.let { id -> ids.indexOf(id).takeIf { it >= 0 }?.let { pager.scrollToPage(it) } }
            snapshotFlow { pager.settledPage }.collect { index -> selectedId = ids.getOrNull(index) }
        }
    }
    CompositionLocalProvider(
        LocalOrganisation provides session,
        LocalShelfSections provides sections,
        LocalGoToSection provides go,
    ) {
        Column(
            modifier.fillMaxSize().onPreviewKeyEvent { key ->
                if (!multiple) return@onPreviewKeyEvent false
                val event = key.nativeKeyEvent
                val direction =
                    when (event.shelfControl()) {
                        Control.BUMPER_L -> -1
                        Control.BUMPER_R -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                if (event.action == 0 && event.repeatCount == 0 && multiple) {
                    session.identify(event)
                    val next = (pager.currentPage + direction + ids.size) % ids.size
                    if (editing) {
                        go(ids[next])
                    } else {
                        scope.launch {
                            pager.scrollToPage(next)
                            tabFocus[next].requestFocus()
                        }
                    }
                }
                true
            },
        ) {
            if (!multiple) {
                subHeader()
                val only = sections.singleOrNull()
                if (only == null) {
                    content(layout, Modifier.weight(1f).fillMaxWidth(), "all")
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        SectionSurface(layout.appearance, only.id) { look ->
                            content(layout.copy(appearance = look), Modifier.fillMaxSize(), "all")
                        }
                    }
                }
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(tabs).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sections.forEachIndexed { index, section ->
                    val requester = remember(section.id) { BringIntoViewRequester() }
                    val active = pager.currentPage == index
                    LaunchedEffect(active, section.id) { if (active) requester.bringIntoView() }
                    DisposableEffect(section.id, session) { onDispose { session.tabs.remove(section.id) } }
                    val selected = active || session.tabHover == section.id
                    val banner = section.banner
                    if (banner?.enabled == true) {
                        androidx.compose.material3.Surface(
                            selected = selected,
                            onClick = {
                                go(section.id)
                            },
                            modifier =
                                Modifier.focusRequester(
                                    tabFocus[index],
                                ).controllerFocusRing().bringIntoViewRequester(requester).onGloballyPositioned {
                                    if (editing) session.tabs[section.id] = it.boundsInRoot()
                                },
                            shape = androidx.compose.material3.MaterialTheme.shapes.small,
                            border =
                                androidx.compose.foundation.BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) {
                                        androidx.compose.material3.MaterialTheme.colorScheme.primary
                                    } else {
                                        androidx.compose.material3.MaterialTheme.colorScheme.outline
                                    },
                                ),
                        ) {
                            com.swordfish.lemuroid.app.mobile.feature.shelf.SectionBanner(
                                section.title,
                                banner,
                                layout.appearance.highContrast,
                                tab = true,
                                selected = selected,
                            )
                        }
                    } else {
                        FilterChip(
                            selected = active || session.tabHover == section.id,
                            modifier =
                                Modifier.focusRequester(
                                    tabFocus[index],
                                ).controllerFocusRing().bringIntoViewRequester(requester).onGloballyPositioned {
                                    if (editing) session.tabs[section.id] = it.boundsInRoot()
                                },
                            onClick = { go(section.id) },
                            label = {
                                val face = ProductType(layout.appearance.lettering).section
                                Text(section.title, maxLines = 1, style = face)
                            },
                            border =
                                if (session.tabHover == section.id) {
                                    androidx.compose.foundation.BorderStroke(
                                        3.dp,
                                        androidx.compose.material3.MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = active,
                                    )
                                },
                        )
                    }
                }
            }
            subHeader()
            HorizontalPager(
                state = pager,
                userScrollEnabled = !editing,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                key = { sections[it].id },
            ) { index ->
                val section = sections[index]
                SectionSurface(layout.appearance, section.id) { look ->
                    content(
                        layout.copy(sections = listOf(section), appearance = look),
                        Modifier.fillMaxSize(),
                        "section:${section.id}",
                    )
                }
            }
        }
    }
}
