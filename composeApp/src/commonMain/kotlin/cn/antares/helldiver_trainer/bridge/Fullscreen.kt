package cn.antares.helldiver_trainer.bridge

import androidx.compose.runtime.Composable

/**
 * 跨平台全屏模式控制桥接组件，各平台按自身窗口机制控制沉浸式全屏状态。
 */
@Composable
expect fun PlatformFullscreenEffect(enabled: Boolean)
