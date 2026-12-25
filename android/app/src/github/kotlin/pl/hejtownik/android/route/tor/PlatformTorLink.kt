package pl.hejtownik.android.route.tor

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import pl.hejtownik.tor.TorHostProtocol
import pl.hejtownik.tor.TorProcess
import pl.hejtownik.tor.TorStatusMessages
import java.util.concurrent.atomic.AtomicReference

class PlatformTorLink(private val context: Context, private val ender: TorProcessEnder = platformProcessEnder(context)) : TorLink {

    override fun connect(): Flow<TorLinkEvent> = callbackFlow {
        val reply = Messenger(
            Handler(Looper.getMainLooper()) { message: Message ->

                if (message.sendingUid == Process.myUid()) TorStatusMessages.fromMessage(message)?.let { trySend(TorLinkEvent.Status(it)) }
                true
            },
        )
        val service = AtomicReference<Messenger?>(null)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val remote = Messenger(binder)
                service.set(remote)
                try {
                    remote.send(Message.obtain(null, TorHostProtocol.MSG_REGISTER).apply { replyTo = reply })
                } catch (_: RemoteException) {
                    trySend(TorLinkEvent.Gone)
                    close()
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                trySend(TorLinkEvent.Gone)
                close()
            }

            override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)

            override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
        }

        val bound = try {
            context.bindService(TorIntents.host(context), connection, 0)
        } catch (_: SecurityException) {
            false
        }
        if (!bound) {
            trySend(TorLinkEvent.Refused)
            close()
        }
        awaitClose {
            try {
                service.get()?.send(Message.obtain(null, TorHostProtocol.MSG_UNREGISTER).apply { replyTo = reply })
            } catch (_: RemoteException) {

            }
            try {
                context.unbindService(connection)
            } catch (_: IllegalArgumentException) {

            }
        }
    }

    override suspend fun end() = ender.end()
}

fun platformProcessEnder(context: Context): TorProcessEnder {
    val app = context.applicationContext
    return TorProcessEnder(
        stopService = { app.stopService(TorIntents.host(app)) },
        torPids = {
            app.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
                .filter { TorProcess.isTorProcess(it.processName) }
                .map { it.pid }
        },
        kill = { Process.killProcess(it) },
    )
}
