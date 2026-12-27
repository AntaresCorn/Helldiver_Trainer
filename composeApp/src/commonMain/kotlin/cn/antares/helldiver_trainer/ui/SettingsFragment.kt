package cn.antares.helldiver_trainer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import cn.antares.helldiver_trainer.BuildKonfig
import cn.antares.helldiver_trainer.MR
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.ai.LocalModelManager
import cn.antares.helldiver_trainer.ai.LocalModelSpec
import cn.antares.helldiver_trainer.ai.LocalModelState
import cn.antares.helldiver_trainer.ai.ModelDownloadStatus
import cn.antares.helldiver_trainer.ai.ModelLoadStatus
import cn.antares.helldiver_trainer.bridge.openWebPage
import cn.antares.helldiver_trainer.ic_github_mark
import cn.antares.helldiver_trainer.util.HellUtils
import cn.antares.helldiver_trainer.util.LinkStore
import cn.antares.helldiver_trainer.util.SharedKVManager
import cn.antares.helldiver_trainer.util.WindowInfoManager
import cn.antares.helldiver_trainer.util.widget.SuperButton
import cn.antares.helldiver_trainer.util.widget.SuperDialog
import cn.antares.helldiver_trainer.util.widget.SuperScaffoldTopBar
import cn.antares.helldiver_trainer.viewmodel.AppViewModel
import dev.icerock.moko.resources.compose.painterResource
import org.koin.compose.koinInject

