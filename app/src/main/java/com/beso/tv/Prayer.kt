package com.beso.tv

import android.content.Context
import android.icu.util.IslamicCalendar
import android.icu.util.Calendar as IcuCal
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

data class City(val name: String, val lat: Double, val lng: Double)

object Cities {
    val list = listOf(
        City("Port Said", 31.2653, 32.3019),
        City("Cairo", 30.0444, 31.2357),
        City("Giza", 30.0131, 31.2089),
        City("Alexandria", 31.2001, 29.9187),
        City("Ismailia", 30.5965, 32.2715),
        City("Suez", 29.9668, 32.5498),
        City("Damietta", 31.4165, 31.8133),
        City("Mansoura", 31.0409, 31.3785),
        City("Tanta", 30.7865, 31.0004),
        City("Zagazig", 30.5877, 31.5020),
        City("Hurghada", 27.2579, 33.8116),
        City("Luxor", 25.6872, 32.6396),
        City("Aswan", 24.0889, 32.8998),
        City("Toshka", 22.7500, 31.6200),
    )
}

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("beso", Context.MODE_PRIVATE)

    fun city(c: Context): City {
        val name = p(c).getString("city", "Port Said")
        return Cities.list.firstOrNull { it.name == name } ?: Cities.list[0]
    }
    fun setCity(c: Context, name: String) = p(c).edit().putString("city", name).apply()

    fun adhanOn(c: Context) = p(c).getBoolean("adhan", true)
    fun setAdhan(c: Context, on: Boolean) = p(c).edit().putBoolean("adhan", on).apply()

    fun showHidden(c: Context) = p(c).getBoolean("show_hidden", false)
    fun setShowHidden(c: Context, on: Boolean) = p(c).edit().putBoolean("show_hidden", on).apply()

    fun favorites(c: Context): MutableList<String> =
        (p(c).getString("favs", "") ?: "").split(",").filter { it.isNotBlank() }.toMutableList()
    fun setFavorites(c: Context, list: List<String>) =
        p(c).edit().putString("favs", list.joinToString(",")).apply()

    fun hidden(c: Context): MutableSet<String> = HashSet(p(c).getStringSet("hidden", emptySet()) ?: emptySet())
    fun setHidden(c: Context, set: Set<String>) = p(c).edit().putStringSet("hidden", HashSet(set)).apply()
}

/** Prayer times, Egyptian General Authority of Survey method (Fajr 19.5°, Isha 17.5°, Asr Shafi'i). */
object PrayerTimes {
    val NAMES = arrayOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")
    private const val FAJR = 19.5
    private const val ISHA = 17.5

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun sind(d: Double) = sin(rad(d))
    private fun cosd(d: Double) = cos(rad(d))
    private fun tand(d: Double) = tan(rad(d))
    private fun fix(a: Double, b: Double): Double { val x = a - b * floor(a / b); return if (x < 0) x + b else x }

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year; var m = month
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    /** returns (declination, equation of time) */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * sind(g) + 0.020 * sind(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = deg(atan2(cosd(e) * sind(l), cosd(l))) / 15.0
        val eqt = q / 15.0 - fix(ra, 24.0)
        val decl = deg(asin(sind(e) * sind(l)))
        return Pair(decl, eqt)
    }

    /** Six times (Fajr..Isha) as epoch millis for the given local day. */
    fun forDay(day: Calendar, city: City): LongArray {
        val y = day.get(Calendar.YEAR); val m = day.get(Calendar.MONTH) + 1; val d = day.get(Calendar.DAY_OF_MONTH)
        val lat = city.lat; val lng = city.lng
        val jd = julian(y, m, d) - lng / (15.0 * 24.0)

        fun mid(t: Double) = fix(12 - sun(jd + t).second, 24.0)
        fun angleTime(a: Double, t: Double, ccw: Boolean): Double {
            val decl = sun(jd + t).first
            val noon = mid(t)
            val x = ((-sind(a) - sind(decl) * sind(lat)) / (cosd(decl) * cosd(lat))).coerceIn(-1.0, 1.0)
            val tt = deg(acos(x)) / 15.0
            return noon + if (ccw) -tt else tt
        }
        fun asr(t: Double): Double {
            val decl = sun(jd + t).first
            val a = -deg(atan(1.0 / (1.0 + tand(abs(lat - decl)))))
            return angleTime(a, t, false)
        }

        var t = doubleArrayOf(5.0, 6.0, 12.0, 13.0, 18.0, 18.0)
        repeat(2) {
            val f = DoubleArray(6) { t[it] / 24.0 }
            t = doubleArrayOf(
                angleTime(FAJR, f[0], true), angleTime(0.833, f[1], true), mid(f[2]),
                asr(f[3]), angleTime(0.833, f[4], false), angleTime(ISHA, f[5], false)
            )
        }

        val base = day.clone() as Calendar
        base.set(Calendar.HOUR_OF_DAY, 0); base.set(Calendar.MINUTE, 0)
        base.set(Calendar.SECOND, 0); base.set(Calendar.MILLISECOND, 0)
        val noonMillis = base.timeInMillis + 12 * 3600_000L
        val tz = TimeZone.getDefault().getOffset(noonMillis) / 3600_000.0
        return LongArray(6) { i ->
            val hours = t[i] + tz - lng / 15.0
            val minutes = floor(hours * 60.0 + 0.5).toLong()
            base.timeInMillis + minutes * 60_000L
        }
    }

    fun today(c: Context): LongArray = forDay(Calendar.getInstance(), Prefs.city(c))

    /** Next prayer after [after] (skips Sunrise): (index, millis). Looks into tomorrow if needed. */
    fun next(c: Context, after: Long = System.currentTimeMillis()): Pair<Int, Long> {
        val city = Prefs.city(c)
        val day = Calendar.getInstance().apply { timeInMillis = after }
        for (k in 0..1) {
            val times = forDay(day, city)
            for (i in times.indices) {
                if (i == 1) continue
                if (times[i] > after) return Pair(i, times[i])
            }
            day.add(Calendar.DAY_OF_MONTH, 1)
        }
        return Pair(0, after + 3600_000L)
    }

    fun hijri(): String {
        return try {
            val ic = IslamicCalendar()
            ic.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA)
            ic.timeInMillis = System.currentTimeMillis()
            val months = arrayOf("Muharram", "Safar", "Rabi' I", "Rabi' II", "Jumada I", "Jumada II",
                "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah")
            "${ic.get(IcuCal.DAY_OF_MONTH)} ${months[ic.get(IcuCal.MONTH)]} ${ic.get(IcuCal.YEAR)} AH"
        } catch (e: Throwable) {
            ""
        }
    }

    fun countdown(millis: Long): String {
        val mins = ((millis - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0)
        return if (mins >= 60) "in ${mins / 60}h ${mins % 60}m" else "in $mins min"
    }
}
