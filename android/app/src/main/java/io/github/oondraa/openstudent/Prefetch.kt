package io.github.oondraa.openstudent

import io.github.oondraa.openstudent.data.Api
import io.github.oondraa.openstudent.data.Cache
import io.github.oondraa.openstudent.data.CanteenResponse
import io.github.oondraa.openstudent.data.Me
import io.github.oondraa.openstudent.data.Periods
import io.github.oondraa.openstudent.data.TestsResponse
import io.github.oondraa.openstudent.data.monday
import io.github.oondraa.openstudent.data.today
import io.github.oondraa.openstudent.school.WEEK_SER
import io.github.oondraa.openstudent.school.roomsKey
import io.github.oondraa.openstudent.tests.PERMANENT_SER
import io.github.oondraa.openstudent.tests.loadPermanent
import io.github.oondraa.openstudent.tests.permanentKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.KSerializer

/**
 * Loads what the home tiles show, all at once and quietly: a part that fails just keeps its last copy. `onEach` runs
 * after every part that arrived, so the home fills in as they come.
 */
suspend fun prefetch(onEach: () -> Unit) = coroutineScope {
    suspend fun <T> keep(key: String, ser: KSerializer<T>, fetch: suspend () -> T) {
        runCatching { fetch() }.onSuccess {
            Cache.set(key, ser, it)
            onEach()
        }
    }
    val t = today()
    listOf(
        async { keep("me", Me.serializer()) { Api.me().also { Periods.set(it.school?.periods) } } },
        async { keep("canteen", CanteenResponse.serializer()) { Api.canteen() } },
        async { keep("tests:upcoming", TestsResponse.serializer()) { Api.upcomingTests() } },
        async { keep(roomsKey(t), WEEK_SER) { Api.schoolWeek(t.monday().toString()).days } },
        async { if (Cache.get(permanentKey(t.monday()), PERMANENT_SER) == null) keep(permanentKey(t.monday()), PERMANENT_SER) { loadPermanent(t.monday()) } },
    ).awaitAll()
}