@Composable
fun SettingsFragment(
    showBackBar: Boolean = false,
    kvManager: SharedKVManager = koinInject(),
    navController: NavHostController = LocalNavController.current,
    windowInfoManager: WindowInfoManager = koinInject(),
    localModelManager: LocalModelManager = koinInject(),
) {
    var infiniteModeState by remember { mutableStateOf(kvManager.isInfiniteMode()) }
    var stratagemSelectorState by remember { mutableStateOf(kvManager.isStratagemSelectMode()) }
    var showInfiniteModeInfo by remember { mutableStateOf(false) }
    var showCustomStratagemInfo by remember { mutableStateOf(false) }
    var showLocalModelInfo by remember { mutableStateOf(false) }
    var showLocalModelErrorDialog by remember { mutableStateOf(false) }
    var pendingLocalModelErrorDialog by remember { mutableStateOf(false) }
    var pendingDownloadConfirmSpec by remember { mutableStateOf<LocalModelSpec?>(null) }
    var pendingDownloadMetered by remember { mutableStateOf(false) }
    var showDeleteModelConfirm by remember { mutableStateOf(false) }
    val localModelState by localModelManager.state.collectAsState()

    LaunchedEffect(Unit) {
        localModelManager.refreshLocalFiles()
    }

    LaunchedEffect(localModelState.status, pendingLocalModelErrorDialog) {
        if (!pendingLocalModelErrorDialog) return@LaunchedEffect
        when (localModelState.status) {
            ModelLoadStatus.ERROR -> {
                showLocalModelErrorDialog = true
                pendingLocalModelErrorDialog = false
            }

            ModelLoadStatus.LOADED,
            ModelLoadStatus.IDLE,
                -> {
                pendingLocalModelErrorDialog = false
            }

            ModelLoadStatus.LOADING,
            ModelLoadStatus.UNLOADING,
                -> Unit
        }
    }

    if (showInfiniteModeInfo) {
        SuperDialog(
            onDismissRequest = { showInfiniteModeInfo = false },
            confirmButtonText = "确认",
            confirmButtonCallback = { showInfiniteModeInfo = false },
            message = "无限模式下，没有回合与时限，所有战备将随机排列。也可与自选战备功能配合使用",
        )
    }
    if (showCustomStratagemInfo) {
        SuperDialog(
            onDismissRequest = { showCustomStratagemInfo = false },
            confirmButtonText = "确认",
            confirmButtonCallback = { showCustomStratagemInfo = false },
            message = "设置后的战备将应用于所有模式\n若更新后加入了新战备，需要进入设置手动勾选才能生效",
        )
    }
    val requestDownloadWithConfirm: (LocalModelSpec) -> Unit = { targetSpec ->
        val metered = localModelManager.isMeteredNetwork()
        if (HellUtils.isOnPC().not() || metered) {
            pendingDownloadMetered = metered
            pendingDownloadConfirmSpec = targetSpec
        } else {
            localModelManager.startOrResumeDownload(targetSpec)
        }
    }

    if (showLocalModelInfo) {
        SuperDialog(
            onDismissRequest = { showLocalModelInfo = false },
            title = "离线 AI 模型",
            confirmButtonText = "确认",
            confirmButtonCallback = { showLocalModelInfo = false },
            message = "离线模型用于支持资料库本地 AI 问答，下载后将自动挂载并支持离线使用。\n" +
                    "占用空间：${formatSizeText(localModelState.activeSpec.sizeBytes)}\n" +
                    "当前状态：${localModelState.statusMessage}",
        )
    }
    if (showLocalModelErrorDialog) {
        SuperDialog(
            onDismissRequest = { showLocalModelErrorDialog = false },
            title = "本地模型挂载失败",
            confirmButtonText = "确认",
            confirmButtonCallback = { showLocalModelErrorDialog = false },
            message = localModelState.statusMessage,
        )
    }
    pendingDownloadConfirmSpec?.let { targetSpec ->
        val confirmMessage = if (pendingDownloadMetered) {
            "当前处于计费/移动网络，建议切换至 Wi-Fi 后再下载。\n" +
                    "离线 AI 模型大小约 ${formatSizeText(targetSpec.sizeBytes)}，支持暂停与断点续传，下载完成后将自动挂载，是否仍要立即下载？"
        } else {
            "离线 AI 模型大小约 ${formatSizeText(targetSpec.sizeBytes)}，建议在 Wi-Fi 环境下下载，支持暂停与断点续传，下载完成后将自动挂载，是否开始下载？"
        }
        SuperDialog(
            onDismissRequest = { pendingDownloadConfirmSpec = null },
            title = "下载离线 AI 模型",
            message = confirmMessage,
            confirmButtonText = "立即下载",
            confirmButtonCallback = {
                pendingDownloadConfirmSpec = null
                localModelManager.startOrResumeDownload(targetSpec)
            },
            dismissButtonText = "取消",
            dismissButtonCallback = { pendingDownloadConfirmSpec = null },
        )
    }
    if (showDeleteModelConfirm) {
        SuperDialog(
            onDismissRequest = { showDeleteModelConfirm = false },
            title = "删除离线模型",
            message = "确定要删除已下载的离线 AI 模型吗？\n删除后需要重新下载才能使用离线 AI 问答。",
            confirmButtonText = "确认删除",
            confirmButtonCallback = {
                showDeleteModelConfirm = false
                pendingLocalModelErrorDialog = false
                localModelManager.deleteActiveModel()
            },
            dismissButtonText = "取消",
            dismissButtonCallback = { showDeleteModelConfirm = false },
        )
    }

    val windowInfo by windowInfoManager.windowInfoFlow.collectAsState()
    val horizontalPadding = if (windowInfo.isTwoPaneCandidate() && windowInfo.isTabletLandscape()) {
        100.dp
    } else {
        20.dp
    }

    val isLocalModelBusy = localModelState.status == ModelLoadStatus.LOADING ||
            localModelState.status == ModelLoadStatus.UNLOADING
    val localModelTitle = when (localModelState.status) {
        ModelLoadStatus.IDLE -> "挂载本地模型"
        ModelLoadStatus.LOADING -> "挂载本地模型..."
        ModelLoadStatus.LOADED -> "挂载本地模型（已挂载）"
        ModelLoadStatus.UNLOADING -> "卸载本地模型..."
        ModelLoadStatus.ERROR -> "挂载本地模型（挂载失败）"
    }
    val localModelSwitchChecked = localModelState.status == ModelLoadStatus.LOADED ||
            localModelState.status == ModelLoadStatus.LOADING
    val hasInstalledActiveModel = remember(localModelState) {
        localModelManager.isModelDownloaded()
    } || localModelState.status == ModelLoadStatus.LOADED ||
            localModelState.status == ModelLoadStatus.LOADING ||
            localModelState.status == ModelLoadStatus.UNLOADING ||
            localModelState.downloadStatus == ModelDownloadStatus.READY ||
            localModelState.hasNewerRecommendedModel

    @Composable
    fun SettingsBody(modifier: Modifier) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SettingSwitchItem(
                    text = "自选战备",
                    initialSwitchState = stratagemSelectorState,
                    showInfoIcon = true,
                    infoClickCallback = { showCustomStratagemInfo = true },
                    showMoreEntry = true,
                    moreEntryCallback = {
                        navController.navigate(NavRoute.RouteList.StratagemSelectorPage) {
                            launchSingleTop = true
                        }
                    },
                    onSwitchChanged = {
                        stratagemSelectorState = it
                        kvManager.setStratagemSelectMode(it)
                    },
                )
                SettingSwitchItem(
                    text = "无限模式",
                    initialSwitchState = infiniteModeState,
                    showInfoIcon = true,
                    infoClickCallback = { showInfiniteModeInfo = true },
                    onSwitchChanged = {
                        infiniteModeState = it
                        kvManager.setInfiniteMode(it)
                    },
                )
                if (HellUtils.isOnPC().not()) {
                    SettingButtonItem(
                        text = "按键设置",
                        buttonText = "前往",
                        onButtonClick = {
                            navController.navigate(NavRoute.RouteList.ButtonCustomPage) {
                                launchSingleTop = true
                            }
                        },
                    )
                    var swipeMode by remember { mutableStateOf(kvManager.isSwipeMode()) }
                    SettingSwitchItem(
                        text = "滑动输入模式",
                        initialSwitchState = swipeMode,
                        onSwitchChanged = {
                            swipeMode = it
                            kvManager.setSwipeMode(it)
                        },
                    )
                }
                LocalModelManagementSection(
                    localModelState = localModelState,
                    hasInstalledActiveModel = hasInstalledActiveModel,
                    localModelTitle = localModelTitle,
                    localModelSwitchChecked = localModelSwitchChecked,
                    isLocalModelBusy = isLocalModelBusy,
                    onShowInfo = { showLocalModelInfo = true },
                    onSwitchChanged = { shouldMount ->
                        if (shouldMount) {
                            pendingLocalModelErrorDialog = true
                            localModelManager.loadModel()
                        } else {
                            pendingLocalModelErrorDialog = false
                            localModelManager.unloadModel()
                        }
                    },
                    onRequestDelete = { showDeleteModelConfirm = true },
                    onRequestDownload = requestDownloadWithConfirm,
                    onPauseDownload = { localModelManager.pauseDownload() },
                    onCancelDownload = { localModelManager.cancelDownloadAndDiscardPart() },
                    onCleanupFiles = { localModelManager.cleanupReclaimableFiles() },
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("版本号: ${BuildKonfig.VERSION_NAME}", fontSize = 12.sp)
                Spacer(modifier = Modifier.size(5.dp))
                Row {
                    SuperButton(
                        "项目仓库",
                        painterResource(MR.images.ic_github_mark),
                        onClick = { openWebPage(LinkStore.GITHUB_REPO, useSystemBrowser = true) },
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    UpdateChecker()
                }
            }
        }
    }

    if (showBackBar) {
        val extraHorizontalPadding =
            if (windowInfo.isTwoPaneCandidate() && windowInfo.isTabletLandscape()) {
                80.dp
            } else {
                0.dp
            }
        val focusRequester = remember { FocusRequester() }
        val navigateBack: () -> Unit = {
            if (navController.currentBackStackEntry?.destination?.hasRoute(
                    NavRoute.RouteList.Main.SettingsFragment::class,
                ) == true
            ) {
                navController.navigateUp()
            }
        }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        navigateBack()
                        true
                    } else {
                        false
                    }
                },
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize().padding(top = 20.dp, start = 20.dp, end = 20.dp),
                contentWindowInsets = WindowInsets(0),
                topBar = {
                    SuperScaffoldTopBar(
                        title = "设置",
                        onBack = navigateBack,
                    )
                },
            ) { innerPadding ->
                SettingsBody(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(
                            start = extraHorizontalPadding,
                            end = extraHorizontalPadding,
                            top = 12.dp,
                            bottom = 20.dp,
                        ),
                )
            }
        }
    } else {
        SettingsBody(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding, vertical = 20.dp),
        )
    }
}

