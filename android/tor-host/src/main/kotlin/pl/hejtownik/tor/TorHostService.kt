package pl.hejtownik.tor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.DeadObjectException
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import java.util.concurrent.CopyOnWriteArraySet

class TorHostService : Service() {
    private val clients = CopyOnWriteArraySet<Messenger>()
    private val worker = HandlerThread("tor-status")
    private lateinit var workerHandler: Handler
    private val incoming = Messenger(IncomingHandler(Looper.getMainLooper()))

    @Volatile
    private var last: TorStatus? = null

    @Volatile
    private var spec: TorNotificationSpec? = null

    private var begun = false

    @Volatile
    private var stopping = false

    override fun onCreate() {
        super.onCreate()
        worker.start()
        workerHandler = Handler(worker.looper)
        TorRunnerRegistry.onRunnerStopped { runnerStopped() }
    }

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val given = TorNotificationSpec.from(intent)
        if (given != null) spec = given

        val entered = enterForeground(given, ready = last is TorStatus.Ready)
        if (given == null || !entered) {
            publish(TorStatus.Failed(TorFailure.RunnerStopped, Process.myPid()))
            stopSelf()
            return START_NOT_STICKY
        }
        if (!begun) {
            begun = true
            begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        val pid = Process.myPid()
        val pin = TorModulePins.table.forDevice(Build.SUPPORTED_ABIS.toList())
        if (pin == null) return failAndStop(TorFailure.ModuleMissing)
        val store = TorFiles.moduleStore(noBackupFilesDir)
        val failure = when (val loaded = TorNativeLibrary.load(store.libraryFile, pin)) {
            TorNativeLoad.Loaded -> null
            TorNativeLoad.Missing, TorNativeLoad.WrongLength -> TorFailure.ModuleMissing
            TorNativeLoad.WrongDigest, TorNativeLoad.NotReadOnly -> TorFailure.ModuleInvalid
            is TorNativeLoad.LinkFailed -> TorFailure.LinkFailed.also { Log.e(TAG, "the module did not link") }
        }
        if (failure != null) return failAndStop(failure)
        publish(TorStatus.Starting(null, pid))
        try {
            startService(Intent().setClassName(packageName, TorHostComponents.RUNNER_CLASS))
        } catch (e: RuntimeException) {
            Log.e(TAG, "cannot start the runner: ${e.javaClass.simpleName}")
            return failAndStop(TorFailure.RunnerStopped)
        }
        val poller = TorStatusPoller({ key -> TorRunnerRegistry.info(key) }, pid)
        workerHandler.post(object : Runnable {
            override fun run() {
                if (stopping) return
                val status = poller.poll()
                if (status != last) publish(status)

                if (status is TorStatus.Starting) workerHandler.postDelayed(this, POLL_MILLIS)
            }
        })
    }

    private fun failAndStop(why: TorFailure) {
        publish(TorStatus.Failed(why, Process.myPid()))

        Handler(Looper.getMainLooper()).postDelayed({ stopSelf() }, FAILURE_GRACE_MILLIS)
    }

    private fun runnerStopped() {
        if (stopping) return
        publish(TorStatus.Failed(TorFailure.RunnerStopped, Process.myPid()))
        Handler(Looper.getMainLooper()).postDelayed({ stopSelf() }, FAILURE_GRACE_MILLIS)
    }

    @Synchronized
    private fun publish(status: TorStatus) {
        last = status
        if (status is TorStatus.Ready) spec?.let { enterForeground(it, ready = true) }
        for (client in clients) send(client, status)
    }

    private fun send(client: Messenger, status: TorStatus) {
        try {
            client.send(TorStatusMessages.toMessage(status))
        } catch (_: DeadObjectException) {
            clients.remove(client)
        } catch (_: android.os.RemoteException) {
            clients.remove(client)
        }
    }

    @Suppress("DEPRECATION")
    private fun stopAction(given: TorNotificationSpec): Notification.Action {
        val builder = Notification.Action.Builder(0, given.stopLabel, given.stop)
        if (Build.VERSION.SDK_INT >= 31) builder.setAuthenticationRequired(true)
        return builder.build()
    }

    private fun enterForeground(given: TorNotificationSpec?, ready: Boolean): Boolean {
        val notification = try {
            notificationFor(given, ready)
        } catch (e: RuntimeException) {
            Log.e(TAG, "cannot build the notification: ${e.javaClass.simpleName}")
            return false
        }
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: RuntimeException) {

            Log.e(TAG, "cannot enter the foreground: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun notificationFor(given: TorNotificationSpec?, ready: Boolean): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (given == null) {

            manager.createNotificationChannel(NotificationChannel(FALLBACK_CHANNEL, "Tor", NotificationManager.IMPORTANCE_LOW))
            return Notification.Builder(this, FALLBACK_CHANNEL).setSmallIcon(applicationInfo.icon).setContentTitle("Tor").setOngoing(true).build()
        }
        manager.createNotificationChannel(NotificationChannel(given.channelId, given.channelName, NotificationManager.IMPORTANCE_LOW))
        val builder = Notification.Builder(this, given.channelId)
            .setSmallIcon(given.smallIcon)
            .setContentTitle(if (ready) given.titleReady else given.titleStarting)
            .setContentText(given.text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(stopAction(given))
        given.open?.let { builder.setContentIntent(it) }
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return builder.build()
    }

    override fun onDestroy() {
        stopping = true
        TorRunnerRegistry.onRunnerStopped(null)
        workerHandler.removeCallbacksAndMessages(null)


        TorRunnerRegistry.requestShutdown()
        stopForeground(STOP_FOREGROUND_REMOVE)
        try {
            Thread.sleep(SHUTDOWN_GRACE_MILLIS)
        } catch (_: InterruptedException) {

        }
        Process.killProcess(Process.myPid())
        super.onDestroy()
    }

    private inner class IncomingHandler(looper: Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {

            if (msg.sendingUid != Process.myUid()) return
            when (msg.what) {
                TorHostProtocol.MSG_REGISTER -> msg.replyTo?.let { client ->
                    clients.add(client)
                    send(client, last ?: TorStatus.Starting(null, Process.myPid()))
                }
                TorHostProtocol.MSG_UNREGISTER -> msg.replyTo?.let { clients.remove(it) }
                else -> Unit
            }
        }
    }

    companion object {
        private const val TAG = "TorHostService"
        private const val NOTIFICATION_ID = 0x70_72
        private const val FALLBACK_CHANNEL = "tor_host_fallback"
        private const val POLL_MILLIS = 500L
        private const val FAILURE_GRACE_MILLIS = 1_500L
        private const val SHUTDOWN_GRACE_MILLIS = 500L
    }
}
