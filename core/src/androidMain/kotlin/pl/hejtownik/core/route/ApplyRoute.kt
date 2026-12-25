package pl.hejtownik.core.route

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

fun OkHttpClient.Builder.applyRoute(policy: RoutePolicy): OkHttpClient.Builder {
    val pool = ConnectionPool()
    val epochSeen = AtomicInteger(policy.epoch.value)
    connectionPool(pool)
    val active = ConcurrentHashMap<Call, Int>()
    eventListenerFactory { call ->
        object : EventListener() {
            override fun callStart(call: Call) {
                active[call] = policy.epoch.value
            }

            override fun callEnd(call: Call) {
                active.remove(call)
            }

            override fun callFailed(call: Call, ioe: IOException) {
                active.remove(call)
            }

            override fun canceled(call: Call) {
                active.remove(call)
            }
        }
    }
    watcherScope.launch {
        policy.epoch.collect { now ->
            pool.evictAll()
            for ((call, startedIn) in active) if (startedIn != now) call.cancel()
        }
    }
    proxySelector(RouteProxySelector(policy))
    dns(RouteDns(policy))
    addInterceptor(
        Interceptor { chain ->
            policy.check()
            val epoch = policy.epoch.value
            if (epochSeen.getAndSet(epoch) != epoch) pool.evictAll()
            chain.proceed(chain.request())
        },
    )
    addNetworkInterceptor(
        Interceptor { chain ->
            val connection = chain.connection()
            if (connection != null && !routeMatches(connection.route().proxy, policy.proxyFor())) {

                runCatching { connection.socket().close() }
                throw IOException("a connection of another route was refused")
            }
            chain.proceed(chain.request())
        },
    )
    return this
}

private val watcherScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun routeMatches(actual: Proxy, expected: RouteProxy): Boolean = when (expected) {
    is RouteProxy.Socks -> actual.type() == Proxy.Type.SOCKS && (actual.address() as? InetSocketAddress)?.let { it.port == expected.port && it.address?.hostAddress == expected.host } == true


    RouteProxy.System -> actual.type() != Proxy.Type.SOCKS
}

private class RouteProxySelector(private val policy: RoutePolicy) : ProxySelector() {
    override fun select(uri: URI?): List<Proxy> = when (val proxy = policy.proxyFor()) {
        RouteProxy.System -> ProxySelector.getDefault()?.select(uri) ?: listOf(Proxy.NO_PROXY)
        is RouteProxy.Socks -> listOf(Proxy(Proxy.Type.SOCKS, InetSocketAddress(literal(proxy.host), proxy.port)))
    }

    override fun connectFailed(uri: URI?, address: SocketAddress?, failure: IOException?) = Unit

    private fun literal(host: String): InetAddress {
        require(RouteProxy.isIpv4Literal(host)) { "a SOCKS proxy must be a literal IPv4 address" }
        val parts = host.split('.').map { it.toInt() }
        return InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() })
    }
}

private class RouteDns(private val policy: RoutePolicy) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (policy.mode == RouteMode.Tor || policy.mode == RouteMode.Proxy) throw UnknownHostException("no local name lookup in ${policy.mode} mode")
        return Dns.SYSTEM.lookup(hostname)
    }
}
