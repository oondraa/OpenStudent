package io.github.oondraa.openstudent.watch

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.oondraa.openstudent.MainActivity
import io.github.oondraa.openstudent.Part
import io.github.oondraa.openstudent.R
import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.Prefs
import io.github.oondraa.openstudent.data.TestsResponse
import io.github.oondraa.openstudent.data.TimetableResponse
import io.github.oondraa.openstudent.data.monday
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.widget.Widgets
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import java.util.concurrent.TimeUnit

/** Notifications on this phone: on/off and the channels, the switch in Nastavení. */
object Notifications {
    private val CHANNELS = listOf(
        Triple(Part.Timetable, "Změny rozvrhu", "Suplování, odpadlé a přidané hodiny, jiná učebna"),
        Triple(Part.Tests, "Nové testy", "Test, který přidal někdo ze třídy"),
    )

    val enabled get() = Prefs.get("notify", Boolean.serializer()) ?: false

    fun permitted(context: Context) =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun setEnabled(on: Boolean) {
        Prefs.set("notify", Boolean.serializer(), on)
        // Switching on starts from what's there now, instead of announcing every test of the term.
        if (on) Cache.remove(SEEN)
    }

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        for ((part, name, text) in CHANNELS) {
            nm.createNotificationChannel(NotificationChannel(part.name, name, NotificationManager.IMPORTANCE_HIGH).apply { description = text })
        }
    }

    /** One notification per kind: a newer one replaces the older (same id), like the web push `tag`. */
    fun post(context: Context, part: Part, msg: Message) {
        if (!enabled || !permitted(context)) return
        val open = PendingIntent.getActivity(
            context, part.ordinal,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_PART, part.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, part.name)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF00A36C.toInt())
            .setContentTitle(msg.title)
            .setContentText(msg.body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg.body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(part.ordinal, n)
        } catch (e: SecurityException) {
            // permission withdrawn meanwhile
        }
    }
}

private const val SEEN = "seen"

@Serializable
private data class SeenState(val t: Map<String, Map<String, String>>? = null, val tests: Set<Long>? = null)

/**
 * About every hour while signed in: refreshes this and next week's timetable (the widgets and the app open on it),
 * and with notifications on, compares it and the class's tests with the last check and tells what's new. The
 * schools' timetables change only when the nightly pipeline uploads them, so more often would be wasted.
 */
class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!Api.signedIn.value) return Result.success()
        val seen = Cache.get(SEEN, SeenState.serializer())
        var next = seen ?: SeenState()
        val t = today()
        val notify = Notifications.enabled

        runCatching {
            val weeks = listOf(t.monday(), t.monday().plusWeeks(1)).map { m ->
                Api.timetable(m.toString()).also { Cache.set("timetable:$m", TimetableResponse.serializer(), it) }
            }
            val (slots, changes) = compareTimetable(seen?.t, weeks.flatMap { it.days }, t.toString())
            next = next.copy(t = slots)
            if (notify && changes.isNotEmpty()) Notifications.post(applicationContext, Part.Timetable, timetableMessage(changes, t.toString()))
        }
        runCatching {
            val upcoming = Api.upcomingTests().also { Cache.set("tests:upcoming", TestsResponse.serializer(), it) }
            val (ids, added) = newTests(seen?.tests, upcoming.tests)
            next = next.copy(tests = ids)
            if (notify && added.isNotEmpty()) Notifications.post(applicationContext, Part.Tests, testsMessage(added, t.toString()))
        }
        if (Api.signedIn.value) Cache.set(SEEN, SeenState.serializer(), next)
        Widgets.update(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CheckWorker>(60, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
