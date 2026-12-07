package com.example.minicad

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/** Datum: ITRF96 (GRS80, WGS84'e eşdeğer) ve ED50 (Uluslararası 1924 / Hayford). */
enum class Datum(val label: String, val a: Double, val invF: Double) {
    ITRF96("ITRF96", 6378137.0, 298.257222101),
    ED50("ED50", 6378388.0, 297.0),
}

/**
 * Koordinat sistemi. defined=false: yerel / tanımsız (dönüşüm yapılamaz).
 * cm: orta meridyen (derece). k0: ölçek (3° TM için 1.0, 6° UTM için 0.9996).
 */
data class Crs(
    val defined: Boolean = false,
    val datum: Datum = Datum.ITRF96,
    val cm: Int = 33,
    val k0: Double = 1.0,
) {
    val label: String
        get() = if (!defined) "Yerel" else {
            val proj = if (k0 < 0.99995) "UTM 6° (DOM $cm)" else "TM 3° (DOM $cm)"
            "${datum.label} / $proj"
        }

    companion object {
        val Default = Crs()
        val Cm3 = listOf(27, 30, 33, 36, 39, 42, 45)
        val Cm6 = listOf(27, 33, 39, 45)
        const val K_UTM = 0.9996
    }
}

/** Enlem/boylam (derece) + dönüşüm matematiği. */
object Geo {

    private class Tm(a: Double, invF: Double) {
        val n: Double
        val bigA: Double
        val al: DoubleArray
        val be: DoubleArray
        val de: DoubleArray

        init {
            val f = 1.0 / invF
            n = f / (2.0 - f)
            val n2 = n * n
            val n3 = n2 * n
            val n4 = n3 * n
            bigA = a / (1.0 + n) * (1.0 + n2 / 4.0 + n4 / 64.0)
            al = doubleArrayOf(
                n / 2.0 - 2.0 * n2 / 3.0 + 5.0 * n3 / 16.0 + 41.0 * n4 / 180.0,
                13.0 * n2 / 48.0 - 3.0 * n3 / 5.0 + 557.0 * n4 / 1440.0,
                61.0 * n3 / 240.0 - 103.0 * n4 / 140.0,
                49561.0 * n4 / 161280.0,
            )
            be = doubleArrayOf(
                n / 2.0 - 2.0 * n2 / 3.0 + 37.0 * n3 / 96.0 - n4 / 360.0,
                n2 / 48.0 + n3 / 15.0 - 437.0 * n4 / 1440.0,
                17.0 * n3 / 480.0 - 37.0 * n4 / 840.0,
                4397.0 * n4 / 161280.0,
            )
            de = doubleArrayOf(
                2.0 * n - 2.0 * n2 / 3.0 - 2.0 * n3,
                7.0 * n2 / 3.0 - 8.0 * n3 / 5.0,
                56.0 * n3 / 15.0,
            )
        }
    }

    private val tmCache = HashMap<Datum, Tm>()

    private fun tm(d: Datum): Tm = tmCache.getOrPut(d) { Tm(d.a, d.invF) }

    private const val FALSE_E = 500000.0

    /** Düzlem koordinattan (Doğu, Kuzey) enlem/boylama (derece). */
    fun toGeodetic(crs: Crs, east: Double, north: Double): Pair<Double, Double> {
        val t = tm(crs.datum)
        val xi = north / (crs.k0 * t.bigA)
        val eta = (east - FALSE_E) / (crs.k0 * t.bigA)
        var xs = xi
        var es = eta
        for (j in 1..4) {
            xs -= t.be[j - 1] * sin(2.0 * j * xi) * cosh(2.0 * j * eta)
            es -= t.be[j - 1] * cos(2.0 * j * xi) * sinh(2.0 * j * eta)
        }
        val chi = asin(sin(xs) / cosh(es))
        var phi = chi
        for (j in 1..3) phi += t.de[j - 1] * sin(2.0 * j * chi)
        val lam = atan2(sinh(es), cos(xs))
        return Math.toDegrees(phi) to (crs.cm + Math.toDegrees(lam))
    }

