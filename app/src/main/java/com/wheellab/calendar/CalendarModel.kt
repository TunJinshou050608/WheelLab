package com.wheellab.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class EventPhase { PAST, ONGOING, UPCOMING }

data class CalendarEvent(
    val id: String,
    val date: LocalDate,
    val startMin: Int,
    val endMin: Int,
    val title: String,
    val location: String = "",
    val note: String = ""
) {
    val durationMin: Int get() = (endMin - startMin).coerceAtLeast(1)
}

data class DaySchedule(
    val past: List<CalendarEvent>,
    val ongoing: CalendarEvent?,
    val upcoming: List<CalendarEvent>
) {
    val totalCount: Int get() = past.size + (if (ongoing != null) 1 else 0) + upcoming.size
}

/** Pure-Kotlin date/time formatting and day-schedule partitioning. */
object CalendarFormat {
    fun hhmm(minutes: Int): String {
        val m = minutes.coerceIn(0, 23 * 60 + 59)
        return "%02d:%02d".format(m / 60, m % 60)
    }

    fun parseHHMM(text: String, fallback: Int): Int {
        val parts = text.trim().split(":")
        if (parts.size != 2) return fallback
        val h = parts[0].toIntOrNull() ?: return fallback
        val m = parts[1].toIntOrNull() ?: return fallback
        return if (h in 0..23 && m in 0..59) h * 60 + m else fallback
    }

    fun durationCn(minutes: Int): String {
        val safe = minutes.coerceAtLeast(1)
        val h = safe / 60
        val m = safe % 60
        return when {
            h > 0 && m > 0 -> "${h}小时${m}分"
            h > 0 -> "${h}小时"
            else -> "${m}分钟"
        }
    }

