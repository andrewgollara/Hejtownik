# The vendored org.torproject.jni.TorService is bound to libtor.so by NAME (Java_org_torproject_jni_TorService_*) and tor reads and writes its two private fields
# (torConfiguration, torControlFd) from native code: when the class is kept at all, R8 may neither rename it nor its natives and fields, nor drop the fields it thinks
# unused. These rules do NOT keep the class by themselves: a build that references nothing of it (the play flavor today) drops it and the control library with it.
-keepnames class org.torproject.jni.TorService
# The subclass that runs tor in the `:tor` process is named in the manifest (kept by AAPT's rules) and by string from the host: never renamed or dropped.
-keep class pl.hejtownik.tor.TorRunnerService { <init>(); }
-keep class pl.hejtownik.tor.TorHostService { <init>(); }
-keepclassmembers class org.torproject.jni.TorService {
    native <methods>;
    private long torConfiguration;
    private int torControlFd;
}
