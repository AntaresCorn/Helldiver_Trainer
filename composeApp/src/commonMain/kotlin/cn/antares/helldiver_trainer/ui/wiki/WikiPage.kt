package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.ai.WikiAssistantSessionManager
import cn.antares.helldiver_trainer.ai.WikiAssistantSessionState
import cn.antares.helldiver_trainer.bridge.PlatformBackHandler
import cn.antares.helldiver_trainer.data.wiki.assistant.DisambiguationOption
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import cn.antares.helldiver_trainer.ui.LocalNavController
import cn.antares.helldiver_trainer.util.widget.SuperDialog
import cn.antares.helldiver_trainer.util.widget.SuperScaffoldTopBar
import cn.antares.helldiver_trainer.viewmodel.EnemyDetailTab
import cn.antares.helldiver_trainer.viewmodel.WeaponDetailTab
import cn.antares.helldiver_trainer.viewmodel.WikiLoadState
import cn.antares.helldiver_trainer.viewmodel.WikiUiState
import cn.antares.helldiver_trainer.viewmodel.WikiViewModel
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * 资料库主页面入口。
 * 根据屏幕宽度以 `840.dp` 为响应式断点在窄屏单栏与宽屏双栏间切换，
 * 并统一将 Android 返回手势与 Desktop `Esc` 键事件接入 `handleBack` 分层回退逻辑。
 */
