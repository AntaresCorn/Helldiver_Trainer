package cn.antares.helldiver_trainer

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import cn.antares.helldiver_trainer.ui.App

class MainActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initResource()
        setContent {
            App()
        }
    }

    override fun onDestroy() {
        releaseResource()
        super.onDestroy()
    }

    private fun initResource() {
        appContext = applicationContext
        currentActivity = this
        AndroidSoundPlayer.instance.init(this)
    }

    private fun releaseResource() {
        currentActivity = null
        AndroidSoundPlayer.instance.release()
    }

    companion object {
        @Volatile
        var appContext: Context? = null
            private set

        var currentActivity: MainActivity? = null
            private set
    }
}
