package cn.antares.helldiver_trainer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import cn.antares.helldiver_trainer.BuildKonfig
import cn.antares.helldiver_trainer.MR
import cn.antares.helldiver_trainer.NavRoute
import cn.antares.helldiver_trainer.ai.LocalModelManager
import cn.antares.helldiver_trainer.ai.ModelLoadStatus
import cn.antares.helldiver_trainer.bridge.DEFAULT_LLAMATIK_MODEL_FILE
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
    val localModelState by localModelManager.state.collectAsState()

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
    if (showLocalModelInfo) {
        SuperDialog(
            onDismissRequest = { showLocalModelInfo = false },
            title = "挂载本地模型",
            confirmButtonText = if (localModelState.needsStoragePermission) "前往授权" else "确认",
            confirmButtonCallback = {
                showLocalModelInfo = false
                if (localModelState.needsStoragePermission) {
                    localModelManager.requestPermission()
                }
            },
            dismissButtonText = if (localModelState.needsStoragePermission) "取消" else null,
            dismissButtonCallback = if (localModelState.needsStoragePermission) {
                { showLocalModelInfo = false }
            } else null,
            message = "开启后将从本地下载目录加载离线模型文件：$DEFAULT_LLAMATIK_MODEL_FILE\n" +
                    "路径：${localModelState.modelPath}\n" +
                    "当前状态：${localModelState.statusMessage}",
        )
    }
    if (showLocalModelErrorDialog) {
        SuperDialog(
            onDismissRequest = { showLocalModelErrorDialog = false },
            title = if (localModelState.needsStoragePermission) "需要文件访问权限" else "本地模型挂载失败",
            confirmButtonText = if (localModelState.needsStoragePermission) "前往授权" else "确认",
            confirmButtonCallback = {
                showLocalModelErrorDialog = false
                if (localModelState.needsStoragePermission) {
                    localModelManager.requestPermission()
                }
            },
            dismissButtonText = if (localModelState.needsStoragePermission) "取消" else null,
            dismissButtonCallback = if (localModelState.needsStoragePermission) {
                { showLocalModelErrorDialog = false }
            } else null,
            message = localModelState.statusMessage,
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
        ModelLoadStatus.ERROR -> if (localModelState.needsStoragePermission) {
            "挂载本地模型（需文件权限）"
        } else {
            "挂载本地模型（挂载失败）"
        }
    }
    val localModelSwitchChecked = localModelState.status == ModelLoadStatus.LOADED ||
            localModelState.status == ModelLoadStatus.LOADING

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
                SettingSwitchItem(
                    text = localModelTitle,
                    initialSwitchState = localModelSwitchChecked,
                    enabled = !isLocalModelBusy,
                    showLoadingIndicator = isLocalModelBusy,
                    showInfoIcon = true,
                    infoClickCallback = { showLocalModelInfo = true },
                    onSwitchChanged = { shouldMount ->
                        if (shouldMount) {
                            pendingLocalModelErrorDialog = true
                            localModelManager.loadModel()
                        } else {
                            pendingLocalModelErrorDialog = false
                            localModelManager.unloadModel()
                        }
                    },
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
        val titleText = when (updateState) {
            is AppViewModel.UpdateState.NewRelease -> "检测到有新版本"
            is AppViewModel.UpdateState.UpToDate -> "当前已是最新版本"
            is AppViewModel.UpdateState.Error -> "更新检查失败"
            else -> ""
        }
        val messageText = when (updateState) {
            is AppViewModel.UpdateState.NewRelease -> {
                val entity = (updateState as AppViewModel.UpdateState.NewRelease).release
                "${entity.releaseName}\n${entity.description}"
            }

            is AppViewModel.UpdateState.Error -> (updateState as AppViewModel.UpdateState.Error).message
            else -> ""
        }
        val confirmButtonText = when (updateState) {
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
                if (updateState is AppViewModel.UpdateState.NewRelease) {
                    openWebPage(
                        (updateState as? AppViewModel.UpdateState.NewRelease)?.release?.url
                            ?: LinkStore.GITHUB_REPO,
                        useSystemBrowser = true,
                    )
                }
            },
            dismissButtonText = if (updateState is AppViewModel.UpdateState.NewRelease) "取消" else null,
            dismissButtonCallback = if (updateState is AppViewModel.UpdateState.NewRelease) {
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