package com.meapi.tymemobile

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.min

data class HourlyUsageLog(
    val domain: String,
    val date: String,
    val hour: Int,
    val durationSec: Int
)

object UsageCollector {
    private const val MAX_HOUR_SEC = 3600L
    private const val EVENT_ACTIVITY_RESUMED = 1
    private const val EVENT_ACTIVITY_PAUSED = 2
    private const val EVENT_SCREEN_NON_INTERACTIVE = 16
    private const val EVENT_KEYGUARD_SHOWN = 17
    private const val EVENT_ACTIVITY_STOPPED = 23

    fun hasUsagePermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun collectTodayHourlyLogs(context: Context): List<HourlyUsageLog> {
        val usageStats = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val startOfDayMs = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()

        val events = usageStats.queryEvents(startOfDayMs, nowMs)
        val event = UsageEvents.Event()
        val totalsMs = mutableMapOf<Triple<String, String, Int>, Long>()
        val labelCache = mutableMapOf<String, String>()

        var activePkg: String? = null
        var activeStartMs = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val ts = event.timeStamp

            when (event.eventType) {
                EVENT_ACTIVITY_RESUMED -> {
                    val prev = activePkg
                    if (prev != null && prev != pkg && ts > activeStartMs) {
                        recordRange(context, prev, activeStartMs, ts, zone, totalsMs, labelCache)
                    }
                    activePkg = pkg
                    activeStartMs = ts
                }

                EVENT_ACTIVITY_PAUSED, EVENT_ACTIVITY_STOPPED -> {
                    if (activePkg == pkg && ts > activeStartMs) {
                        recordRange(context, pkg, activeStartMs, ts, zone, totalsMs, labelCache)
                        activePkg = null
                        activeStartMs = 0L
                    }
                }

                EVENT_SCREEN_NON_INTERACTIVE, EVENT_KEYGUARD_SHOWN -> {
                    val prev = activePkg
                    if (prev != null && ts > activeStartMs) {
                        recordRange(context, prev, activeStartMs, ts, zone, totalsMs, labelCache)
                    }
                    activePkg = null
                    activeStartMs = 0L
                }
            }
        }

        val last = activePkg
        if (last != null && nowMs > activeStartMs) {
            recordRange(context, last, activeStartMs, nowMs, zone, totalsMs, labelCache)
        }

        return totalsMs.entries
            .map { (key, ms) ->
                val sec = min(ms / 1000L, MAX_HOUR_SEC).toInt()
                HourlyUsageLog(domain = key.first, date = key.second, hour = key.third, durationSec = sec)
            }
            .filter { it.durationSec > 0 }
    }

    private fun recordRange(
        context: Context,
        pkg: String,
        startMs: Long,
        endMs: Long,
        zone: ZoneId,
        totalsMs: MutableMap<Triple<String, String, Int>, Long>,
        labelCache: MutableMap<String, String>
    ) {
        if (pkg == context.packageName || endMs <= startMs) return
        val appName = getAppName(context, pkg, labelCache)
        if (appName.isBlank()) return

        var cursorMs = startMs
        while (cursorMs < endMs) {
            val zdt = Instant.ofEpochMilli(cursorMs).atZone(zone)
            val dateStr = zdt.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val hour = zdt.hour
            val nextHourMs = zdt.toLocalDate().atTime(hour, 0).plusHours(1).atZone(zone).toInstant().toEpochMilli()
            val sliceEndMs = min(endMs, nextHourMs)
            val deltaMs = sliceEndMs - cursorMs

            if (deltaMs > 0) {
                val key = Triple(appName, dateStr, hour)
                totalsMs[key] = (totalsMs[key] ?: 0L) + deltaMs
            }
            cursorMs = sliceEndMs
        }
    }

    private fun getAppName(
        context: Context,
        pkg: String,
        cache: MutableMap<String, String>
    ): String {
        cache[pkg]?.let { return it }
        val pm = context.packageManager
        val label = try {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }
        cache[pkg] = label
        return label
    }
}
