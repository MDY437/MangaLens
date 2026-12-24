package com.mangalens.offline.data

import android.app.ActivityManager
import android.content.Context
import kotlin.math.max

data class MemorySnapshot(
    val usedHeapMb: Double,
    val maxHeapMb: Double,
    val freeHeapMb: Double,
    val availableSystemMb: Double,
    val isLowMemory: Boolean,
    val usageRatio: Float
)

/**
 * Monitors JVM heap and system RAM so sequential lazy model loading avoids OOM
 * on mid-range Android devices even during 50+ page manga batches.
 */
class MemoryBudgetManager(private val context: Context) {

    fun snapshot(): MemorySnapshot {
        val rt = Runtime.getRuntime()
        val usedBytes = rt.totalMemory() - rt.freeMemory()
        val maxBytes = max(rt.maxMemory(), 1L)
        val usedMb = usedBytes / (1024.0 * 1024.0)
        val maxMb = maxBytes / (1024.0 * 1024.0)
        val freeMb = (maxMb - usedMb).coerceAtLeast(0.0)

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        return MemorySnapshot(
            usedHeapMb = usedMb,
            maxHeapMb = maxMb,
            freeHeapMb = freeMb,
            availableSystemMb = memInfo.availMem / (1024.0 * 1024.0),
            isLowMemory = memInfo.lowMemory || (usedMb / maxMb) > 0.78,
            usageRatio = (usedMb / maxMb).toFloat().coerceIn(0f, 1f)
        )
    }

    /**
     * Suggests optimal Bitmap inSampleSize to stay well inside device memory budget.
     */
    fun computeSafeSampleSize(width: Int, height: Int, maxEdgePx: Int = 1800): Int {
        var sample = 1
        val largest = max(width, height)
        while (largest / sample > maxEdgePx) {
            sample *= 2
        }
        return sample
    }

    fun releasePressureIfNeeded(onEvictModels: () -> Unit) {
        if (snapshot().isLowMemory) {
            onEvictModels()
            System.gc()
        }
    }
}
