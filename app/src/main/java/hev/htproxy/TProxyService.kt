package hev.htproxy

/**
 * Native JNI bridge matching the exact class and method signatures registered by
 * `libhev-socks5-tunnel.so`'s `JNI_OnLoad`.
 */
object TProxyService {
    @JvmStatic
    external fun TProxyStartService(configPath: String, fd: Int): Boolean

    @JvmStatic
    external fun TProxyStopService()

    @JvmStatic
    external fun TProxyIsRunning(): Boolean

    @JvmStatic
    external fun TProxyGetStats(): LongArray
}
