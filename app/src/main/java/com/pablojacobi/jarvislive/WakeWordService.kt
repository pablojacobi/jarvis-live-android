package com.pablojacobi.jarvislive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.IBinder
import android.os.PowerManager
import android.util.Log

/**
 * Foreground service that keeps the microphone open and the wake-word engine
 * running while the screen is locked.
 */
class WakeWordService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {
    private class Session(
        val record: AudioRecord,
        val engine: WakeWordEngine,
        val tone: ToneGenerator?,
        val decision: WakeWordDecision,
        val wakeLock: PowerManager.WakeLock,
    ) {
        @Volatile var running = true
        @Volatile var thread: Thread? = null
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        Settings.prefs(this).registerOnSharedPreferenceChangeListener(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopListening()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> startListening()
        }
        return if (isRunning) START_STICKY else START_NOT_STICKY
    }

    private fun startListening() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "microphone permission missing; not starting")
            stopSelf()
            return
        }
        try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: RuntimeException) {
            Log.e(TAG, "microphone foreground service not allowed now", e)
            postStoppedNotification()
            sendState(false)
            stopSelf()
            return
        }
        // A fresh start quietly clears the "stopped" notice the previous
        // session may have left in the tray.
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(STOPPED_NOTIFICATION_ID)
        if (sessions.current() != null) return

        val activeDecision = WakeWordDecision(
            windowSize = Settings.windowSize(this),
            threshold = Settings.threshold(this),
        )
        val activeEngine = try {
            WakeWordEngine(assets, activeDecision)
        } catch (e: Exception) {
            Log.e(TAG, "could not create the wake-word engine", e)
            abortStart()
            return
        }
        val activeTone = try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        } catch (e: RuntimeException) {
            Log.e(TAG, "could not create the tone generator", e)
            activeEngine.close()
            abortStart()
            return
        }

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferSize = maxOf(minBuffer, AudioFramer.CHUNK_BYTES * 4)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: RuntimeException) {
            Log.e(TAG, "could not create the audio record", e)
            runCatching { activeEngine.close() }
            runCatching { activeTone.release() }
            abortStart()
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord could not be initialised")
            runCatching { record.release() }
            runCatching { activeEngine.close() }
            runCatching { activeTone.release() }
            abortStart()
            return
        }

        val wakeLock = try {
            (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisLive:wakeword")
                .apply {
                    setReferenceCounted(false)
                    acquire()
                }
        } catch (e: RuntimeException) {
            Log.e(TAG, "could not acquire the wake lock", e)
            runCatching { record.release() }
            runCatching { activeEngine.close() }
            runCatching { activeTone.release() }
            abortStart()
            return
        }

        val newSession = Session(record, activeEngine, activeTone, activeDecision, wakeLock)
        if (!sessions.tryInstall(newSession)) {
            // Another session won the slot; discard the resources we just built.
            newSession.running = false
            runCatching { record.release() }
            runCatching { activeEngine.close() }
            runCatching { activeTone.release() }
            runCatching { if (wakeLock.isHeld) wakeLock.release() }
            return
        }
        sendState(true)
        val worker = Thread({ listenLoop(newSession) }, "jarvis-wake-word")
        newSession.thread = worker
        try {
            worker.start()
        } catch (e: Throwable) {
            finishSession(newSession, e)
            return
        }
        Log.i(TAG, "listening threshold=${activeDecision.threshold}")
    }

    private fun abortStart() {
        postStoppedNotification()
        sendState(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun listenLoop(active: Session) {
        val pcm = ByteArray(AudioFramer.CHUNK_BYTES * 8)
        var error: Throwable? = null
        try {
            active.record.startRecording()
            if (active.record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                error = IllegalStateException(
                    "AudioRecord did not start (state=${active.record.recordingState})",
                )
            } else {
                while (active.running) {
                    val read = active.record.read(pcm, 0, pcm.size)
                    if (!active.running) break
                    if (read <= 0) {
                        error = IllegalStateException("AudioRecord.read returned $read")
                        break
                    }
                    val detection = active.engine.processPcm(pcm, read) ?: continue
                    onDetected(active, detection)
                }
            }
        } catch (e: Exception) {
            error = e
        } finally {
            finishSession(active, error)
        }
    }

    /**
     * The single owner of session teardown. Runs on the audio thread for every
     * way [listenLoop] can end and never touches another session's objects.
     */
    private fun finishSession(active: Session, error: Throwable?) {
        active.running = false
        // Detach first so a restart can install a new session while this one
        // is still releasing its own objects.
        sessions.detach(active)
        runCatching { active.record.stop() }
        runCatching { active.record.release() }
        runCatching { active.engine.close() }
        runCatching { active.tone?.release() }
        runCatching { if (active.wakeLock.isHeld) active.wakeLock.release() }
        if (error != null) {
            Log.e(TAG, "audio loop stopped", error)
        }
        // Only tear down the foreground service if nothing newer replaced us
        // while the slow cleanup was running. The check and the teardown run
        // under the coordinator lock so a concurrent start cannot slip in
        // between them.
        sessions.runIfQuiescent {
            if (error != null) {
                postStoppedNotification()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            sendState(false)
        }
    }

    private fun onDetected(active: Session, score: Float) {
        Log.i(TAG, "detected score=$score")
        val count = Settings.incrementCount(this)
        sendBroadcast(
            Intent(ACTION_DETECTED)
                .setPackage(packageName)
                .putExtra(EXTRA_SCORE, score)
                .putExtra(EXTRA_COUNT, count),
        )
        runCatching { active.tone?.startTone(ToneGenerator.TONE_PROP_ACK, 150) }
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            NOTIFICATION_ID,
            buildNotification(getString(R.string.notification_detections, count)),
        )
    }

    private fun stopListening() {
        // Detach before waiting so a new start can proceed even if the audio
        // thread does not finish within the join timeout.
        val active = sessions.stop() ?: return
        active.running = false
        // stop() unblocks read(); without it the audio thread would keep the
        // main thread waiting for up to one read (and here, up to a join).
        runCatching { active.record.stop() }
        val worker = active.thread
        if (worker != null && worker !== Thread.currentThread()) {
            worker.join(JOIN_TIMEOUT_MS)
            if (worker.isAlive) {
                Log.w(TAG, "audio thread still finishing; it owns the cleanup")
            }
        }
    }

    override fun onDestroy() {
        Settings.prefs(this).unregisterOnSharedPreferenceChangeListener(this)
        stopListening()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if (key == Settings.KEY_THRESHOLD) {
            val value = Settings.threshold(this)
            sessions.current()?.decision?.updateThreshold(value)
            Log.i(TAG, "threshold now $value")
        }
    }

    private fun sendState(running: Boolean) {
        sendBroadcast(
            Intent(ACTION_STATE)
                .setPackage(packageName)
                .putExtra(EXTRA_RUNNING, running),
        )
    }

    private fun createChannel() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(extraText: String? = null): Notification {
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(extraText ?: getString(R.string.notification_text))
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    getString(R.string.notification_stop),
                    stop,
                ).build(),
            )
            .build()
    }

    /**
     * A normal, dismissible notification for the case where the microphone
     * foreground service may not be started from the background or stopped
     * because of an audio error.
     */
    private fun postStoppedNotification() {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_stopped))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setOngoing(false)
            .build()
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(STOPPED_NOTIFICATION_ID, notification)
    }

    companion object {
        private val sessions = SessionCoordinator<Session>()

        val isRunning: Boolean get() = sessions.isRunning

        const val TAG = "JarvisWake"
        const val ACTION_STOP = "com.pablojacobi.jarvislive.STOP"
        const val ACTION_DETECTED = "com.pablojacobi.jarvislive.DETECTED"
        const val ACTION_STATE = "com.pablojacobi.jarvislive.STATE"
        const val EXTRA_SCORE = "score"
        const val EXTRA_COUNT = "count"
        const val EXTRA_RUNNING = "running"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 42
        private const val STOPPED_NOTIFICATION_ID = 43
        private const val SAMPLE_RATE = 16000
        private const val JOIN_TIMEOUT_MS = 500L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, WakeWordService::class.java))
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, WakeWordService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
