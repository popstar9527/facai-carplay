package local.airuize.receiver

import android.content.Context

/** 方控可执行动作。 */
enum class KeyAction {
    NONE, OPEN_HOME, SIRI,
    MEDIA_PREV, MEDIA_NEXT, MEDIA_PLAY_PAUSE,
    VOLUME_UP, VOLUME_DOWN;

    companion object {
        fun title(action: KeyAction): String = when (action) {
            NONE -> "未绑定"
            OPEN_HOME -> "打开 CarPlay 首页"
            SIRI -> "语音助手 Siri"
            MEDIA_PREV -> "上一首"
            MEDIA_NEXT -> "下一首"
            MEDIA_PLAY_PAUSE -> "播放 / 暂停"
            VOLUME_UP -> "音量加"
            VOLUME_DOWN -> "音量减"
        }
    }
}

/**
 * 键值到动作的自定义映射。键值形如 "mcu:93"（MCU 回调原始值）或 "win:87"（窗口按键 keyCode）。
 * 未学习命中时回退 [VoiceKeyPolicy] 的默认语音键行为。
 */
object KeyMapPolicy {
    private const val PREF = "receiver-ui"
    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun boundKey(c: Context, action: KeyAction): String =
        prefs(c).getString("keyMap_${action.name}", "") ?: ""

    fun bind(c: Context, action: KeyAction, key: String) {
        if (action == KeyAction.NONE || key.isBlank()) return
        prefs(c).edit().putString("keyMap_${action.name}", key).commit()
    }

    fun clear(c: Context, action: KeyAction) {
        prefs(c).edit().remove("keyMap_${action.name}").commit()
    }

    fun resetAll(c: Context) {
        KeyAction.values().forEach { if (it != KeyAction.NONE) clear(c, it) }
    }

    /** 命中自定义映射返回动作，否则 NONE。 */
    fun resolve(c: Context, key: String): KeyAction {
        if (key.isBlank()) return KeyAction.NONE
        KeyAction.values().forEach { if (it != KeyAction.NONE && boundKey(c, it) == key) return it }
        return KeyAction.NONE
    }

    // 学习模式：跨服务记录当前待绑定动作与截止时间。
    @Volatile var learningAction: KeyAction? = null
    @Volatile var learningUntil = 0L

    fun startLearn(action: KeyAction, durationMs: Long = 10000L) {
        learningAction = action
        learningUntil = android.os.SystemClock.elapsedRealtime() + durationMs
    }

    fun stopLearn() {
        learningAction = null
        learningUntil = 0L
    }
}