    fun weekdayCn(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    fun monthDayCn(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

    fun tapeLabel(date: LocalDate): String =
        if (date.dayOfMonth == 1) "${date.monthValue}/1" else "${date.dayOfMonth}"

    fun dayOffset(today: LocalDate, date: LocalDate): Int =
        ChronoUnit.DAYS.between(today, date).toInt()

    fun nowMinutes(time: LocalTime = LocalTime.now()): Int =
        time.hour * 60 + time.minute
}

/** In-memory calendar repository with deterministic seed items and compact codec. */
class CalendarStore(
    val today: LocalDate = LocalDate.now(),
    initial: List<CalendarEvent> = seedEvents(today)
) {
    private val events = initial.toMutableList()

    fun all(): List<CalendarEvent> = events.toList()

    fun eventsFor(date: LocalDate): List<CalendarEvent> =
        events.filter { it.date == date }.sortedWith(compareBy<CalendarEvent> { it.startMin }.thenBy { it.endMin })

    fun scheduleFor(date: LocalDate, nowMinutes: Int): DaySchedule {
        val dayEvents = eventsFor(date)
        val diff = CalendarFormat.dayOffset(today, date)
        if (diff < 0) return DaySchedule(dayEvents, null, emptyList())
        if (diff > 0) return DaySchedule(emptyList(), null, dayEvents)
        val past = mutableListOf<CalendarEvent>()
        var ongoing: CalendarEvent? = null
        val upcoming = mutableListOf<CalendarEvent>()
        for (ev in dayEvents) {
            when {
                ev.endMin <= nowMinutes -> past.add(ev)
                ongoing == null && ev.startMin <= nowMinutes && ev.endMin > nowMinutes -> ongoing = ev
                else -> upcoming.add(ev)
            }
        }
        return DaySchedule(past, ongoing, upcoming)
    }

    fun add(event: CalendarEvent) {
        events.add(event)
    }

    fun remove(id: String): Boolean = events.removeAll { it.id == id }

    fun encode(): String = events.joinToString("\n") { ev ->
        listOf(
            ev.id, ev.date.toString(), ev.startMin.toString(), ev.endMin.toString(),
            clean(ev.title), clean(ev.location), clean(ev.note)
        ).joinToString("\t")
    }

    companion object {
        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim()

        fun decode(raw: String, today: LocalDate): CalendarStore? {
            if (raw.isBlank()) return null
            val parsed = raw.lineSequence().mapNotNull { line ->
                val f = line.split('\t')
                if (f.size < 5) return@mapNotNull null
                val date = runCatching { LocalDate.parse(f[1]) }.getOrNull() ?: return@mapNotNull null
                val start = f[2].toIntOrNull() ?: return@mapNotNull null
                val end = f[3].toIntOrNull() ?: return@mapNotNull null
                CalendarEvent(
                    id = f[0],
                    date = date,
                    startMin = start.coerceIn(0, 23 * 60 + 58),
                    endMin = end.coerceIn(start + 1, 23 * 60 + 59),
                    title = f[4],
                    location = f.getOrElse(5) { "" },
                    note = f.getOrElse(6) { "" }
                )
            }.toList()
            return if (parsed.isEmpty()) null else CalendarStore(today, parsed)
        }

        fun seedEvents(today: LocalDate): List<CalendarEvent> = listOf(
            CalendarEvent("s-2a", today.minusDays(2), 9 * 60 + 30, 10 * 60 + 45, "光影与悬浮层级校准", "Studio A", "核对纯白画布下的统一向下降影"),
            CalendarEvent("s-2b", today.minusDays(2), 14 * 60, 15 * 60 + 30, "设计系统跨端对齐", "3B 会议室", "统一同心圆角与 8dp 间距节奏"),
            CalendarEvent("s-1a", today.minusDays(1), 10 * 60, 11 * 60 + 30, "单手交互走查", "线上", "整理连续动效曲线与触觉反馈节点"),
            CalendarEvent("s-1b", today.minusDays(1), 15 * 60, 16 * 60 + 30, "弹性手势阻尼微调", "工位", "Super 按钮上滑呼出阈值测试"),
            CalendarEvent("s-1c", today.minusDays(1), 19 * 60 + 30, 21 * 60, "晚餐", "衡山路", "靠窗位"),
            CalendarEvent("s-00", today, 7 * 60 + 30, 8 * 60 + 15, "晨间咖啡与邮件整理", "家中", "清空高优事项并确定今日三件主线"),
            CalendarEvent("s-0a", today, 8 * 60 + 30, 9 * 60 + 30, "晨间阅读 · 瑞士网格", "书房", "重读 Josef Müller-Brockmann 网格系统"),
            CalendarEvent("s-0b", today, 10 * 60 + 15, 11 * 60 + 15, "叙事时间轴与手势评审", "Design Lab", "验证 Super 锚点上滑新建与贴底轨手感"),
            CalendarEvent("s-0c", today, 13 * 60 + 30, 15 * 60, "屏下指纹热区实机标定", "硬件实验室", "验证 Y=75.9% 盲按与上滑命中率"),
            CalendarEvent("s-0d", today, 16 * 60, 17 * 60, "Minimal Chrome 排版精修", "深度专注", "统一 22 / 15.5 / 13 三阶字体节奏"),
            CalendarEvent("s-0e", today, 19 * 60, 20 * 60 + 15, "滨江夜跑 5km", "徐汇滨江", "配速 5:30，放松拉伸"),
            CalendarEvent("s-0f", today, 21 * 60, 21 * 60 + 45, "整理明日时间节点", "家中", "确定明天 3 个核心时间块"),
            CalendarEvent("s-0g", today, 22 * 60 + 15, 23 * 60, "睡前翻阅设计年鉴", "书房", "回顾 Dieter Rams 十原则与瑞士网格"),
            CalendarEvent("s+1a", today.plusDays(1), 10 * 60 + 30, 12 * 60, "Dieter Rams 设计回顾展", "当代艺术馆", "电子票已保存"),
            CalendarEvent("s+1b", today.plusDays(1), 15 * 60, 16 * 60 + 30, "咖啡与原型推演", "Manner Roastery", "带实机样本走查手感"),
            CalendarEvent("s+1c", today.plusDays(1), 19 * 60, 20 * 60 + 30, "朋友晚餐", "静安寺", ""),
            CalendarEvent("s+2a", today.plusDays(2), 11 * 60, 12 * 60 + 30, "周日早午餐", "安福路", ""),
            CalendarEvent("s+2b", today.plusDays(2), 16 * 60 + 30, 18 * 60, "下周时间节奏规划", "家中", "留出上午 2 小时深度工作窗"),
            CalendarEvent("s+3a", today.plusDays(3), 9 * 60 + 30, 10 * 60 + 30, "产品节奏同步", "全员会", "同步设计语言升级里程碑"),
            CalendarEvent("s+3b", today.plusDays(3), 13 * 60 + 30, 15 * 60, "高保真交付与标注", "Design Lab", "输出设计 Token 与动效参数表")
        )
    }
}
