package com.liquid.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.io.ByteArrayOutputStream

object IconPackHelper {
    fun listIconPacks(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val out = LinkedHashMap<String, String>()
        val intents = listOf(Intent("org.adw.launcher.THEMES"), Intent("com.novalauncher.THEME"))
        for (intent in intents) {
            val list = if (Build.VERSION.SDK_INT >= 33)
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            else @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
            for (ri in list) {
                val pkg = ri.activityInfo.packageName
                if (pkg != ctx.packageName && !out.containsKey(pkg)) {
                    out[pkg] = ri.loadLabel(pm).toString()
                }
            }
        }
        return out.map { it.key to it.value }
    }

    fun resolveIcon(ctx: Context, packPkg: String, appPkg: String, appClass: String): ByteArray? {
        return try {
            val res = ctx.packageManager.getResourcesForApplication(packPkg)
            val candidates = listOf("$appPkg.${appClass.replace('.', '_')}", appPkg, appClass.replace('.', '_'))
            for (name in candidates) {
                val id = res.getIdentifier(name, "drawable", packPkg)
                if (id != 0) {
                    val d = if (Build.VERSION.SDK_INT >= 21) res.getDrawable(id, null) else @Suppress("DEPRECATION") res.getDrawable(id)
                    return drawableToPng(d, 144)
                }
            }
            null
        } catch (e: Exception) { null }
    }

    fun drawableToPng(d: Drawable, size: Int): ByteArray {
        val bmp = if (d is BitmapDrawable && d.bitmap != null && d.bitmap.width >= size) {
            Bitmap.createScaledBitmap(d.bitmap, size, size, true)
        } else {
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            d.setBounds(0, 0, size, size)
            d.draw(c)
            b
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        return out.toByteArray()
    }
}