@Composable
private fun SettingSwitchItem(
    text: String,
    initialSwitchState: Boolean,
    enabled: Boolean = true,
    showLoadingIndicator: Boolean = false,
    showInfoIcon: Boolean = false,
    infoClickCallback: (() -> Unit)? = null,
    showMoreEntry: Boolean = false,
    moreEntryCallback: (() -> Unit)? = null,
    onSwitchChanged: (Boolean) -> Unit,
) {
    BaseSettingItemLayout(
        title = text,
        showLoadingIndicator = showLoadingIndicator,
        showInfoIcon = showInfoIcon,
        infoClickCallback = infoClickCallback,
        showMoreEntry = showMoreEntry,
        moreEntryCallback = moreEntryCallback,
    ) {
        Switch(
            checked = initialSwitchState,
            enabled = enabled,
            onCheckedChange = { onSwitchChanged.invoke(it) },
        )
    }
}

@Composable
private fun SettingButtonItem(
    text: String,
    showInfoIcon: Boolean = false,
    infoClickCallback: (() -> Unit)? = null,
    buttonText: String,
    onButtonClick: (Boolean) -> Unit,
) {
    BaseSettingItemLayout(
        title = text,
        showInfoIcon = showInfoIcon,
        infoClickCallback = infoClickCallback,
    ) {
        Button(
            onClick = { onButtonClick.invoke(true) },
            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 1.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(buttonText, fontSize = 14.sp)
        }
    }
}

