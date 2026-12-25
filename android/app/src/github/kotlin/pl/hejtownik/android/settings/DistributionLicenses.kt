package pl.hejtownik.android.settings

internal val distributionLicenses: List<OpenSourceLicense> = listOf(
    OpenSourceLicense(
        name = "WireGuard (biblioteka tunelu dla Androida, wireguard-go)",
        licence = "Apache License 2.0; wireguard-go: MIT License; środowisko Go: licencja BSD 3-Clause",
        url = "https://www.wireguard.com/",
        groups = listOf("com.wireguard.android"),
    ),
    OpenSourceLicense(
        name = "Jetpack WebKit (kierowanie ruchu WebView przez Tor)",
        licence = "Apache License 2.0",
        url = "https://developer.android.com/jetpack/androidx/releases/webkit",
        groups = listOf("androidx.webkit"),
    ),
    OpenSourceLicense(
        name = "Tor (moduł pobierany przez aplikację: Tor, OpenSSL, libevent, zlib, zstd)",
        licence = "Tor i libevent: licencje typu BSD (3-Clause); OpenSSL 3: Apache License 2.0; zlib: licencja zlib; zstd: BSD; moduł podaje też, że ta wersja Tora podlega GNU General Public License 3.0",
        url = "https://www.torproject.org/",
        groups = emptyList(),
    ),
)
