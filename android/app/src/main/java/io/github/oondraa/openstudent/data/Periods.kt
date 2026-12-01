package io.github.oondraa.openstudent.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// The bell schedule of the student's school (src/shared/periods.ts). Every school has its own, worked out by the
// pipeline from its timetable; it comes with the school in /api/me and is set as soon as that is known.
object Periods {
    private val DEFAULT = listOf(
        "8:00" to "8:45", "8:55" to "9:40", "10:00" to "10:45", "10:55" to "11:40", "11:50" to "12:35", "12:45" to "13:30",
        "13:40" to "14:25", "14:35" to "15:20", "15:30" to "16:15", "16:25" to "17:10",
    )

    /** Observable, so screens follow when the school (and with it the schedule) changes. */
    var list by mutableStateOf(DEFAULT)
        private set

    fun set(p: List<List<String>>?) {
        val parsed = p?.filter { it.size == 2 }?.map { it[0] to it[1] }
        if (!parsed.isNullOrEmpty()) list = parsed
    }

    /** From the cached profile, at start: screens open with the right schedule before /api/me answers. */
    fun load() = set(Cache.get("me", Me.serializer())?.school?.periods)
}

/** The number a school gives period `i`: schools with an early "nultá hodina" (before 7:30) count from 0, others from 1. */
fun periodNumber(i: Int, periods: List<Pair<String, String>> = Periods.list): Int =
    if (periods.isNotEmpty() && minutes(periods[0].first) < 7 * 60 + 30) i else i + 1
