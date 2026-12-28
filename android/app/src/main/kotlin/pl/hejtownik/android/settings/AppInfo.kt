package pl.hejtownik.android.settings

import android.content.Context
import android.os.Build

const val REPOSITORY_URL = "https://github.com/andrewgollara/Hejtownik"

const val PRIVACY_POLICY_URL = "$REPOSITORY_URL/blob/main/PRIVACY.md"

const val HEJTO_SITE_URL = "https://www.hejto.pl/"

data class AppVersion(val name: String, val code: Long)

@Suppress("DEPRECATION")
fun appVersionOf(context: Context): AppVersion {
    val info = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        return AppVersion(name = "–", code = 0)
    }
    return AppVersion(name = info.versionName?.takeIf { it.isNotBlank() } ?: "–", code = info.longVersionCode)
}
