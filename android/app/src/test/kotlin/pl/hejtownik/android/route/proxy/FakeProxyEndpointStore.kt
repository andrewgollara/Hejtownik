package pl.hejtownik.android.route.proxy

class FakeProxyEndpointStore(var stored: ProxyStored = ProxyStored.Missing) : ProxyEndpointStore {
    var failWrites = false

    override fun read(): ProxyStored = stored

    override fun write(endpoint: ProxyEndpoint, confirmed: Boolean): Boolean {
        if (failWrites || (endpoint.needsConfirmation && !confirmed)) return false
        stored = ProxyStored.Saved(endpoint)
        return true
    }

    override fun clear(): Boolean {
        stored = ProxyStored.Missing
        return true
    }
}