@Composable
private fun BaseSettingItemLayout(
    title: String,
    showLoadingIndicator: Boolean = false,
    showInfoIcon: Boolean = false,
    infoClickCallback: (() -> Unit)? = null,
    showMoreEntry: Boolean = false,
    moreEntryCallback: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showLoadingIndicator) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(start = 8.dp).size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    if (showInfoIcon) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(start = 5.dp).size(20.dp).clickable {
                                infoClickCallback?.invoke()
                            },
                        )
                    }
                }
                if (showMoreEntry) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.padding(start = 8.dp, end = 2.dp)
                            .size(20.dp)
                            .clickable { moreEntryCallback?.invoke() },
                    )
                }
            }
            content()
        }
        HorizontalDivider()
    }
}

@Composable
private fun UpdateChecker(vm: AppViewModel = koinInject()) {
    val updateState by vm.state.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    var pendingShowDialog by remember { mutableStateOf(false) }

    @Composable
    fun UpdateDialog() {
        val currentState = updateState
        val titleText = when (currentState) {
            is AppViewModel.UpdateState.NewRelease -> "检测到有新版本"
            is AppViewModel.UpdateState.UpToDate -> "当前已是最新版本"
            is AppViewModel.UpdateState.Error -> "更新检查失败"
            else -> ""
        }
        val messageText = when (currentState) {
            is AppViewModel.UpdateState.NewRelease -> {
                val release = currentState.release
                if (release.description.isNotBlank()) {
                    "${release.releaseName}\n${release.description}"
                } else {
                    release.releaseName
                }
            }

            is AppViewModel.UpdateState.Error -> currentState.message
            else -> ""
        }
        val confirmButtonText = when (currentState) {
            is AppViewModel.UpdateState.NewRelease -> "前往下载"
            is AppViewModel.UpdateState.UpToDate,
            is AppViewModel.UpdateState.Error,
                -> "确认"

            else -> ""
        }
        SuperDialog(
            onDismissRequest = { showDialog = false },
            confirmButtonText = confirmButtonText,
            confirmButtonCallback = {
                showDialog = false
                if (currentState is AppViewModel.UpdateState.NewRelease) {
                    openWebPage(
                        currentState.downloadUrl.ifBlank { LinkStore.GITHUB_REPO },
                        useSystemBrowser = true,
                    )
                }
            },
            dismissButtonText = if (currentState is AppViewModel.UpdateState.NewRelease) "取消" else null,
            dismissButtonCallback = if (currentState is AppViewModel.UpdateState.NewRelease) {
                {
                    showDialog = false
                }
            } else null,
            title = titleText,
            message = messageText,
        )
    }

    LaunchedEffect(updateState, pendingShowDialog) {
        when (updateState) {
            is AppViewModel.UpdateState.NewRelease,
            is AppViewModel.UpdateState.UpToDate,
            is AppViewModel.UpdateState.Error,
                -> {
                if (pendingShowDialog) {
                    showDialog = true
                    pendingShowDialog = false
                }
            }

            else -> {}
        }
    }

    LaunchedEffect(Unit) {
        if (HellUtils.checkedUpdate.not()) {
            vm.checkForUpdates()
            HellUtils.checkedUpdate = true
        }
    }

    if (showDialog) {
        UpdateDialog()
    }

    Button(
        onClick = {
            if (updateState is AppViewModel.UpdateState.NewRelease) {
                showDialog = true
            } else {
                vm.checkForUpdates()
                pendingShowDialog = true
            }
        },
    ) {
        if (updateState is AppViewModel.UpdateState.NewRelease) {
            Box(
                modifier = Modifier
                    .padding(end = 2.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Color.Red)
                    .align(Alignment.Top),
            )
        }
        Text("检查更新", fontSize = 14.sp)
        Icon(
            Icons.Rounded.SystemUpdate,
            contentDescription = null,
            modifier = Modifier
                .padding(start = 5.dp)
                .size(18.dp),
        )
    }
}

