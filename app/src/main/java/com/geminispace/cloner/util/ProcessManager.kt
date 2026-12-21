package com.geminispace.cloner.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.geminispace.cloner.R
import com.geminispace.cloner.data.GeminiSlot
import com.geminispace.cloner.ui.*
import java.io.File

object ProcessManager {

    const val ACTION_FREEZE_SLOT = "com.geminispace.cloner.ACTION_FREEZE_SLOT"
    const val ACTION_FREEZE_ALL = "com.geminispace.cloner.ACTION_FREEZE_ALL"

    const val EXTRA_SLOT_ID = "extra_slot_id"
    const val EXTRA_SLOT_NAME = "extra_slot_name"
    const val EXTRA_AUTO_FREEZE = "extra_auto_freeze"
    const val EXTRA_FREEZE_DELAY_SEC = "extra_freeze_delay_sec"
    const val EXTRA_LAUNCH_SLOT_ID = "extra_launch_slot_id"

    fun getSlotActivityClass(slotId: Int): Class<out BaseGeminiActivity> = when (slotId) {
        1 -> Slot1Activity::class.java
        2 -> Slot2Activity::class.java
        3 -> Slot3Activity::class.java
        4 -> Slot4Activity::class.java
        5 -> Slot5Activity::class.java
        6 -> Slot6Activity::class.java
        7 -> Slot7Activity::class.java
        8 -> Slot8Activity::class.java
        else -> Slot1Activity::class.java
    }

    fun launchSlot(context: Context, slot: GeminiSlot) {
        val intent = Intent(context, getSlotActivityClass(slot.id)).apply {
            putExtra(EXTRA_SLOT_ID, slot.id)
            putExtra(EXTRA_SLOT_NAME, slot.name)
            putExtra(EXTRA_AUTO_FREEZE, slot.autoFreeze)
            putExtra(EXTRA_FREEZE_DELAY_SEC, slot.freezeDelaySec)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun getRunningSlotIds(context: Context): Set<Int> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val running = am.runningAppProcesses ?: return emptySet()
        val activeIds = mutableSetOf<Int>()
        for (proc in running) {
            val suffix = proc.processName.substringAfter(":", "")
            if (suffix.startsWith("slot")) {
                suffix.removePrefix("slot").toIntOrNull()?.let { activeIds.add(it) }
            }
        }
        return activeIds
    }

    fun freezeSlot(context: Context, slotId: Int) {
        val intent = Intent(ACTION_FREEZE_SLOT).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_SLOT_ID, slotId)
        }
        context.sendBroadcast(intent)
    }

    fun freezeAllSlots(context: Context) {
        val intent = Intent(ACTION_FREEZE_ALL).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(intent)
    }

    fun clearSlotCache(context: Context, slotId: Int): Boolean {
        freezeSlot(context, slotId)
        val baseDir = File(context.applicationInfo.dataDir, "app_webview_slot$slotId")
        if (!baseDir.exists()) return true

        val targets = listOf(
            File(baseDir, "Default/Cache"),
            File(baseDir, "Default/Code Cache"),
            File(baseDir, "Default/GPUCache"),
            File(baseDir, "Default/Service Worker/CacheStorage")
        )
        targets.forEach { if (it.exists()) it.deleteRecursively() }
        return true
    }

    fun resetSlotAccount(context: Context, slotId: Int): Boolean {
        freezeSlot(context, slotId)
        val baseDir = File(context.applicationInfo.dataDir, "app_webview_slot$slotId")
        return if (baseDir.exists()) baseDir.deleteRecursively() else true
    }

    fun pinSlotShortcut(context: Context, slot: GeminiSlot): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_LAUNCH_SLOT_ID, slot.id)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "gemini_slot_${slot.id}")
            .setShortLabel(slot.name)
            .setLongLabel("${slot.name} (Slot ${slot.id})")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_app_logo))
            .setIntent(launchIntent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }
}