@Composable
fun WikiPage(
    initialEntryId: String? = null,
    initialPartId: String? = null,
    vm: WikiViewModel = koinViewModel(),
    assistantSession: WikiAssistantSessionManager = koinInject(),
) {
    val navController = LocalNavController.current
    val uiState by vm.uiState.collectAsState()
    val sessionState by assistantSession.state.collectAsState()

    LaunchedEffect(initialEntryId, initialPartId) {
        vm.openInitialTarget(initialEntryId, initialPartId)
    }

    if (sessionState.showMountModelPrompt) {
        SuperDialog(
            onDismissRequest = assistantSession::dismissMountModelPrompt,
            title = "本地模型尚未挂载",
            message = "检测到本地模型文件已下载，请前往设置页开启“挂载本地模型”后再使用 AI 问答。",
            confirmButtonText = "前往设置",
            confirmButtonCallback = {
                assistantSession.dismissMountModelPrompt()
                NavRoute.navigateToSettings(navController)
            },
            dismissButtonText = "取消",
            dismissButtonCallback = assistantSession::dismissMountModelPrompt,
        )
    }

    val handleBack: () -> Unit = {
        if (!vm.onBack()) {
            navController.navigateUp()
        }
    }

    val onContinueAssistantQuery: () -> Unit = {
        navController.navigate(NavRoute.RouteList.WikiAssistant) {
            launchSingleTop = true
        }
    }

    PlatformBackHandler(enabled = true, onBack = handleBack)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    handleBack()
                    true
                } else {
                    false
                }
            },
    ) {
        val isWideScreen = maxWidth >= 840.dp
        val topTitle = when {
            !isWideScreen && uiState.currentDetailId != null -> "条目详情"
            uiState.query.selectedKind != null -> "资料库 · ${uiState.query.selectedKind!!.labelZh}"
            !uiState.query.isHomeMode -> "资料库 · 搜索"
            else -> "资料库"
        }

        Scaffold(
            modifier = Modifier.fillMaxSize().padding(top = 20.dp, start = 20.dp, end = 20.dp),
            topBar = {
                SuperScaffoldTopBar(
                    title = topTitle,
                    onBack = handleBack,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding() + 12.dp),
            ) {
                when (val idxState = uiState.indexState) {
                    is WikiLoadState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    is WikiLoadState.Error -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            WikiErrorBox(
                                message = idxState.message,
                                showRetry = !idxState.isUnsupportedVersion,
                                onRetry = vm::retryInit,
                            )
                        }
                    }

                    is WikiLoadState.Content -> {
                        if (isWideScreen) {
                            WideWikiContent(
                                vm = vm,
                                uiState = uiState,
                                sessionState = sessionState,
                                onSubmitAiQuery = assistantSession::submitSearchOverview,
                                onDismissAiOverview = assistantSession::dismissSearchOverview,
                                onStopAiGenerating = assistantSession::cancelGeneration,
                                onSelectDisambiguation = assistantSession::selectDisambiguationOption,
                                onContinueAiQuery = onContinueAssistantQuery,
                            )
                        } else {
                            NarrowWikiContent(
                                vm = vm,
                                uiState = uiState,
                                sessionState = sessionState,
                                onSubmitAiQuery = assistantSession::submitSearchOverview,
                                onDismissAiOverview = assistantSession::dismissSearchOverview,
                                onStopAiGenerating = assistantSession::cancelGeneration,
                                onSelectDisambiguation = assistantSession::selectDisambiguationOption,
                                onContinueAiQuery = onContinueAssistantQuery,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 窄屏单栏布局内容：当详情栈非空时全屏展示详情页，否则展示搜索栏与首页或结果列表。
 */
@Composable
private fun NarrowWikiContent(
    vm: WikiViewModel,
    uiState: WikiUiState,
    sessionState: WikiAssistantSessionState,
    onSubmitAiQuery: (String) -> Unit,
    onDismissAiOverview: () -> Unit,
    onStopAiGenerating: () -> Unit,
    onSelectDisambiguation: (Long, DisambiguationOption) -> Unit,
    onContinueAiQuery: () -> Unit,
) {
    if (uiState.detailStack.isNotEmpty()) {
        val topEntry = uiState.currentDetailEntry
        WikiDetailPane(
            detailState = uiState.currentDetailState,
            onRetryDetail = vm::retryCurrentDetail,
            onOpenRelated = vm::openRelatedItem,
            isWideScreen = false,
            selectedEnemyTab = topEntry?.enemyTab ?: EnemyDetailTab.ENCYCLOPEDIA,
            selectedViewId = topEntry?.viewId,
            selectedPartId = topEntry?.selectedPartId,
            previewState = topEntry?.previewState ?: EnemyPartState.INTACT,
            goal = topEntry?.goal ?: RecommendationGoal.KILL,
            selectedAttackRef = topEntry?.selectedAttackRef,
            onSelectEnemyTab = vm::selectEnemyTab,
            onSelectView = vm::selectAnatomyView,
            onSelectPart = vm::selectAnatomyPart,
            onSelectGoal = vm::selectRecommendationGoal,
            onSelectAttack = vm::selectCompareAttack,
            onOpenRecommendedAttack = vm::openRecommendedAttack,
            onRetryAnalysis = vm::retryEnemyAnalysis,
            onLoadAnatomyImageBytes = vm::loadAnatomyImageBytes,
            onLoadPortraitBytes = vm::loadPortraitImageBytes,
            onLoadEnemyWeaponImageBytes = vm::loadEnemyWeaponImageBytes,
            selectedWeaponTab = topEntry?.weaponTab ?: WeaponDetailTab.ENCYCLOPEDIA,
            selectedWeaponConfigId = topEntry?.selectedWeaponConfigId,
            selectedWeaponAttackId = topEntry?.selectedWeaponAttackId,
            selectedAttachmentSlot = topEntry?.selectedAttachmentSlot,
            weaponTargetEnemyId = topEntry?.weaponTargetEnemyId,
            weaponTargetPartId = topEntry?.weaponTargetPartId,
            weaponTargetPartState = topEntry?.weaponTargetPartState ?: EnemyPartState.INTACT,
            onSelectWeaponTab = vm::selectWeaponTab,
            onSelectWeaponConfig = vm::selectWeaponConfig,
            onSelectWeaponAttack = vm::selectWeaponAttack,
            onSelectWeaponAttachmentSlot = vm::selectWeaponAttachmentSlot,
            onSelectWeaponTargetEnemy = { vm.selectWeaponTargetEnemy(it) },
            onSelectWeaponTargetPart = vm::selectWeaponTargetPart,
            onSelectWeaponTargetPartState = vm::selectWeaponTargetPartState,
            onRetryWeaponMatchup = vm::retryWeaponMatchup,
            onOpenEnemyFromWeapon = vm::openEnemyPartFromWeapon,
            onLoadWeaponAttachmentImageBytes = vm::loadWeaponAttachmentImageBytes,
        )
    } else {
        val overviewMsg = sessionState.latestAssistantMessage
        val showAiOverview = sessionState.showSearchOverview && overviewMsg != null
        Column(modifier = Modifier.fillMaxSize()) {
            WikiSearchBar(
                queryText = uiState.query.queryText,
                onQueryChange = { text ->
                    vm.updateQueryText(text, isWideScreen = false)
                    if (text.isBlank()) {
                        onDismissAiOverview()
                    }
                },
                showDirectionShortcuts = uiState.query.selectedKind == WikiKind.STRATAGEM,
                onSubmitSearch = { onSubmitAiQuery(uiState.query.queryText) },
            )
            Spacer(Modifier.height(12.dp))
            if (uiState.query.isHomeMode && !showAiOverview) {
                WikiHomePane(
                    kindCounts = uiState.kindCounts,
                    onSelectKind = { vm.selectKind(it) },
                )
            } else {
                WikiListPane(
                    query = uiState.query,
                    results = uiState.results,
                    isSearching = uiState.isSearching,
                    searchError = uiState.searchError,
                    selectedDetailId = null,
                    onSelectStratagemCategory = vm::updateStratagemCategory,
                    onSelectWeaponSlot = vm::updateWeaponSlot,
                    onSelectWeaponClass = vm::updateWeaponClass,
                    onSelectEnemyFaction = vm::updateEnemyFaction,
                    onSelectEnemySizeClass = vm::updateEnemySizeClass,
                    onClearFilters = vm::clearFilters,
                    onSaveScroll = vm::saveListScroll,
                    onOpenItem = { vm.openResultItem(it, isWideScreen = false) },
                    onSelectWeaponApFilter = vm::selectWeaponApFilter,
                    onSelectWeaponTrait = vm::selectWeaponTrait,
                    onLoadPortraitBytes = vm::loadPortraitImageBytes,
                    aiOverviewKey = if (showAiOverview) sessionState.overviewTriggerSeq else null,
                    aiOverviewContent = if (showAiOverview) {
                        {
                            WikiSearchAiOverviewCard(
                                query = sessionState.overviewQuery.orEmpty(),
                                message = overviewMsg,
                                isStreaming = sessionState.isGenerating,
                                onSelectDisambiguation = { option ->
                                    onSelectDisambiguation(overviewMsg.id, option)
                                },
                                onOpenWikiEntry = { entryId, partId ->
                                    vm.openResultItem(
                                        entryId = entryId,
                                        isWideScreen = false,
                                        partId = partId,
                                    )
                                },
                                onStopGenerating = onStopAiGenerating,
                                onDismiss = onDismissAiOverview,
                                onContinueQuery = onContinueAiQuery,
                            )
                        }
                    } else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 宽屏双栏主从布局：左侧展示搜索与首页/结果列表（占 42%），右侧固定展示当前选中条目的详情（占 58%）。
 */
@Composable
private fun WideWikiContent(
    vm: WikiViewModel,
    uiState: WikiUiState,
    sessionState: WikiAssistantSessionState,
    onSubmitAiQuery: (String) -> Unit,
    onDismissAiOverview: () -> Unit,
    onStopAiGenerating: () -> Unit,
    onSelectDisambiguation: (Long, DisambiguationOption) -> Unit,
    onContinueAiQuery: () -> Unit,
) {
    val overviewMsg = sessionState.latestAssistantMessage
    val showAiOverview = sessionState.showSearchOverview && overviewMsg != null
    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight(),
        ) {
            WikiSearchBar(
                queryText = uiState.query.queryText,
                onQueryChange = { text ->
                    vm.updateQueryText(text, isWideScreen = true)
                    if (text.isBlank()) {
                        onDismissAiOverview()
                    }
                },
                showDirectionShortcuts = uiState.query.selectedKind == WikiKind.STRATAGEM,
                onSubmitSearch = { onSubmitAiQuery(uiState.query.queryText) },
            )
            Spacer(Modifier.height(12.dp))
            if (uiState.query.isHomeMode && !showAiOverview) {
                WikiHomePane(
                    kindCounts = uiState.kindCounts,
                    onSelectKind = { vm.selectKind(it) },
                )
            } else {
                WikiListPane(
                    query = uiState.query,
                    results = uiState.results,
                    isSearching = uiState.isSearching,
                    searchError = uiState.searchError,
                    selectedDetailId = uiState.currentDetailId,
                    onSelectStratagemCategory = vm::updateStratagemCategory,
                    onSelectWeaponSlot = vm::updateWeaponSlot,
                    onSelectWeaponClass = vm::updateWeaponClass,
                    onSelectEnemyFaction = vm::updateEnemyFaction,
                    onSelectEnemySizeClass = vm::updateEnemySizeClass,
                    onClearFilters = vm::clearFilters,
                    onSaveScroll = vm::saveListScroll,
                    onOpenItem = { vm.openResultItem(it, isWideScreen = true) },
                    onSelectWeaponApFilter = vm::selectWeaponApFilter,
                    onSelectWeaponTrait = vm::selectWeaponTrait,
                    onLoadPortraitBytes = vm::loadPortraitImageBytes,
                    aiOverviewKey = if (showAiOverview) sessionState.overviewTriggerSeq else null,
                    aiOverviewContent = if (showAiOverview) {
                        {
                            WikiSearchAiOverviewCard(
                                query = sessionState.overviewQuery.orEmpty(),
                                message = overviewMsg,
                                isStreaming = sessionState.isGenerating,
                                onSelectDisambiguation = { option ->
                                    onSelectDisambiguation(overviewMsg.id, option)
                                },
                                onOpenWikiEntry = { entryId, partId ->
                                    vm.openResultItem(
                                        entryId = entryId,
                                        isWideScreen = true,
                                        partId = partId,
                                    )
                                },
                                onStopGenerating = onStopAiGenerating,
                                onDismiss = onDismissAiOverview,
                                onContinueQuery = onContinueAiQuery,
                            )
                        }
                    } else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        VerticalDivider(color = WikiBorderColor)
        Spacer(Modifier.width(12.dp))
        val topEntry = uiState.currentDetailEntry
        WikiDetailPane(
            detailState = uiState.currentDetailState,
            onRetryDetail = vm::retryCurrentDetail,
            onOpenRelated = vm::openRelatedItem,
            isWideScreen = true,
            selectedEnemyTab = topEntry?.enemyTab ?: EnemyDetailTab.ENCYCLOPEDIA,
            selectedViewId = topEntry?.viewId,
            selectedPartId = topEntry?.selectedPartId,
            previewState = topEntry?.previewState ?: EnemyPartState.INTACT,
            goal = topEntry?.goal ?: RecommendationGoal.KILL,
            selectedAttackRef = topEntry?.selectedAttackRef,
            onSelectEnemyTab = vm::selectEnemyTab,
            onSelectView = vm::selectAnatomyView,
            onSelectPart = vm::selectAnatomyPart,
            onSelectGoal = vm::selectRecommendationGoal,
            onSelectAttack = vm::selectCompareAttack,
            onOpenRecommendedAttack = vm::openRecommendedAttack,
            onRetryAnalysis = vm::retryEnemyAnalysis,
            onLoadAnatomyImageBytes = vm::loadAnatomyImageBytes,
            onLoadPortraitBytes = vm::loadPortraitImageBytes,
            onLoadEnemyWeaponImageBytes = vm::loadEnemyWeaponImageBytes,
            selectedWeaponTab = topEntry?.weaponTab ?: WeaponDetailTab.ENCYCLOPEDIA,
            selectedWeaponConfigId = topEntry?.selectedWeaponConfigId,
            selectedWeaponAttackId = topEntry?.selectedWeaponAttackId,
            selectedAttachmentSlot = topEntry?.selectedAttachmentSlot,
            weaponTargetEnemyId = topEntry?.weaponTargetEnemyId,
            weaponTargetPartId = topEntry?.weaponTargetPartId,
            weaponTargetPartState = topEntry?.weaponTargetPartState ?: EnemyPartState.INTACT,
            onSelectWeaponTab = vm::selectWeaponTab,
            onSelectWeaponConfig = vm::selectWeaponConfig,
            onSelectWeaponAttack = vm::selectWeaponAttack,
            onSelectWeaponAttachmentSlot = vm::selectWeaponAttachmentSlot,
            onSelectWeaponTargetEnemy = { vm.selectWeaponTargetEnemy(it) },
            onSelectWeaponTargetPart = vm::selectWeaponTargetPart,
            onSelectWeaponTargetPartState = vm::selectWeaponTargetPartState,
            onRetryWeaponMatchup = vm::retryWeaponMatchup,
            onOpenEnemyFromWeapon = vm::openEnemyPartFromWeapon,
            onLoadWeaponAttachmentImageBytes = vm::loadWeaponAttachmentImageBytes,
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
        )
    }
}
