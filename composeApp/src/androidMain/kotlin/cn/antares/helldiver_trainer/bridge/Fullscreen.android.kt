package cn.antares.helldiver_trainer.bridge

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import cn.antares.helldiver_trainer.BaseActivity

/**
 * Android 端全屏控制实现，委托当前宿主 [BaseActivity] 切换沉浸式全屏与正常系统栏模式。
 */
@Composable
actual fun PlatformFullscreenEffect(enabled: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) { context.findBaseActivity() }
    DisposableEffect(activity, enabled) {
        activity?.setFullscreen(enabled)
        onDispose {
            if (enabled) {
                activity?.setFullscreen(false)
            }
        }
    }
}

private tailrec fun Context.findBaseActivity(): BaseActivity? = when (this) {
    is BaseActivity -> this
    is ContextWrapper -> baseContext.findBaseActivity()
    else -> null
}
