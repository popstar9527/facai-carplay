package local.airuize.receiver

import android.content.Context
import android.media.MediaCodecList
import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.media.MediaAudioBuffer

/** Values are validated before any protocol advertisement, regardless of UI input. */
data class ReceiverSettings(
    val width: Int = 1024, val height: Int = 576, val fps: Int = 30,
    val scale: Int = 10, val physicalMm: Int = 200, val physicalHeight: Boolean = false,
    val inset: Int = 0, val bufferMillis: Int = 350, val volume: Int = 100,
    val navigationDuck: Boolean = false, val audioFocus: Boolean = true,
    val networkMode: String = "direct", val language: String = "zh",
    val hevc: Boolean = false, val opus: Boolean = false,
    val reconnect: Boolean = true, val bootConnect: Boolean = true,
    val background: Boolean = true, val microphone: Boolean = true, val gps: Boolean = true,
    val insetTop: Int = -1, val insetBottom: Int = -1, val insetLeft: Int = -1, val insetRight: Int = -1,
    val drawOutside: Boolean = true, val rightHandDrive: Boolean = false,
    val fullScreen:Boolean=true,val mediaChannel:Int=0,val navigationChannel:Int=0,
    val robustMode: Boolean = false,
) {
    /** Conservative link-friendly profile: lower resolution, lower frame rate, larger audio buffer, no HEVC. */
    fun effectiveWidth() = if (robustMode) 800 else width
    fun effectiveHeight() = if (robustMode) 480 else height
    fun effectiveFps() = if (robustMode) 20 else fps
    fun effectiveBufferMillis() = if (robustMode) 400 else bufferMillis
    fun effectiveHevc() = hevc && !robustMode
    fun display(realW: Int = 0, realH: Int = 0): AirPlayDisplayConfig {
        var baseW = effectiveWidth()
        var baseH = effectiveHeight()
        // 按车机真实屏幕宽高比自适应：以基准宽度推算高度，消除两侧/上下内黑边。
        if (realW > 0 && realH > 0) {
            val ratio = realW.toDouble() / realH
            baseH = kotlin.math.round(baseW / ratio).toInt().coerceIn(360, 1080)
        }
        val pixels = CarPlayDisplayScale.apply(AirPlayDisplayConfig(baseW, baseH), scale)
        val mm = AirPlayDisplaySettings.resolvePhysicalSizeMm(pixels.widthPixels, pixels.heightPixels, baseW, baseH,
            physicalMm, if (physicalHeight) AirPlayPhysicalSizeBasis.HEIGHT else AirPlayPhysicalSizeBasis.WIDTH)
        val edge = inset.coerceIn(0, minOf(pixels.widthPixels, pixels.heightPixels) / 4)
        return pixels.copy(fps = effectiveFps(), widthPhysicalMm = mm.widthMm, heightPhysicalMm = mm.heightMm,
            safeArea = AirPlayInsets((if(insetTop<0) edge else insetTop.coerceIn(0,pixels.heightPixels/4)),
                (if(insetBottom<0) edge else insetBottom.coerceIn(0,pixels.heightPixels/4)),
                (if(insetLeft<0) edge else insetLeft.coerceIn(0,pixels.widthPixels/4)),
                (if(insetRight<0) edge else insetRight.coerceIn(0,pixels.widthPixels/4))), safeAreaDrawOutside=drawOutside)
    }
    companion object {
        fun read(context: Context): ReceiverSettings {
            val p = context.getSharedPreferences("receiver-ui", Context.MODE_PRIVATE)
            return ReceiverSettings(
                p.getInt("width", if(p.getBoolean("lowResolution", false)) 800 else 1024).coerceIn(640, 1920),
                p.getInt("height", if(p.getBoolean("lowResolution", false)) 480 else 576).coerceIn(360, 1080),
                AirPlayDisplaySettings.sanitizeFps(p.getInt("fps", 30)), CarPlayDisplayScale.sanitize(p.getInt("scale", 10)),
                AirPlayDisplaySettings.sanitizeWidthPhysicalMm(p.getInt("physicalMm", 200)), p.getBoolean("physicalHeight", false),
                p.getInt("inset", 0).coerceIn(0, 120), MediaAudioBuffer.sanitize(p.getInt("bufferMillis", 350)),
                p.getInt("volume", 100).coerceIn(0, 100), p.getBoolean("navigationDuck", false), p.getBoolean("audioFocus", true),
                p.getString("networkMode", "direct")!!.takeIf { it in listOf("saved", "app", "direct", "router") } ?: "direct",
                p.getString("language", "zh")!!.takeIf { it in listOf("system", "zh", "en", "ar", "es", "ru") } ?: "en",
                p.getBoolean("hevc", false), p.getBoolean("opus", false), p.getBoolean("reconnect", true),
                p.getBoolean("bootConnect", true), p.getBoolean("background", true),
                p.getBoolean("microphonePcm", true), p.getBoolean("vehicleGps", true),
                p.getInt("insetTop",-1),p.getInt("insetBottom",-1),p.getInt("insetLeft",-1),p.getInt("insetRight",-1),
                p.getBoolean("drawOutside",true),p.getBoolean("rightHandDrive",false),
                p.getBoolean("fullScreen",true),AudioOverridePolicy.sanitize(p.getInt("mediaChannel",0)),AudioOverridePolicy.sanitize(p.getInt("navigationChannel",0)),
                p.getBoolean("robustMode",false))
        }
    }
}

