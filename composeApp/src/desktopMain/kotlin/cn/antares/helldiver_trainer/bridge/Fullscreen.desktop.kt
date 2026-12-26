package cn.antares.helldiver_trainer.bridge

import androidx.compose.runtime.Composable

/**
 * Desktop 端全屏控制空实现，桌面端窗口保持常规模式。
 */
@Composable
actual fun PlatformFullscreenEffect(enabled: Boolean) {
    // Desktop 端不需要切换系统栏全屏状态
}
