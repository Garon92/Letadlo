package app.letadlo.gl

import app.letadlo.game.MapType
import kotlin.math.sqrt

/** Osvětlení jedné denní doby. */
internal class SkyLight(
    val fog: FloatArray, val dir: FloatArray, val light: FloatArray, val ambSky: FloatArray,
    val ambGround: FloatArray, val skyColor: FloatArray, val zenith: FloatArray,
    val sunColor: FloatArray, val halo: Float,
    /** Jak moc svítí okna, lampy a světla dráhy (0 den … 1 noc). */
    val nightK: Float,
)

internal fun skyPresets(map: MapType): Array<SkyLight> = arrayOf(
    SkyLight(
        fog = when (map) {
            MapType.MOUNTAINS -> floatArrayOf(0.74f, 0.87f, 0.96f)
            MapType.CANYONS -> floatArrayOf(0.79f, 0.86f, 0.93f)
            MapType.ISLANDS -> floatArrayOf(0.67f, 0.89f, 0.97f)
            else -> floatArrayOf(0.82f, 0.90f, 0.96f)
        },
        dir = norm(-0.75f, 0.60f, 0.32f), light = floatArrayOf(0.98f, 0.86f, 0.68f),
        ambSky = floatArrayOf(0.42f, 0.55f, 0.72f),
        ambGround = if (map == MapType.CANYONS) floatArrayOf(0.43f, 0.32f, 0.26f) else floatArrayOf(0.30f, 0.31f, 0.35f),
        skyColor = floatArrayOf(0.36f, 0.72f, 0.95f), zenith = floatArrayOf(0.05f, 0.31f, 0.73f),
        sunColor = floatArrayOf(1f, 0.92f, 0.75f), halo = 1f, nightK = 0f,
    ),
    // západ slunce: nízké oranžové slunce, růžový opar, okna se začínají rozsvěcet
    SkyLight(
        fog = floatArrayOf(0.99f, 0.62f, 0.40f),
        dir = norm(-0.26f, 0.20f, -0.95f), light = floatArrayOf(1.0f, 0.49f, 0.20f),
        ambSky = floatArrayOf(0.42f, 0.34f, 0.54f), ambGround = floatArrayOf(0.24f, 0.20f, 0.27f),
        skyColor = floatArrayOf(0.72f, 0.49f, 0.60f), zenith = floatArrayOf(0.12f, 0.16f, 0.46f),
        sunColor = floatArrayOf(1f, 0.65f, 0.24f), halo = 3.5f, nightK = 0.6f,
    ),
    // Měsíční svit a rozptýlené světlo ve stínu. Obzor a obloha zůstávají tmavé.
    SkyLight(
        fog = floatArrayOf(0.13f, 0.23f, 0.42f),
        dir = norm(0.32f, 0.25f, -0.91f), light = floatArrayOf(0.33f, 0.45f, 0.70f),
        ambSky = floatArrayOf(0.21f, 0.27f, 0.39f), ambGround = floatArrayOf(0.13f, 0.16f, 0.24f),
        skyColor = floatArrayOf(0.06f, 0.13f, 0.29f), zenith = floatArrayOf(0.01f, 0.02f, 0.09f),
        sunColor = floatArrayOf(0.92f, 0.94f, 1f), halo = 1f, nightK = 1f,
    ),
    // déšť (v horách sníh): zataženo, šedý opar, kratší dohled, okna trochu svítí
    if (map == MapType.MOUNTAINS) SkyLight(
        fog = floatArrayOf(0.80f, 0.82f, 0.86f),
        dir = norm(-0.3f, 0.85f, 0.4f), light = floatArrayOf(0.42f, 0.43f, 0.46f),
        ambSky = floatArrayOf(0.55f, 0.58f, 0.63f), ambGround = floatArrayOf(0.34f, 0.34f, 0.36f),
        skyColor = floatArrayOf(0.72f, 0.75f, 0.80f), zenith = floatArrayOf(0.55f, 0.58f, 0.64f),
        sunColor = floatArrayOf(0.25f, 0.25f, 0.26f), halo = 1f, nightK = 0.25f,
    ) else SkyLight(
        fog = floatArrayOf(0.53f, 0.57f, 0.62f),
        dir = norm(-0.3f, 0.85f, 0.4f), light = floatArrayOf(0.40f, 0.41f, 0.44f),
        ambSky = floatArrayOf(0.42f, 0.46f, 0.52f), ambGround = floatArrayOf(0.25f, 0.25f, 0.26f),
        skyColor = floatArrayOf(0.48f, 0.52f, 0.57f), zenith = floatArrayOf(0.34f, 0.38f, 0.44f),
        sunColor = floatArrayOf(0.2f, 0.2f, 0.21f), halo = 1f, nightK = 0.3f,
    ),
)

private fun norm(x: Float, y: Float, z: Float): FloatArray {
    val l = sqrt(x * x + y * y + z * z)
    return floatArrayOf(x / l, y / l, z / l)
}
