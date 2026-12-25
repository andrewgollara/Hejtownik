# Vendored: the Java side of tor-android

`:android:tor-host` carries a copy of the Java sources of the Guardian Project's `tor-android`. The AAR is **not** an app dependency: its
`classes.jar` is Java 24 bytecode that a JDK 21 toolchain refuses, its manifest asks for compile SDK 37.2, and it carries 26 MB of geoip resources and a `libtor.so` per
ABI that must not be in the APK. Only the sources below are compiled; the `libtor.so` files come out of the AAR by `assembleTorModule` and are downloaded by the user.

| | |
|---|---|
| Upstream | https://github.com/guardianproject/tor-android, tag `0.4.9.18.1` |
| Upstream commit | `ddbcc4d3c4bb7b969df21f8d485a2212ffb3ffc6` (the commit the tag points to, read from the GitHub API on 2026-12-24) |
| Where the files come from | the `tor-android-0.4.9.18.1-sources.jar` of Maven Central (29,788 bytes, SHA-256 `b86165ca7c0736e069532f3457708ba80e511dcbdf4a8a473fd519a55db50423`), the same version as the pinned AAR |
| Licence | 3-clause BSD, see `LICENSE-tor-android` (the upstream `LICENSE` file at that tag, byte for byte; it also lists Tor's and Orbot's terms). `net/freehaven/tor/control/*` is jtorctl (Nick Mathewson, Roger Dingledine), BSD as well |
| Files | 12 `.java` files under `src/main/java`: `net/freehaven/tor/control/*` (10) and `org/torproject/jni/TorService.java`, `org/torproject/jni/BuildConfig.java` |
| Not vendored | `GeoipUtils.kt` (it needs the AAR's `R.raw.geoip`; nothing here uses geoip) |

## What was changed

`vendor/upstream.sha256` has the SHA-256 of every upstream file. `VendoredSourcesTest` fails when a file is added or removed, when any file except `TorService.java`
differs from upstream, or when `TorService.java` differs by anything but the two changes below (`vendor/TorService.patch` is the unified diff).

1. **The library is not loaded by name.** Upstream's static initialiser calls `System.loadLibrary("tor")`, which only finds a library inside the APK. Now it calls
   `TorNativeLibrary.requireLoaded()`: the class refuses to initialise unless `TorNativeLibrary.load(file, pin)` already succeeded in this process, and that is the only
   place that calls `System.load` (after the length, the read-only mode and the SHA-256 were checked, right before the load). The JNI names are fixed
   (`Java_org_torproject_jni_TorService_*`), so the class keeps its exact name and package.
2. **`FileObserver(File)` became `FileObserver(String)`.** The `File` constructor exists from API 29 (`api-versions.xml` of android-37.0: `since="29"`), the app's minSdk is
   28, and upstream's AAR would fail with `NoSuchMethodError` on Android 9. The `String` constructor (deprecated since 29) works everywhere.

Everything else is upstream, including what the design does not want and the Tor engine deals with, by subclassing or by replacing the configuration
rather than by editing this file silently:

- `onStartCommand` returns `super`'s `START_STICKY`: ending the `:tor` process makes the system restart the service. The host service must
  `stopSelf()` and return `START_NOT_STICKY` BEFORE it ends the process.
- the status goes out as `sendBroadcast` and `LocalBroadcastManager` (the intent is addressed to this package with `setPackage`); the design does not use it and reads the
  state from the control socket instead.
- `setDefaultProxyPorts` writes `SOCKSPort 9050` / `HTTPTunnelPort 8118` (or `auto`) into `torrc-defaults`; the design wants `127.0.0.1:auto`.

How the Tor engine deals with them, without touching this file: `TorRunnerService` (our class in `pl.hejtownik.tor`, runs in the `:tor` process) subclasses `TorService`, does not call
upstream's `onStartCommand` (so no `START_STICKY`, no broadcast), answers `getDir("TorService")` / `getCacheDir()` / the application context's `getDir` with directories under
`noBackupFilesDir/tor`, and writes `torrc` (its `SocksPort 127.0.0.1:auto` and `HTTPTunnelPort 127.0.0.1:auto` win over `torrc-defaults`: tor reads the torrc after the defaults) before
`super.onCreate()`. `TorHostService` starts it only after `TorNativeLibrary.load` succeeded, because the class initialiser refuses to run before. The status comes from tor's control
socket, not from upstream's broadcasts.

## How to bump

A bump is a task with a review, never an auto-merge: new version in `gradle/libs.versions.toml`, new line in `tor-android.sha256`, new
sources jar compared file by file with the vendored copy (re-apply the two changes, regenerate `vendor/upstream.sha256` and `vendor/TorService.patch`), new digests in
`TorModulePinsTest`, a new run of `assembleTorModule` and of the on-device checks (read-only load, 16 KB alignment).