object CodecCapabilities {
    fun names(mime: String, encoder: Boolean = false): List<String> = try {
        (0 until MediaCodecList.getCodecCount()).map { MediaCodecList.getCodecInfoAt(it) }
            .filter { it.isEncoder == encoder && it.supportedTypes.any { type -> type.equals(mime, true) } }.map { it.name }
    } catch (_: Exception) { emptyList() }
    fun hevc() = names("video/hevc").isNotEmpty()
    /** 固件 MediaCodec 是否具备 Opus 解码器（不依赖软件软解兜底）。 */
    fun mediaOpusDecoder() = names("audio/opus").isNotEmpty()
    /**
     * 车机是否可解 Opus 下行：固件 MediaCodec 解码器，或打包内置的纯软件 concentus 软解兜底。
     * 老车机固件无 Opus codec 时仍由软件解码接住，避免音频流被直接丢弃。
     */
    fun opus() = mediaOpusDecoder() || true
}

/** Mirrors upstream focus arbitration; navigation ducking is an explicit optional extension. */
class LegacyAudioCoordinator(context: Context?, private val settings: ReceiverSettings, private val log: (String)->Unit) {
    private val manager = context?.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
    private val tracks = LinkedHashMap<android.media.AudioTrack, com.shilapi.xcertplay.media.AudioChannel>()
    private var focus: com.shilapi.xcertplay.media.AudioChannel? = null
    private var duck = false
    private val listener = android.media.AudioManager.OnAudioFocusChangeListener { change -> synchronized(this) {
        if (change == android.media.AudioManager.AUDIOFOCUS_GAIN) duck = false
        if (change == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) duck = true
        volumes(); log("Audio focus change=$change tracks=${tracks.size}")
    } }
    @Synchronized internal fun acquire(track: android.media.AudioTrack, channel: com.shilapi.xcertplay.media.AudioChannel) {
        tracks[track] = channel; refresh(); volumes()
        val callManager = manager
        if (channel == com.shilapi.xcertplay.media.AudioChannel.PHONE && callManager != null) {
            runCatching {
                log("Call route state: mode=${callManager.mode} speaker=${callManager.isSpeakerphoneOn} sco=${callManager.isBluetoothScoOn} voiceVolume=${callManager.getStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL)}/${callManager.getStreamMaxVolume(android.media.AudioManager.STREAM_VOICE_CALL)} musicVolume=${callManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)}")
            }.onFailure { log("Call route state unavailable: ${it.javaClass.simpleName}") }
        }
    }
    @Synchronized fun release(track: android.media.AudioTrack) { tracks.remove(track); refresh(); volumes() }
    private fun refresh() {
        val next = tracks.values.filter { it != com.shilapi.xcertplay.media.AudioChannel.NAVIGATION }.maxByOrNull {
            when(it) { com.shilapi.xcertplay.media.AudioChannel.MEDIA -> 3; com.shilapi.xcertplay.media.AudioChannel.PHONE -> 2; else -> 1 }
        }
        if (next == focus) return
        if (focus != null) manager?.abandonAudioFocus(listener)
        focus = next
        if (next == null || manager == null || !settings.audioFocus) return
        val gain = when(next) {
            com.shilapi.xcertplay.media.AudioChannel.MEDIA -> android.media.AudioManager.AUDIOFOCUS_GAIN
            com.shilapi.xcertplay.media.AudioChannel.PHONE -> android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            else -> android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        }
        val stream = LegacyAudioRoutePolicy.focusStream(next.name)
        log("Audio focus channel=$next stream=$stream gain=$gain result=${manager.requestAudioFocus(listener, stream, gain)}")
    }
    private fun volumes() {
        val navigation = settings.navigationDuck && tracks.values.any { it == com.shilapi.xcertplay.media.AudioChannel.NAVIGATION }
        tracks.forEach { (track, channel) ->
            val volume = settings.volume / 100f * if (duck || navigation && channel == com.shilapi.xcertplay.media.AudioChannel.MEDIA) 0.2f else 1f
            log("Audio gain channel=$channel configured=${settings.volume}% effective=$volume focusDuck=$duck navigationDuck=$navigation")
            runCatching { track.setStereoVolume(volume, volume) }
        }
    }
}
