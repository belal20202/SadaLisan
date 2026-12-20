package com.sadalisan.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.*
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
}

private fun conds(wifi: Boolean): DownloadConditions =
    DownloadConditions.Builder().apply { if (wifi) requireWifi() }.build()

suspend fun downloadTranslation(src: String, tgt: String, wifiOnly: Boolean) {
    val t = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(tgt).build()
    )
    try {
        t.downloadModelIfNeeded(conds(wifiOnly)).await()
    } finally {
        t.close()
    }
}

class CaptureService : Service() {
    companion object {
        const val STOP = "com.sadalisan.app.STOP"
        const val CH = "sada_capture"
    }

    private val main = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    private var overlay: SubtitleOverlay? = null
    private var translator: Translator? = null
    private val seq = AtomicLong(0)
    private var started = false

    @Volatile
    private var destroyed = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Cfg.init(applicationContext)
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        started = true
        val tx = Tx(Cfg.s.appLang)
        goForeground(tx)
        Bus.error = ""
        Bus.running = true
        Bus.stage = 1
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra("data", Intent::class.java)
        else
            @Suppress("DEPRECATION") intent?.getParcelableExtra<Intent>("data")
        if (data == null) {
            fail("no projection data")
            return START_NOT_STICKY
        }
        try {
            setupCapture(code, data)
        } catch (e: Throwable) {
            fail(e.message ?: e.javaClass.simpleName)
            return START_NOT_STICKY
        }
        overlay = SubtitleOverlay(this).also { it.show() }
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = sc
        sc.launch {
            try {
                work(tx)
            } catch (e: CancellationException) {
                // stopped
            } catch (e: Throwable) {
                if (!destroyed) main.post { fail(e.message ?: e.javaClass.simpleName) }
            }
        }
        return START_NOT_STICKY
    }

    private fun fail(msg: String) {
        Bus.error = msg
        stopSelf()
    }

    private fun goForeground(tx: Tx) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, tx.g("app"), NotificationManager.IMPORTANCE_LOW)
        )
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, CaptureService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(tx.g("app"))
            .setContentText(tx.g("listening"))
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_stat), tx.g("stop"), stopPi
                ).build()
            )
            .build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
    }

    private fun setupCapture(code: Int, data: Intent) {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) throw IllegalStateException("RECORD_AUDIO")
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(code, data)
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                main.post { stopSelf() }
            }
        }, main)
        projection = p
        val cfg = AudioPlaybackCaptureConfiguration.Builder(p)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val fmt = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(16000)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val min = AudioRecord.getMinBufferSize(
            16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        record = AudioRecord.Builder()
            .setAudioFormat(fmt)
            .setBufferSizeInBytes(maxOf(min * 4, 32000))
            .setAudioPlaybackCaptureConfig(cfg)
            .build()
    }

    private suspend fun CoroutineScope.work(tx: Tx) {
        val s = Cfg.s
        val src = s.srcLang
        val tgt = s.tgtLang
        if (!ModelManager.installed(this@CaptureService, src))
            throw IllegalStateException(tx.g("need_model"))
        if (src != tgt) {
            val t = Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(tgt).build()
            )
            translator = t
            t.downloadModelIfNeeded(conds(s.wifiOnly)).await()
        }
        val model = Model(ModelManager.dir(this@CaptureService, src).absolutePath)
        val rec = Recognizer(model, 16000f)
        try {
            val ar = record ?: throw IllegalStateException("audio")
            ar.startRecording()
            main.post { Bus.stage = 2 }
            val buf = ByteArray(4096)
            var lastPartial = ""
            var lastT = 0L
            while (isActive) {
                val n = ar.read(buf, 0, buf.size)
                if (n < 0) {
                    if (destroyed) break
                    throw IllegalStateException("audio read error $n")
                }
                if (n == 0) continue
                if (rec.acceptWaveForm(buf, n)) {
                    val text = JSONObject(rec.result).optString("text")
                    lastPartial = ""
                    if (text.isNotBlank()) push(text, true)
                } else if (s.liveMode) {
                    val p = JSONObject(rec.partialResult).optString("partial")
                    val now = System.currentTimeMillis()
                    if (p.isNotBlank() && p != lastPartial && now - lastT > 350) {
                        lastPartial = p
                        lastT = now
                        push(p, false)
                    }
                }
            }
        } finally {
            rec.close()
            model.close()
        }
    }

    private fun push(orig: String, final: Boolean) {
        val my = seq.incrementAndGet()
        val t = translator
        if (t == null) {
            deliver(orig, orig, final)
            return
        }
        t.translate(orig).addOnSuccessListener { out ->
            if (final || my == seq.get()) deliver(orig, out, final)
        }
    }

    private fun deliver(o: String, tr: String, final: Boolean) {
        main.post {
            if (destroyed) return@post
            overlay?.update(o, tr)
            Bus.original = o
            Bus.translated = tr
            if (final && Cfg.s.saveHistory) History.add(applicationContext, o, tr)
        }
    }

    override fun onDestroy() {
        destroyed = true
        try { record?.stop() } catch (_: Throwable) {}
        scope?.cancel()
        record?.release()
        projection?.stop()
        overlay?.remove()
        translator?.close()
        Bus.running = false
        Bus.stage = 0
        super.onDestroy()
    }
}