@Composable
private fun LocalModelManagementSection(
    localModelState: LocalModelState,
    hasInstalledActiveModel: Boolean,
    localModelTitle: String,
    localModelSwitchChecked: Boolean,
    isLocalModelBusy: Boolean,
    onShowInfo: () -> Unit,
    onSwitchChanged: (Boolean) -> Unit,
    onRequestDelete: () -> Unit,
    onRequestDownload: (LocalModelSpec) -> Unit,
    onPauseDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onCleanupFiles: () -> Unit,
) {
    val isDownloadingOrVerifying =
        localModelState.downloadStatus == ModelDownloadStatus.DOWNLOADING ||
                localModelState.downloadStatus == ModelDownloadStatus.VERIFYING
    val showDownloadCard =
        !hasInstalledActiveModel || localModelState.downloadStatus != ModelDownloadStatus.READY

    if (hasInstalledActiveModel) {
        SettingSwitchItem(
            text = localModelTitle,
            initialSwitchState = localModelSwitchChecked,
            enabled = !isLocalModelBusy,
            showLoadingIndicator = isLocalModelBusy,
            showInfoIcon = true,
            infoClickCallback = onShowInfo,
            onSwitchChanged = onSwitchChanged,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "已下载 · 占用空间 ${formatSizeText(localModelState.activeSpec.sizeBytes)}",
                color = Color.LightGray,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CompactSecondaryButton(
                text = "删除模型",
                enabled = !isLocalModelBusy && !isDownloadingOrVerifying,
                onClick = onRequestDelete,
            )
        }
        HorizontalDivider()
    }

    if (showDownloadCard) {
        Spacer(modifier = Modifier.height(10.dp))
        LocalModelDownloadCard(
            localModelState = localModelState,
            isUpgradeDownload = hasInstalledActiveModel,
            onRequestDownload = onRequestDownload,
            onPauseDownload = onPauseDownload,
            onCancelDownload = onCancelDownload,
        )
    }

    if (localModelState.hasNewerRecommendedModel &&
        localModelState.downloadStatus == ModelDownloadStatus.READY
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        LocalModelNoticeCard(
            message = "发现新版离线 AI 模型（约 ${formatSizeText(localModelState.recommendedSpec.sizeBytes)}）",
            actionText = "下载并更新",
            isPrimaryAction = true,
            onActionClick = { onRequestDownload(localModelState.recommendedSpec) },
        )
    }

    if (localModelState.reclaimableFiles.isNotEmpty()) {
        val reclaimableBytes =
            localModelState.reclaimableFiles.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val shouldCleanAndDownload =
            localModelState.incompatibleLegacyFiles.isNotEmpty() &&
                    !hasInstalledActiveModel &&
                    !isDownloadingOrVerifying
        Spacer(modifier = Modifier.height(10.dp))
        if (shouldCleanAndDownload) {
            LocalModelNoticeCard(
                message = "旧版模型不再兼容当前版本，可清理 ${formatSizeText(reclaimableBytes)}",
                actionText = "清理并下载新模型",
                isPrimaryAction = true,
                onActionClick = {
                    onCleanupFiles()
                    onRequestDownload(localModelState.recommendedSpec)
                },
            )
        } else {
            LocalModelNoticeCard(
                message = "可清理旧模型缓存（${formatSizeText(reclaimableBytes)}）",
                actionText = "清理",
                isPrimaryAction = false,
                onActionClick = onCleanupFiles,
            )
        }
    }

    if (!hasInstalledActiveModel) {
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider()
    }
}

