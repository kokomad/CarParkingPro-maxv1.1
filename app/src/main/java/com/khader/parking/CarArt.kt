package com.khader.parking

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/** Car family. widthRatio = width / length. open = convertible (seats visible). */
enum class CarClass(val widthRatio: Float, val open: Boolean = false) {
    F1(0.46f), SUPERCAR(0.43f), SUPERCAR_OPEN(0.43f, true), MUSCLE(0.42f)
}

private fun c(hex: String) = Color.parseColor(hex)

/** 15 cars inspired by the attached images. unlockLevel = level that unlocks the car. */
enum class CarStyle(
    val title: String,
    val cls: CarClass,
    val body: Int,
    val accent: Int,
    val stripe: Int?,
    val unlockLevel: Int
) {
    ORANGE_MUSCLE("Retro Orange", CarClass.MUSCLE, c("#EF6C00"), c("#B0BEC5"), c("#B0BEC5"), 1),
    RED_MUSCLE("Crimson", CarClass.MUSCLE, c("#D32F2F"), c("#212121"), c("#212121"), 1),
    BLUE_MUSCLE("Blue Stripe", CarClass.MUSCLE, c("#1565C0"), c("#FFFFFF"), c("#FFFFFF"), 2),
    RED_GT("Red Coupe", CarClass.SUPERCAR, c("#E53935"), c("#111111"), c("#111111"), 3),
    YELLOW_SUPER("Canary", CarClass.SUPERCAR_OPEN, c("#FDD835"), c("#111111"), null, 4),
    GREEN_SUPER("Viper Green", CarClass.SUPERCAR_OPEN, c("#43A047"), c("#1B1B1B"), null, 5),
    RED_F1("Red Racer", CarClass.F1, c("#C62828"), c("#FFFFFF"), null, 6),
    WHITE_SUPER("Arctic", CarClass.SUPERCAR_OPEN, c("#F5F5F5"), c("#E53935"), null, 7),
    ORANGE_SUPER("Sunset", CarClass.SUPERCAR, c("#FB8C00"), c("#111111"), null, 8),
    NAVY_SUPER("Nordic Navy", CarClass.SUPERCAR, c("#2B3A67"), c("#C0C8D8"), c("#C0C8D8"), 9),
    BLUE_F1("Blue Bull", CarClass.F1, c("#1A2A6C"), c("#F9C80E"), null, 11),
    SKY_F1("Sky GP", CarClass.F1, c("#1E88E5"), c("#0D1B3E"), null, 13),
    SCARLET_F1("Scarlet GP", CarClass.F1, c("#D50000"), c("#FFFFFF"), null, 15),
    SILVER_F1("Silver Arrow", CarClass.F1, c("#1C1C1E"), c("#00BFA5"), null, 17),
    TRICOLORE("Tricolore", CarClass.SUPERCAR, c("#FDD835"), c("#FFFFFF"), c("#FFFFFF"), 19)
}

/**
 * Draws a car seen from above. Convention: angleDeg = 0 -> nose points to +X (right),
 * -90 -> nose points up. (cx, cy) = car centre in pixels, len = car length in pixels.
 */
object CarArt {
    private val DARK = c("#15171A")
    private val GLASS = c("#1B222B")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()

    fun draw(
        cv: Canvas, s: CarStyle, cx: Float, cy: Float, len: Float,
        angleDeg: Float, braking: Boolean = false, shadow: Boolean = true
    ) {
        val w = len * s.cls.widthRatio
        cv.save()
        cv.translate(cx, cy)
        cv.rotate(angleDeg)
        if (shadow) {
            p.reset(); p.isAntiAlias = true; p.color = 0x44000000
            rf.set(-len / 2 + 2f, -w / 2 + 3f, len / 2 + 2f, w / 2 + 3f)
            cv.drawRoundRect(rf, w / 3, w / 3, p)
        }
        if (s.cls == CarClass.F1) f1(cv, s, len, w) else road(cv, s, len, w, braking)
        cv.restore()
    }

    private fun rr(cv: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int, rad: Float = 0f) {
        p.reset(); p.isAntiAlias = true; p.color = color
        rf.set(l, t, r, b)
        cv.drawRoundRect(rf, rad, rad, p)
    }

