package com.voidalone.somnlauncher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

internal data class AppIconPackInfo(
    val packageName: String,
    val label: String,
    val lastUpdateTime: Long
)

internal data class AppIconPackSettings(
    val installed: List<AppIconPackInfo> = emptyList(),
    val requestedPackage: String? = null,
    val active: AppIconPackInfo? = null
) {
    val detail: String
        get() = when {
            active != null -> "${active.label} • Both displays"
            requestedPackage != null -> "System icons • Saved pack unavailable"
            installed.isEmpty() -> "System icons • No icon packs found"
            else -> "System icons • Both displays"
        }
}

/** System icons are the first choice. An unavailable saved pack behaves like System. */
internal fun nextAppIconPackPackage(current: String?, installed: List<AppIconPackInfo>): String? {
    val index = installed.indexOfFirst { it.packageName == current }
    return installed.getOrNull(index + 1)?.packageName
}

/** Read exact launcher-component mappings, not package-wide guesses. */
internal fun iconPackComponentKey(raw: String?): String? {
    val text = raw?.trim() ?: return null
    val body = if (text.startsWith("ComponentInfo{") && text.endsWith('}')) {
        text.removePrefix("ComponentInfo{").dropLast(1)
    } else text
    val slash = body.indexOf('/')
    if (slash <= 0 || slash == body.lastIndex || body.indexOf('/', slash + 1) >= 0) return null
    val pkg = body.substring(0, slash)
    val activity = body.substring(slash + 1)
    if (activity == "." || body.any { it.isWhitespace() || it == '{' || it == '}' }) return null
    return "$pkg/${if (activity.startsWith('.')) pkg + activity else activity}"
}

internal class LoadedAppIconPack(
    val info: AppIconPackInfo,
    private val resources: Resources,
    private val drawables: Map<String, String>
) {
    fun drawable(componentKey: String, densityDpi: Int): Drawable? {
        val name = drawables[componentKey] ?: return null
        val id = resources.getIdentifier(name, "drawable", info.packageName)
        return if (id == 0) null else resources.getDrawableForDensity(id, densityDpi, null)
    }
}

internal class AppIconPackCatalog(private val packages: PackageManager) {
    private val iconPackIntents = listOf(
        Intent("org.adw.launcher.THEMES"),
        Intent("com.novalauncher.THEME"),
        Intent(Intent.ACTION_MAIN).addCategory("com.anddoes.launcher.THEME")
    )

    @Suppress("DEPRECATION") // Supports API 30 with the same flag behavior.
    fun installed(): List<AppIconPackInfo> = iconPackIntents
        .flatMap { packages.queryIntentActivities(it, 0) }
        .mapNotNull { it.activityInfo?.applicationInfo }
        .filter { it.flags and ApplicationInfo.FLAG_SUSPENDED == 0 }
        .distinctBy { it.packageName }
        .mapNotNull { app ->
            try {
                val info = packages.getPackageInfo(app.packageName, 0)
                AppIconPackInfo(app.packageName, app.loadLabel(packages).toString(), info.lastUpdateTime)
            } catch (_: PackageManager.NameNotFoundException) {
                null // Uninstalled between discovery and lookup.
            }
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { info: AppIconPackInfo -> info.label }
            .thenBy { it.packageName })

    suspend fun load(info: AppIconPackInfo): LoadedAppIconPack? {
        val resources = try {
            packages.getResourcesForApplication(info.packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val xml = resources.getIdentifier("appfilter", "xml", info.packageName)
        val drawables = if (xml == 0) null else readAppFilter {
            resources.getXml(xml).use { parse(it) }
        }
        val usable = drawables ?: readAppFilter {
            resources.assets.open("appfilter.xml").use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
                parser.setInput(input, null)
                parse(parser)
            }
        }
        return usable?.let { LoadedAppIconPack(info, resources, it) }
    }

    private suspend fun readAppFilter(read: suspend () -> Map<String, String>): Map<String, String>? {
        return try {
            read().takeIf { it.isNotEmpty() }
        } catch (_: Resources.NotFoundException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: XmlPullParserException) {
            null
        }
    }

    private suspend fun parse(parser: XmlPullParser): Map<String, String> {
        val job = currentCoroutineContext()
        val result = mutableMapOf<String, String>()
        for (index in 0 until MAX_XML_EVENTS) {
            if (index % 256 == 0) job.ensureActive()
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> return result
                XmlPullParser.START_TAG -> if (parser.name == "item") {
                    val component = iconPackComponentKey(parser.getAttributeValue(null, "component"))
                    val drawable = parser.getAttributeValue(null, "drawable")?.removePrefix("@drawable/")
                    if (component != null && drawable != null && DRAWABLE_NAME.matches(drawable)) {
                        result.putIfAbsent(component, drawable)
                    }
                }
            }
        }
        return result
    }

    private companion object {
        const val MAX_XML_EVENTS = 250_000
        val DRAWABLE_NAME = Regex("[A-Za-z0-9_]+")
    }
}