@Composable
private fun LocalModelDownloadCard(
    localModelState: LocalModelState,
    isUpgradeDownload: Boolean,
    onRequestDownload: (LocalModelSpec) -> Unit,
    onPauseDownload: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    val targetSpec = localModelState.downloadingSpec ?: localModelState.recommendedSpec
    val title = if (isUpgradeDownload) {
        "更新离线 AI 模型"
    } else {
        "离线 AI 模型"
    }
    val totalBytes = localModelState.totalBytes.takeIf { it > 0L }
        ?: targetSpec.sizeBytes.coerceAtLeast(1L)
    val downloadedBytes = localModelState.downloadedBytes.coerceIn(0L, totalBytes)
    val fraction = (downloadedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(durationMillis = 350),
    )

    LocalModelCardSurface {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (localModelState.downloadStatus) {
                ModelDownloadStatus.DOWNLOADING -> {
                    LinearProgressIndicator(
                        progress = { animatedFraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.14f),
                    )
                    Text(
                        text = "正在下载 · ${formatSizeText(downloadedBytes)} / ${
                            formatSizeText(
                                totalBytes,
                            )
                        } · ${formatSpeedText(localModelState.speedBytesPerSec)}",
                        color = Color.LightGray,
                        fontSize = 12.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactSecondaryButton(text = "暂停", onClick = onPauseDownload)
                        CompactSecondaryButton(text = "取消", onClick = onCancelDownload)
                    }
                }

                ModelDownloadStatus.VERIFYING -> {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.14f),
                    )
                    Text(
                        text = "正在校验文件完整性...",
                        color = Color.LightGray,
                        fontSize = 12.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactSecondaryButton(text = "暂停", enabled = false, onClick = {})
                        CompactSecondaryButton(text = "取消", enabled = false, onClick = {})
                    }
                }

                ModelDownloadStatus.PAUSED -> {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.14f),
                    )
                    Text(
                        text = "已暂停（已下载 ${formatSizeText(downloadedBytes)} / ${
                            formatSizeText(
                                totalBytes,
                            )
                        }，支持断点续传）",
                        color = Color.LightGray,
                        fontSize = 12.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactPrimaryButton(
                            text = "继续下载",
                            onClick = { onRequestDownload(targetSpec) },
                        )
                        CompactSecondaryButton(text = "取消", onClick = onCancelDownload)
                    }
                }

                ModelDownloadStatus.ERROR -> {
                    Text(
                        text = localModelState.downloadErrorMessage ?: "模型下载失败",
                        color = Color(0xFFFF8A80),
                        fontSize = 12.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactPrimaryButton(
                            text = "重试下载",
                            onClick = { onRequestDownload(targetSpec) },
                        )
                        if (localModelState.downloadedBytes > 0L) {
                            CompactSecondaryButton(
                                text = "清除缓存",
                                onClick = onCancelDownload,
                            )
                        }
                    }
                }

                ModelDownloadStatus.NOT_DOWNLOADED,
                ModelDownloadStatus.READY,
                    -> {
                    Text(
                        text = "下载后将自动挂载并开启离线 AI 问答（约 ${
                            formatSizeText(
                                localModelState.recommendedSpec.sizeBytes,
                            )
                        }）",
                        color = Color.LightGray,
                        fontSize = 12.sp,
                    )
                    CompactPrimaryButton(
                        text = "下载模型",
                        onClick = { onRequestDownload(localModelState.recommendedSpec) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalModelNoticeCard(
    message: String,
    actionText: String,
    isPrimaryAction: Boolean,
    onActionClick: () -> Unit,
) {
    LocalModelCardSurface {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            if (isPrimaryAction) {
                CompactPrimaryButton(text = actionText, onClick = onActionClick)
            } else {
                CompactSecondaryButton(text = actionText, onClick = onActionClick)
            }
        }
    }
}

@Composable
private fun LocalModelCardSurface(
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF2B2B2B),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
    ) {
        content()
    }
}

