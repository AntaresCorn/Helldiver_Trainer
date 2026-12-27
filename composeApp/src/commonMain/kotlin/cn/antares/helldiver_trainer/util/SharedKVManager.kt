package cn.antares.helldiver_trainer.util

import cn.antares.helldiver_trainer.bridge.getSharedPreference
import cn.antares.helldiver_trainer.viewmodel.ArrowButtonConfig
import cn.antares.helldiver_trainer.viewmodel.ArrowButtonConfig.Companion.toArrowButtonConfig
import com.russhwolf.settings.Settings

class SharedKVManager {

    companion object {
        private const val DEFAULT_NAMESPACE = "helldiver_trainer"
        private const val INFINITE_MODE = "infinite_mode"
        private const val STRATAGEM_SELECT_MODE = "stratagem_select_mode"
        private const val SELECTED_STRATAGEM_IDS = "selected_stratagem_ids"
        private const val BUTTON_CONFIG_PORTRAIT = "button_config_portrait"
        private const val BUTTON_CONFIG_LANDSCAPE = "button_config_landscape"
        private const val SWIPE_MODE = "swipe_mode"
        private const val ACTIVE_MODEL_ID = "active_local_model_id"

        /**
         * 解析逗号分隔的已选战备 ID 字符串。
         *
         * 当 [raw] 为 `null` 或空字符串时返回空集合；否则按逗号切分后去除每段首尾空白、
         * 过滤空段并去重，返回战备 ID 集合。
         */
        internal fun parseSelectedStratagemIDs(raw: String?): Set<String> {
            if (raw.isNullOrEmpty()) return emptySet()
            return raw.split(",")
                .asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
    }

    private fun getSharedKVInstance(): Settings = getSharedPreference(DEFAULT_NAMESPACE)

    fun isInfiniteMode(): Boolean = getSharedKVInstance().getBoolean(INFINITE_MODE, false)

    fun setInfiniteMode(enabled: Boolean) = getSharedKVInstance().putBoolean(INFINITE_MODE, enabled)

    fun isStratagemSelectMode(): Boolean =
        getSharedKVInstance().getBoolean(STRATAGEM_SELECT_MODE, false)

    fun setStratagemSelectMode(enabled: Boolean) =
        getSharedKVInstance().putBoolean(STRATAGEM_SELECT_MODE, enabled)

    fun getSelectedStratagemIDs(): Set<String> =
        parseSelectedStratagemIDs(getSharedKVInstance().getStringOrNull(SELECTED_STRATAGEM_IDS))

    fun setSelectedStratagemIDs(ids: Set<String>) {
        getSharedKVInstance().putString(SELECTED_STRATAGEM_IDS, ids.joinToString(","))
    }

    fun getButtonConfigPortrait(): ArrowButtonConfig? =
        getSharedKVInstance().getStringOrNull(BUTTON_CONFIG_PORTRAIT)?.toArrowButtonConfig()

    fun setButtonConfigPortrait(config: ArrowButtonConfig) {
        getSharedKVInstance().putString(BUTTON_CONFIG_PORTRAIT, config.toString())
    }

    fun getButtonConfigLandscape(): ArrowButtonConfig? =
        getSharedKVInstance().getStringOrNull(BUTTON_CONFIG_LANDSCAPE)?.toArrowButtonConfig()

    fun setButtonConfigLandscape(config: ArrowButtonConfig) {
        getSharedKVInstance().putString(BUTTON_CONFIG_LANDSCAPE, config.toString())
    }

    fun isSwipeMode(): Boolean = getSharedKVInstance().getBoolean(SWIPE_MODE, false)

    fun setSwipeMode(enabled: Boolean) = getSharedKVInstance().putBoolean(SWIPE_MODE, enabled)

    fun getActiveModelId(): String? =
        getSharedKVInstance().getStringOrNull(ACTIVE_MODEL_ID)?.takeIf { it.isNotBlank() }

    fun setActiveModelId(modelId: String?) {
        if (modelId.isNullOrBlank()) {
            getSharedKVInstance().remove(ACTIVE_MODEL_ID)
        } else {
            getSharedKVInstance().putString(ACTIVE_MODEL_ID, modelId)
        }
    }
}