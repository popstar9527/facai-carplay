package local.airuize.receiver

import android.app.Service
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.*

/** Receive the firmware's existing key callback only; never send commands to MCU. */
class SteeringVoiceService : Service() {
    private val lock = Any()
    private var stopped = false
    private var remote: IBinder? = null
    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == IBinder.INTERFACE_TRANSACTION) { reply?.writeString(CALLBACK); return true }
            if (code != 1) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(CALLBACK)
            val raw = data.readInt()
            val mcuKey = "mcu:${raw and 255}"
            if (SystemClock.elapsedRealtime() < VoiceKeyJournal.captureUntil)
                VoiceKeyJournal.add("MCU按键检测：原始值=$raw；语音键=${VoiceKeyPolicy.isMcuVoice(raw)}")

            // 学习模式：捕获本次 MCU 键并绑定到待学习动作
            if (SystemClock.elapsedRealtime() < KeyMapPolicy.learningUntil) {
                val learn = KeyMapPolicy.learningAction
                if (learn != null) {
                    KeyMapPolicy.bind(this@SteeringVoiceService, learn, mcuKey)
                    VoiceKeyJournal.add("按键学习：${KeyAction.title(learn)} 绑定 $mcuKey")
                    KeyMapPolicy.stopLearn()
                    reply?.writeNoException()
                    return true
                }
            }

            var mapped = KeyMapPolicy.resolve(this@SteeringVoiceService, mcuKey)
            if (mapped == KeyAction.NONE) {
                // MCU 字节若对应标准媒体键码，同样按内置默认表触发（对齐 CarUp），再回落语音键识别。
                mapped = KeyMapPolicy.builtInWindowAction(raw and 255) ?: KeyAction.NONE
            }
            if (mapped == KeyAction.NONE) {
                mapped = when (VoiceKeyPolicy.mcuAction(raw)) {
                    VoiceKeyPolicy.Action.SIRI -> KeyAction.SIRI
                    VoiceKeyPolicy.Action.OPEN -> KeyAction.OPEN_HOME
                    null -> KeyAction.NONE
                }
            }
            if (mapped != KeyAction.NONE) {
                synchronized(lock) {
                    if (!stopped && getSharedPreferences("receiver-ui", MODE_PRIVATE).getBoolean("steeringVoice", true)) {
                        val gateAction = when (mapped) {
                            KeyAction.SIRI -> VoiceKeyPolicy.Action.SIRI
                            KeyAction.OPEN_HOME -> VoiceKeyPolicy.Action.OPEN
                            else -> null
                        }
                        if (gateAction == null || VoiceKeyJournal.gate.accept(SystemClock.elapsedRealtime(), gateAction)) {
                            VoiceKeyJournal.add("方控键：MCU=${raw and 255}；动作=$mapped；会话未连接=打开首页，已连接=执行对应命令")
                            try {
                                startActivity(Intent(this@SteeringVoiceService, ReceiverActivity::class.java)
                                    .setAction(if(mapped==KeyAction.SIRI) SIRI_ACTION else VOICE_ACTION)
                                    .putExtra("action", mapped.name)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                            } catch (error: Exception) { VoiceKeyJournal.add("方控键启动失败：${error.javaClass.simpleName}") }
                        }
                    }
                }
            }
            reply?.writeNoException()
            return true
        }
    }
    override fun onCreate() {
        super.onCreate()
        val launch = PendingIntent.getActivity(this, 0, Intent(this, ReceiverActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT)
        startForeground(13, Notification.Builder(this).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("CarPlay mini · 方向盘语音键")
            .setContentText("点击语音键：打开 CarPlay / 调用 Siri").setContentIntent(launch).setOngoing(true).build())
        Thread({
            synchronized(lock) {
                if (stopped) return@Thread
                try {
                    val manager = Class.forName("android.os.ServiceManager")
                    val binder = manager.getMethod("getService", String::class.java).invoke(null, "skypine_keyservice") as? IBinder
                        ?: throw IllegalStateException()
                    check(binder.interfaceDescriptor == INTERFACE)
                    transact(binder, 2)
                    remote = binder
                    VoiceKeyJournal.add("方向盘服务：MCU回调注册成功（实际按钮响应待实测）")
                } catch (error: Exception) {
                    VoiceKeyJournal.add("方向盘服务注册失败：${error.javaClass.simpleName}；前台按键入口仍可用")
                    stopSelf()
                }
            }
        }, "legacy-steering-register").apply { isDaemon = true; start() }
    }
    private fun transact(binder: IBinder, code: Int) {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(INTERFACE); data.writeStrongBinder(callback)
            check(binder.transact(code, data, reply, 0))
            reply.readException()
        } finally { reply.recycle(); data.recycle() }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!getSharedPreferences("receiver-ui", MODE_PRIVATE).getBoolean("steeringVoice", true)) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        synchronized(lock) {
            stopped = true
            remote?.let { try { transact(it, 3) } catch (error: Exception) { VoiceKeyJournal.add("方向盘服务注销异常：${error.javaClass.simpleName}") } }
            remote = null
        }
        stopForeground(true); super.onDestroy()
    }
    companion object {
        const val SIRI_ACTION = "local.airuize.diplaylegacy.STEERING_SIRI"
        const val VOICE_ACTION = "local.airuize.diplaylegacy.STEERING_VOICE"
        private const val INTERFACE = "android.app.skypine.mcukey.IKeyService"
        private const val CALLBACK = "android.app.skypine.mcukey.IKeyCallBack"
    }
}