@Composable
private fun CompactPrimaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 1.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = Color.Gray,
            disabledContentColor = Color.Black,
        ),
    ) {
        Text(text = text, fontSize = 12.sp)
    }
}

@Composable
private fun CompactSecondaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 1.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = Color.White,
            disabledContentColor = Color.Gray,
        ),
        border = BorderStroke(
            1.dp,
            if (enabled) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
        ),
    ) {
        Text(text = text, fontSize = 12.sp)
    }
}

private fun formatSizeText(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val kb = 1024L
    val mb = kb * 1024L
    val gb = mb * 1024L
    return when {
        safe >= gb -> "${formatScaledDecimal(safe, gb, 2)} GB"
        safe >= mb -> "${formatScaledDecimal(safe, mb, 1)} MB"
        safe >= kb -> "${safe / kb} KB"
        else -> "$safe B"
    }
}

private fun formatSpeedText(bytesPerSec: Long): String {
    val safe = bytesPerSec.coerceAtLeast(0L)
    val kb = 1024L
    val mb = kb * 1024L
    return when {
        safe >= mb -> "${formatScaledDecimal(safe, mb, 1)} MB/s"
        safe >= kb -> "${safe / kb} KB/s"
        else -> "$safe B/s"
    }
}

private fun formatScaledDecimal(value: Long, unit: Long, decimals: Int): String {
    var scale = 1L
    repeat(decimals) { scale *= 10L }
    val scaled = (value * scale + unit / 2L) / unit
    val whole = scaled / scale
    val frac = (scaled % scale).toString().padStart(decimals, '0')
    return "$whole.$frac"
}