    private fun shade(color: Int, f: Float): Int {
        val r = (Color.red(color) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * f).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun f1(cv: Canvas, s: CarStyle, L: Float, w: Float) {
        // wheels
        val wl = 0.18f * L
        val ww = w * 0.22f
        for (sx in floatArrayOf(-1f, 1f)) for (sy in floatArrayOf(-1f, 1f)) {
            val x = sx * 0.30f * L
            val y = sy * (w / 2 - ww / 2)
            rr(cv, x - wl / 2, y - ww / 2, x + wl / 2, y + ww / 2, DARK, ww * 0.3f)
        }
        // wings
        rr(cv, 0.40f * L, -w / 2, 0.50f * L, w / 2, DARK, 1f)
        rr(cv, 0.47f * L, -w / 2, 0.50f * L, w / 2, s.accent, 1f)
        rr(cv, -0.50f * L, -0.45f * w, -0.43f * L, 0.45f * w, DARK, 1f)
        rr(cv, -0.50f * L, -0.45f * w, -0.48f * L, 0.45f * w, s.accent, 1f)
        // body
        val pts = floatArrayOf(0.42f, 0f, 0.15f, 0.14f, -0.05f, 0.27f, -0.25f, 0.25f, -0.42f, 0.10f)
        path.reset()
        path.moveTo(pts[0] * L, 0f)
        var i = 2
        while (i < pts.size) { path.lineTo(pts[i] * L, -pts[i + 1] * w); i += 2 }
        i = pts.size - 2
        while (i >= 2) { path.lineTo(pts[i] * L, pts[i + 1] * w); i -= 2 }
        path.close()
        p.reset(); p.isAntiAlias = true; p.color = s.body
        cv.drawPath(path, p)
        // centre stripe + cockpit
        rr(cv, -0.40f * L, -0.03f * w, 0.40f * L, 0.03f * w, s.accent)
        p.reset(); p.isAntiAlias = true; p.color = DARK
        cv.drawCircle(0.02f * L, 0f, 0.12f * w, p)
        p.color = s.accent
        cv.drawCircle(0.02f * L, 0f, 0.07f * w, p)
        p.color = DARK; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.03f
        cv.drawCircle(0.02f * L, 0f, 0.15f * w, p)
    }

    private fun road(cv: Canvas, s: CarStyle, L: Float, w: Float, braking: Boolean) {
        val wl = 0.20f * L
        val ww = w * 0.16f
        for (sx in floatArrayOf(-1f, 1f)) for (sy in floatArrayOf(-1f, 1f)) {
            val x = sx * 0.30f * L
            val y = sy * (w / 2 - ww * 0.2f)
            rr(cv, x - wl / 2, y - ww / 2, x + wl / 2, y + ww / 2, DARK, ww * 0.3f)
        }
        // body with a soft gradient
        rf.set(-L / 2, -w * 0.47f, L / 2, w * 0.47f)
        p.reset(); p.isAntiAlias = true
        p.shader = LinearGradient(
            0f, -w / 2, 0f, w / 2,
            intArrayOf(shade(s.body, 1.25f), s.body, shade(s.body, 0.75f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        cv.drawRoundRect(rf, w * 0.38f, w * 0.38f, p)
        // racing stripes
        s.stripe?.let {
            rr(cv, -0.48f * L, -0.17f * w, 0.48f * L, -0.06f * w, it)
            rr(cv, -0.48f * L, 0.06f * w, 0.48f * L, 0.17f * w, it)
        }
        // cabin
        if (s.cls.open) {
            rr(cv, -0.26f * L, -0.38f * w, 0.12f * L, 0.38f * w, GLASS, w * 0.12f)
            rr(cv, -0.20f * L, -0.30f * w, -0.10f * L, -0.06f * w, s.accent, w * 0.06f)
            rr(cv, -0.20f * L, 0.06f * w, -0.10f * L, 0.30f * w, s.accent, w * 0.06f)
            rr(cv, 0.10f * L, -0.38f * w, 0.14f * L, 0.38f * w, DARK)
        } else {
            rr(cv, -0.26f * L, -0.38f * w, 0.16f * L, 0.38f * w, GLASS, w * 0.12f)
            rr(cv, -0.17f * L, -0.33f * w, 0.03f * L, 0.33f * w, shade(s.body, 1.1f), w * 0.10f)
        }
        // engine cover (supercars) or hood scoop (muscle)
        if (s.cls == CarClass.MUSCLE) rr(cv, 0.20f * L, -0.10f * w, 0.34f * L, 0.10f * w, DARK, w * 0.05f)
        else rr(cv, -0.46f * L, -0.20f * w, -0.30f * L, 0.20f * w, c("#22282F"), w * 0.05f)
        // lights + mirrors
        val tail = if (braking) c("#FF1744") else c("#B71C1C")
        for (sy in floatArrayOf(-1f, 1f)) {
            rr(cv, 0.45f * L, minOf(sy * 0.2f, sy * 0.38f) * w, 0.50f * L, maxOf(sy * 0.2f, sy * 0.38f) * w, c("#FFF8D0"), 1f)
            rr(cv, -0.50f * L, minOf(sy * 0.2f, sy * 0.38f) * w, -0.46f * L, maxOf(sy * 0.2f, sy * 0.38f) * w, tail, 1f)
            rr(cv, 0.10f * L, minOf(sy * 0.44f, sy * 0.56f) * w, 0.15f * L, maxOf(sy * 0.44f, sy * 0.56f) * w, shade(s.body, 0.8f), 1f)
        }
    }
}