    /** Enlem/boylamdan (derece) düzlem koordinata (Doğu, Kuzey). */
    fun fromGeodetic(crs: Crs, latDeg: Double, lonDeg: Double): Pair<Double, Double> {
        val t = tm(crs.datum)
        val phi = Math.toRadians(latDeg)
        val lam = Math.toRadians(lonDeg - crs.cm)
        val c = 2.0 * sqrt(t.n) / (1.0 + t.n)
        val tt = sinh(atanh(sin(phi)) - c * atanh(c * sin(phi)))
        val xi = atan2(tt, cos(lam))
        val eta = atanh(sin(lam) / sqrt(1.0 + tt * tt))
        var xs = xi
        var es = eta
        for (j in 1..4) {
            xs += t.al[j - 1] * sin(2.0 * j * xi) * cosh(2.0 * j * eta)
            es += t.al[j - 1] * cos(2.0 * j * xi) * sinh(2.0 * j * eta)
        }
        return (FALSE_E + crs.k0 * t.bigA * es) to (crs.k0 * t.bigA * xs)
    }

    private fun atanh(x: Double): Double = 0.5 * kotlin.math.ln((1.0 + x) / (1.0 - x))

    // ---- Datum dönüşümü: ED50 -> WGS84/ITRF96, EPSG:1784 (Türkiye, ~2 m doğruluk) ----
    private const val TX = -84.1
    private const val TY = -101.8
    private const val TZ = -129.7
    private val RZ = Math.toRadians(0.468 / 3600.0)
    private const val SC = 1.05e-6

    private fun toEcef(d: Datum, lat: Double, lon: Double): DoubleArray {
        val f = 1.0 / d.invF
        val e2 = f * (2.0 - f)
        val p = Math.toRadians(lat)
        val l = Math.toRadians(lon)
        val n = d.a / sqrt(1.0 - e2 * sin(p) * sin(p))
        return doubleArrayOf(n * cos(p) * cos(l), n * cos(p) * sin(l), n * (1.0 - e2) * sin(p))
    }

    private fun fromEcef(d: Datum, x: Double, y: Double, z: Double): Pair<Double, Double> {
        val f = 1.0 / d.invF
        val e2 = f * (2.0 - f)
        val p = hypot(x, y)
        var lat = atan2(z, p * (1.0 - e2))
        for (i in 0 until 8) {
            val n = d.a / sqrt(1.0 - e2 * sin(lat) * sin(lat))
            val h = p / cos(lat) - n
            lat = atan2(z, p * (1.0 - e2 * n / (n + h)))
        }
        return Math.toDegrees(lat) to Math.toDegrees(atan2(y, x))
    }

    private fun ed50ToItrf(lat: Double, lon: Double): Pair<Double, Double> {
        val v = toEcef(Datum.ED50, lat, lon)
        val k = 1.0 + SC
        val x = TX + k * (v[0] - RZ * v[1])
        val y = TY + k * (RZ * v[0] + v[1])
        val z = TZ + k * v[2]
        return fromEcef(Datum.ITRF96, x, y, z)
    }

    private fun itrfToEd50(lat: Double, lon: Double): Pair<Double, Double> {
        val v = toEcef(Datum.ITRF96, lat, lon)
        val k = 1.0 + SC
        val ux = (v[0] - TX) / k
        val uy = (v[1] - TY) / k
        val uz = (v[2] - TZ) / k
        // R'nin devriği (küçük açı)
        val x = ux + RZ * uy
        val y = -RZ * ux + uy
        return fromEcef(Datum.ED50, x, y, uz)
    }

    /** Enlem/boylamı bir datumdan ötekine çevirir. */
    fun datumShift(from: Datum, to: Datum, lat: Double, lon: Double): Pair<Double, Double> = when {
        from == to -> lat to lon
        from == Datum.ED50 -> ed50ToItrf(lat, lon)
        else -> itrfToEd50(lat, lon)
    }

    /** Bir koordinat sisteminden ötekine (Doğu, Kuzey) dönüşüm. */
    fun convert(from: Crs, to: Crs, east: Double, north: Double): Pair<Double, Double> {
        if (from == to) return east to north
        val g = toGeodetic(from, east, north)
        val s = datumShift(from.datum, to.datum, g.first, g.second)
        return fromGeodetic(to, s.first, s.second)
    }

    /** 39°55'12.345"K biçiminde. */
    fun dms(v: Double, isLat: Boolean): String {
        val hemi = if (isLat) (if (v >= 0) "K" else "G") else (if (v >= 0) "D" else "B")
        val a = abs(v)
        var d = floor(a).toInt()
        val mf = (a - d) * 60.0
        var m = floor(mf).toInt()
        var s = (mf - m) * 60.0
        if (s >= 59.9995) { s = 0.0; m += 1 }
        if (m >= 60) { m = 0; d += 1 }
        return String.format(java.util.Locale.US, "%d°%02d'%06.3f\"%s", d, m, s, hemi)
    }
}
