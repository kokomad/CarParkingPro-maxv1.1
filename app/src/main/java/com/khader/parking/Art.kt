package com.khader.parking

import android.graphics.*
import kotlin.random.Random

object Art {
    val PALETTE = intArrayOf(
        col(0xFF2E86DE), col(0xFFECEFF1), col(0xFF2B3440), col(0xFFFFC312),
        col(0xFF10AC84), col(0xFFEE5253), col(0xFFB0B8C4), col(0xFF8854D0)
    )

    private fun mix(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    fun asphalt(): Bitmap {
        val n = 256
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val r = Random(7)
        val px = IntArray(n * n)
        for (i in px.indices) { val g = 50 + r.nextInt(-8, 9); px[i] = Color.rgb(g, g + 2, g + 7) }
        bmp.setPixels(px, 0, n, 0, 0, n, n)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 7) {
            val x = 50f + r.nextFloat() * 156f; val y = 50f + r.nextFloat() * 156f; val rad = 18f + r.nextFloat() * 26f
            p.shader = RadialGradient(x, y, rad, col(0x30000000), col(0x00000000), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, p)
        }
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f; p.color = col(0x55101418)
        for (i in 0 until 5) {
            val path = Path()
            var x = 30f + r.nextFloat() * 190f; var y = 30f + r.nextFloat() * 190f
            path.moveTo(x, y)
            for (k in 0 until 5) { x += r.nextFloat() * 22f - 8f; y += r.nextFloat() * 22f - 8f; path.lineTo(x.coerceIn(10f, 246f), y.coerceIn(10f, 246f)) }
            c.drawPath(path, p)
        }
        return bmp
    }

    fun stripes(): Bitmap {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(col(0xFFF2C200))
        val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = col(0xFF15181D); p.strokeWidth = 14f
        var k = -64
        while (k <= 64) { c.drawLine(k.toFloat(), 0f, (k + 64).toFloat(), 64f, p); k += 32 }
        return bmp
    }

    fun car(base: Int, player: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(200, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.translate(100f, 48f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val light = mix(base, Color.WHITE, 0.4f); val dark = mix(base, Color.BLACK, 0.45f)
        // wheels
        p.color = col(0xFF0E0E10)
        for (x in floatArrayOf(-54f, 56f)) {
            c.drawRoundRect(x - 11f, -40f, x + 11f, -28f, 4f, 4f, p)
            c.drawRoundRect(x - 11f, 28f, x + 11f, 40f, 4f, 4f, p)
        }
        // mirrors
        p.color = dark
        c.drawRoundRect(8f, -43f, 20f, -34f, 3f, 3f, p); c.drawRoundRect(8f, 34f, 20f, 43f, 3f, 3f, p)
        // body
        val body = RectF(-88f, -36f, 88f, 36f)
        p.shader = LinearGradient(0f, -36f, 0f, 36f, intArrayOf(dark, base, light, base, dark),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(body, 26f, 26f, p); p.shader = null
        if (player) {
            c.save()
            val cp = Path(); cp.addRoundRect(body, 26f, 26f, Path.Direction.CW); c.clipPath(cp)
            p.color = Color.WHITE
            c.drawRect(-88f, -10f, 88f, -4f, p); c.drawRect(-88f, 4f, 88f, 10f, p)
            c.restore()
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = col(0x55FFFFFF)
        c.drawRoundRect(body, 26f, 26f, p)
        p.strokeWidth = 1.5f; p.color = col(0x66000000)
        c.drawLine(42f, -24f, 84f, -15f, p); c.drawLine(42f, 24f, 84f, 15f, p)
        c.drawLine(-70f, -22f, -84f, -16f, p); c.drawLine(-70f, 22f, -84f, 16f, p)
        p.style = Paint.Style.FILL
        // glass
        p.shader = LinearGradient(-36f, 0f, 38f, 0f, col(0xFF0A1118), col(0xFF24394F), Shader.TileMode.CLAMP)
        c.drawRoundRect(-36f, -27f, 38f, 27f, 12f, 12f, p); p.shader = null
        // roof
        val roofBase = if (player) col(0xFF14171C) else base
        val rl = mix(roofBase, Color.WHITE, 0.35f); val rd = mix(roofBase, Color.BLACK, 0.4f)
        p.shader = LinearGradient(0f, -25f, 0f, 25f, intArrayOf(rd, roofBase, rl, roofBase, rd),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(-17f, -25f, 17f, 25f, 10f, 10f, p); p.shader = null
        // glass reflections
        p.color = col(0x45FFFFFF)
        val rf = Path(); rf.moveTo(20f, -23f); rf.lineTo(31f, -18f); rf.lineTo(31f, -9f); rf.lineTo(20f, -13f); rf.close()
        c.drawPath(rf, p)
        // lights
        p.color = col(0xFFFFF4B0)
        c.drawRoundRect(80f, -31f, 89f, -18f, 4f, 4f, p); c.drawRoundRect(80f, 18f, 89f, 31f, 4f, 4f, p)
        p.color = col(0xFFD01515)
        c.drawRoundRect(-89f, -31f, -82f, -18f, 3f, 3f, p); c.drawRoundRect(-89f, 18f, -82f, 31f, 3f, 3f, p)
        return bmp
    }

    /** Car bitmap (same 200x96 format as car()) drawn from a CarStyle. */
    fun skin(style: CarStyle): Bitmap {
        val bmp = Bitmap.createBitmap(200, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        CarArt.draw(c, style, 100f, 48f, 176f, 0f, false, false)
        return bmp
    }
}
