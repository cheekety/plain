package com.plain.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.content.pm.LauncherApps
import android.provider.MediaStore
import android.view.View
import java.text.Collator
import java.util.concurrent.Executors

/** One launchable activity, in the personal or the work profile. */
class AppEntry(
    val key: String,
    val component: ComponentName,
    val user: UserHandle,
    val defaultLabel: String,
    val isWork: Boolean,
)

/**
 * Loads launchable apps through [LauncherApps] (covers work profiles too) and launches
 * apps or the built-in shortcuts. App keys look like "package/class/userSerial".
 */
object AppRepo {

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var cache: List<AppEntry>? = null

    fun cached(): List<AppEntry> = cache ?: emptyList()

    fun invalidate() {
        cache = null
    }

    fun loadAsync(context: Context, callback: (List<AppEntry>) -> Unit) {
        val app = context.applicationContext
        executor.execute {
            val list = try { load(app) } catch (e: Exception) { emptyList() }
            main.post { callback(list) }
        }
    }

    @Synchronized
    fun load(context: Context): List<AppEntry> {
        cache?.let { return it }
        val la = context.getSystemService(LauncherApps::class.java)
        val um = context.getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        val result = ArrayList<AppEntry>()
        for (user in um.userProfiles) {
            val serial = um.getSerialNumberForUser(user)
            val activities = try { la.getActivityList(null, user) } catch (e: SecurityException) { emptyList() }
            for (info in activities) {
                val cn = info.componentName
                if (cn.packageName == context.packageName) continue
                val label = info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName }
                result += AppEntry(keyFor(cn, serial), cn, user, label, user != me)
            }
        }
        val collator = Collator.getInstance()
        result.sortWith { a, b -> collator.compare(a.defaultLabel, b.defaultLabel) }
        cache = result
        return result
    }

    fun keyFor(cn: ComponentName, serial: Long) = "${cn.packageName}/${cn.className}/$serial"

    fun find(key: String?): AppEntry? = if (key == null) null else cache?.firstOrNull { it.key == key }

    fun isSpecial(key: String) = key.startsWith("special:")

    /** What to show for [key], or null if it no longer exists (e.g. app uninstalled). */
    fun labelFor(prefs: Prefs, key: String?): String? {
        if (key == null) return null
        return when (key) {
            Prefs.KEY_DIAL -> prefs.customLabel(key) ?: "phone"
            Prefs.KEY_CAMERA -> prefs.customLabel(key) ?: "camera"
            Prefs.KEY_NONE -> null
            else -> find(key)?.let { displayLabel(prefs, it) }
        }
    }

    fun displayLabel(prefs: Prefs, app: AppEntry): String {
        val base = prefs.customLabel(app.key) ?: app.defaultLabel
        return if (app.isWork) "$base ·work" else base
    }

    private fun parse(context: Context, key: String): Pair<ComponentName, UserHandle>? {
        val parts = key.split('/')
        if (parts.size != 3) return null
        val serial = parts[2].toLongOrNull() ?: return null
        val user = context.getSystemService(UserManager::class.java).getUserForSerialNumber(serial) ?: return null
        return ComponentName(parts[0], parts[1]) to user
    }

    private fun bounds(v: View?): Rect? {
        if (v == null) return null
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
    }

    /** Returns false if nothing could be launched. */
    fun launch(context: Context, key: String, source: View?): Boolean {
        return try {
            when (key) {
                Prefs.KEY_DIAL -> context.startActivity(
                    Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                Prefs.KEY_CAMERA -> context.startActivity(
                    Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                Prefs.KEY_NONE -> return false
                else -> {
                    val (cn, user) = parse(context, key) ?: return false
                    context.getSystemService(LauncherApps::class.java)
                        .startMainActivity(cn, user, bounds(source), null)
                }
            }
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalStateException) {
            false
        }
    }

    fun openAppInfo(context: Context, key: String) {
        val (cn, user) = parse(context, key) ?: return
        try {
            context.getSystemService(LauncherApps::class.java).startAppDetailsActivity(cn, user, null, null)
        } catch (e: Exception) { /* ignore */ }
    }

    fun uninstall(context: Context, key: String) {
        val (cn, _) = parse(context, key) ?: return
        try {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", cn.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { /* ignore */ }
    }
}
