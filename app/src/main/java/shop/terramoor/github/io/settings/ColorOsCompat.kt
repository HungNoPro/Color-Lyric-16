package shop.terramoor.github.io.settings

import android.os.Build

/**
 * Detects ColorOS version so ColorOS 16-specific Lockscreen/AOD hooks and UI remain completely
 * isolated from ColorOS 17 without modifying ColorOS 16 behavior.
 */
internal object ColorOsCompat {
    val isColorOs16: Boolean by lazy { detectColorOs16() }
    val isColorOs17OrLater: Boolean by lazy { !isColorOs16 }

    private fun detectColorOs16(): Boolean {
        val oplusRom = readSystemProperty("ro.build.version.oplusrom").orEmpty()
        if (oplusRom.isNotBlank()) {
            val normalized = oplusRom.uppercase()
            if (normalized.startsWith("V17") || normalized.startsWith("17")) return false
            if (normalized.startsWith("V16") || normalized.startsWith("16")) return true
        }
        return Build.VERSION.SDK_INT == 36
    }

    private fun readSystemProperty(key: String): String? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
