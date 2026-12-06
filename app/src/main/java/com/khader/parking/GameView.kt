package com.khader.parking

import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.Locale
import kotlin.math.*
import kotlin.random.Random

enum class Screen { MENU, PLAY, PAUSE, WIN }

private class Box {
    var cx = 0f; var cy = 0f; var hx = 0f; var hy = 0f; var c = 1f; var s = 0f
    fun set(x: Float, y: Float, w: Float, h: Float, a: Float) {
        cx = x; cy = y; hx = w / 2f; hy = h / 2f; c = cos(a); s = sin(a)
    }
}

private class Pt(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float,
                 val max: Float, val size: Float, val color: Int, val kind: Int)

private class Circ(val x: Float, val y: Float, val r: Float) {
    fun hit(px: Float, py: Float, k: Float = 1.2f): Boolean = hypot(px - x, py - y) <= r * k
}

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {
    private val levels = Levels.all
    private val prefs = context.getSharedPreferences("parking", Context.MODE_PRIVATE)
    private val sfx = Sfx().also { it.enabled = prefs.getBoolean("snd", true) }
    private val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private var thread: Thread? = null
    @Volatile private var running = false
    private val lock = Any()

    private var screen = Screen.MENU
    private var W = 1f; private var H = 1f; private var u = 1f; private var sc = 1f
    private var level = levels[0]
    private var lvlIdx = 0

    private var cx = 0f; private var cy = 0f; private var ca = 0f; private var cv = 0f; private var steer = 0f
    private var camX = 0f; private var camY = 0f
    private var time = 0f; private var hits = 0; private var hold = 0f; private var simT = 0f; private var lastHit = -9f
    private var anim = 0f; private var hintT = 0f; private var stars = 0; private var parkSt = 0
    private var pL = false; private var pR = false; private var pGas = false; private var pBrk = false
    private var gearR = false; private var braking = false

    private val parts = ArrayList<Pt>()
    private val skid = FloatArray(900); private var skidN = 0; private var skidI = 0
    private val carBox = Box(); private val obBox = Box()
    private var mx = 0f; private var my = 0f; private var md = 0f

    private var bL = Circ(0f, 0f, 1f); private var bR = Circ(0f, 0f, 1f)
    private var bGas = Circ(0f, 0f, 1f); private var bBrk = Circ(0f, 0f, 1f); private var bGear = Circ(0f, 0f, 1f)
    private var bPause = Circ(0f, 0f, 1f); private var bRestart = Circ(0f, 0f, 1f); private var bSnd = Circ(0f, 0f, 1f)
    private val tiles = ArrayList<RectF>()
    private var vignette: Paint? = null

    // ---- paints / art ----
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
    }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val asphaltPaint = Paint().apply {
        shader = BitmapShader(Art.asphalt(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
            it.setLocalMatrix(Matrix().apply { setScale(8f / 256f, 8f / 256f) })
        }
        isFilterBitmap = true
    }
    private val menuAsphalt = Paint().apply {
        shader = BitmapShader(Art.asphalt(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        isFilterBitmap = true
    }
    private val stripePaint = Paint().apply {
        shader = BitmapShader(Art.stripes(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
            it.setLocalMatrix(Matrix().apply { setScale(1.5f / 64f, 1.5f / 64f) })
        }
    }
    private val treePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(-0.25f, -0.25f, 1.1f,
            intArrayOf(col(0xFF7BD35A), col(0xFF2F9E44), col(0xFF1B6B2C)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(2.2f, 0f, 11f, 0f, col(0x66FFF6C8), col(0x00FFF6C8), Shader.TileMode.CLAMP)
    }
    private val redGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1.3f, col(0xCCFF2020), col(0x00FF2020), Shader.TileMode.CLAMP)
    }
    private val whiteGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1.1f, col(0xBBFFFFFF), col(0x00FFFFFF), Shader.TileMode.CLAMP)
    }
    private val styles = CarStyle.values()
    private val skinBmps = Array(styles.size) { Art.skin(styles[it]) }
    private var skinIdx = prefs.getInt("car", 0).coerceIn(0, styles.size - 1)
    private val playerBmp: Bitmap get() = skinBmps[skinIdx]
    private val npcStyles = arrayOf(
        CarStyle.RED_GT, CarStyle.BLUE_MUSCLE, CarStyle.WHITE_SUPER, CarStyle.GREEN_SUPER,
        CarStyle.ORANGE_SUPER, CarStyle.NAVY_SUPER, CarStyle.YELLOW_SUPER, CarStyle.ORANGE_MUSCLE
    )
    private val carBmps = Array(npcStyles.size) { skinBmps[npcStyles[it].ordinal] }
    private var ts = 1f
    private var carRect = RectF()

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    // ---------------- lifecycle ----------------
    override fun surfaceCreated(h: SurfaceHolder) {
        running = true
        thread = Thread(this).also { it.start() }
    }

    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { relayout(w.toFloat(), hh.toFloat()) }

    override fun surfaceDestroyed(h: SurfaceHolder) {
        running = false
        try { thread?.join(800) } catch (e: Exception) { }
        synchronized(lock) { if (screen == Screen.PLAY) screen = Screen.PAUSE; clearPress() }
        sfx.stopEngine()
    }

    fun onBack(): Boolean = synchronized(lock) {
        when (screen) {
            Screen.PLAY -> { screen = Screen.PAUSE; clearPress(); sfx.stopEngine(); true }
            Screen.PAUSE -> { screen = Screen.PLAY; true }
            Screen.WIN -> { screen = Screen.MENU; true }
            Screen.MENU -> false
        }
    }

    private fun clearPress() { pL = false; pR = false; pGas = false; pBrk = false }

    private fun relayout(w: Float, h: Float) {
        synchronized(lock) {
            W = w; H = h; u = h / 100f; sc = h / 24f
            bL = Circ(16 * u, H - 17 * u, 11 * u); bR = Circ(41 * u, H - 17 * u, 11 * u)
            bGas = Circ(W - 17 * u, H - 18 * u, 13 * u); bBrk = Circ(W - 44 * u, H - 15 * u, 10.5f * u)
            bGear = Circ(W - 17 * u, H - 47 * u, 8 * u)
            bPause = Circ(W - 9 * u, 9 * u, 5.5f * u); bRestart = Circ(W - 21 * u, 9 * u, 5.5f * u)
            bSnd = Circ(W - 9 * u, 9 * u, 5.5f * u)
            tiles.clear()
            val gap = 2 * u; val tw = (W * 0.9f - 5 * gap) / 6f
            val rows = (levels.size + 5) / 6
            val th = min(25 * u, (63 * u - (rows - 1) * gap) / rows)
            ts = th / (25 * u)
            carRect = RectF(W * 0.2f - 11 * u, 8 * u, W * 0.2f + 11 * u, 28 * u)
            val left = (W - (6 * tw + 5 * gap)) / 2f
            for (i in 0 until levels.size) {
                val r = i / 6; val k = i % 6
                val x = left + k * (tw + gap); val y = 30 * u + r * (th + gap)
                tiles.add(RectF(x, y, x + tw, y + th))
            }
            vignette = Paint().apply {
                shader = RadialGradient(W / 2, H / 2, max(W, H) * 0.7f, intArrayOf(0, 0, col(0x99000000)),
                    floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            }
            menuAsphalt.shader.let { s -> (s as BitmapShader).setLocalMatrix(Matrix().apply { setScale(u * 20f / 256f, u * 20f / 256f) }) }
        }
    }

    override fun run() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            var dt = (now - last) / 1e9f; last = now
            if (dt > 0.05f) dt = 0.05f
            var c: Canvas? = null
            try {
                c = if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
                if (c != null) synchronized(lock) { update(dt); render(c) }
            } catch (e: Throwable) {
            } finally {
                try { if (c != null) holder.unlockCanvasAndPost(c) } catch (e: Throwable) { }
            }
            val spent = (System.nanoTime() - now) / 1_000_000L
            if (spent < 15) try { Thread.sleep(15 - spent) } catch (e: Exception) { }
        }
    }

    // ---------------- game logic ----------------
    private fun startLevel(i: Int) {
        lvlIdx = i; level = levels[i]
        cx = level.sx; cy = level.sy; ca = level.sa; cv = 0f; steer = 0f
        time = 0f; hits = 0; hold = 0f; simT = 0f; lastHit = -9f; parkSt = 0
        parts.clear(); skidN = 0; skidI = 0; gearR = false; clearPress()
        for (o in level.obs) o.update(0f)
        camX = cx; camY = cy; updateCam(1f)
        hintT = 5f; screen = Screen.PLAY
        sfx.startEngine()
    }

    private fun approach(v: Float, t: Float, d: Float): Float = if (v < t) min(v + d, t) else max(v - d, t)

    private fun update(dt: Float) {
        anim += dt
        if (screen == Screen.MENU || screen == Screen.PAUSE) return
        simT += dt
        for (o in level.obs) if (o.moving) o.update(simT)
        if (screen == Screen.PLAY) {
            time += dt; if (hintT > 0f) hintT -= dt
            physics(dt)
            collide()
            checkPark(dt)
            sfx.engine(min(1f, abs(cv) / 9f) * (if (pGas) 1f else 0.55f))
        }
        updateParts(dt)
        updateCam(min(1f, dt * 5f))
    }

    private fun physics(dt: Float) {
        val dir = if (gearR) -1f else 1f
        braking = pBrk || (pGas && cv * dir < -0.2f)
        if (pGas && !pBrk) {
            if (cv * dir < 0f) cv = approach(cv, 0f, 16f * dt)
            else {
                val vmax = if (gearR) 4.5f else 9.5f; val acc = if (gearR) 3.8f else 5.2f
                cv += dir * acc * (1f - abs(cv) / vmax) * dt
            }
        } else if (pBrk) cv = approach(cv, 0f, 18f * dt)
        else cv = approach(cv, 0f, 2.5f * dt)

        val tgt = (if (pR) 1f else 0f) - (if (pL) 1f else 0f)
        steer = approach(steer, tgt, (if (tgt != 0f) 3.0f else 5.0f) * dt)
        val delta = steer * 0.62f / (1f + abs(cv) * 0.09f)
        val om = cv * tan(delta) / 2.8f
        ca += om * dt
        cx += (cos(ca) * cv - sin(ca) * om * 1.25f) * dt
        cy += (sin(ca) * cv + cos(ca) * om * 1.25f) * dt

        if (braking && abs(cv) > 2.5f) addSkid()
        if (ca > 20f || ca < -20f) ca %= (2f * PI.toFloat())
    }

    private fun addSkid() {
        for (sy in floatArrayOf(-0.8f, 0.8f)) {
            val lx = -1.25f
            val wx = cx + lx * cos(ca) - sy * sin(ca); val wy = cy + lx * sin(ca) + sy * cos(ca)
            skid[skidI * 3] = wx; skid[skidI * 3 + 1] = wy; skid[skidI * 3 + 2] = ca
            skidI = (skidI + 1) % 300; if (skidN < 300) skidN++
        }
    }

    private fun overlap(a: Box, b: Box): Boolean {
        var best = Float.MAX_VALUE
        val dx = a.cx - b.cx; val dy = a.cy - b.cy
        for (k in 0 until 4) {
            val nx = when (k) { 0 -> a.c; 1 -> -a.s; 2 -> b.c; else -> -b.s }
            val ny = when (k) { 0 -> a.s; 1 -> a.c; 2 -> b.s; else -> b.c }
            val ra = a.hx * abs(nx * a.c + ny * a.s) + a.hy * abs(-nx * a.s + ny * a.c)
            val rb = b.hx * abs(nx * b.c + ny * b.s) + b.hy * abs(-nx * b.s + ny * b.c)
            val d = dx * nx + dy * ny
            val o = ra + rb - abs(d)
            if (o <= 0f) return false
            if (o < best) { best = o; val sg = if (d >= 0f) 1f else -1f; mx = nx * sg; my = ny * sg }
        }
        md = best
        return true
    }

    private fun collide() {
        for (pass in 0 until 2) {
            carBox.set(cx, cy, 4.3f, 1.75f, ca)
            for (o in level.obs) {
                if (o.kind != Kind.WALL && (abs(o.cx - cx) > 6f || abs(o.cy - cy) > 6f)) continue
                obBox.set(o.cx, o.cy, o.w, o.h, o.a)
                if (!overlap(carBox, obBox)) continue
                cx += mx * (md + 0.01f); cy += my * (md + 0.01f)
                carBox.set(cx, cy, 4.3f, 1.75f, ca)
                val vx = cos(ca) * cv; val vy = sin(ca) * cv
                val vn = vx * mx + vy * my
                if (vn < 0f) {
                    val nvx = vx - vn * mx * 1.25f; val nvy = vy - vn * my * 1.25f
                    cv = (nvx * cos(ca) + nvy * sin(ca)) * 0.7f
                }
                if ((abs(vn) > 1.0f || o.moving) && simT - lastHit > 0.8f) onHit(cx - mx * 1.0f, cy - my * 1.0f)
            }
        }
    }

    private fun onHit(x: Float, y: Float) {
        hits++; lastHit = simT
        sfx.crash()
        try {
            if (Build.VERSION.SDK_INT >= 26) vib?.vibrate(VibrationEffect.createOneShot(45, 160))
        } catch (e: Throwable) { }
        for (i in 0 until 14) {
            val a = Random.nextFloat() * 6.283f; val s = 2f + Random.nextFloat() * 6f
            parts.add(Pt(x, y, cos(a) * s, sin(a) * s, 0.5f, 0.5f, 0.09f, col(0xFFFFC107), 0))
        }
        for (i in 0 until 6) {
            val a = Random.nextFloat() * 6.283f
            parts.add(Pt(x, y, cos(a) * 1.2f, sin(a) * 1.2f, 0.9f, 0.9f, 0.35f, col(0xFF9AA0A6), 1))
        }
    }

    private fun checkPark(dt: Float) {
        val sl = level.slot
        val c = cos(-sl.a); val s = sin(-sl.a)
        var inside = 0
        for (sx in floatArrayOf(-1f, 1f)) for (sy in floatArrayOf(-1f, 1f)) {
            val lx = sx * 2.15f; val ly = sy * 0.875f
            val wx = cx + lx * cos(ca) - ly * sin(ca); val wy = cy + lx * sin(ca) + ly * cos(ca)
            val dx = wx - sl.x; val dy = wy - sl.y
            val px = dx * c - dy * s; val py = dx * s + dy * c
            if (abs(px) <= sl.w / 2f && abs(py) <= sl.h / 2f) inside++
        }
        val pi = PI.toFloat()
        var d = ((ca - sl.a) % pi + pi) % pi
        if (d > pi / 2f) d = pi - d
        parkSt = if (inside == 4 && d < 0.28f) 2 else if (inside >= 1) 1 else 0
        hold = if (parkSt == 2 && abs(cv) < 0.3f) hold + dt else max(0f, hold - dt * 2f)
        if (hold >= 1.2f) win()
    }

    private fun win() {
        screen = Screen.WIN; cv = 0f; clearPress()
        stars = if (hits == 0 && time <= level.par) 3 else if (hits <= 2 && time <= level.par * 1.8f) 2 else 1
        val k = "s$lvlIdx"
        if (stars > prefs.getInt(k, 0)) prefs.edit().putInt(k, stars).apply()
        sfx.stopEngine(); sfx.win()
        val cols = intArrayOf(col(0xFFFFC107), col(0xFF2ECC71), col(0xFF42A5F5), col(0xFFEF5350), col(0xFFAB47BC))
        for (i in 0 until 110) {
            val a = Random.nextFloat() * 6.283f; val s = 3f + Random.nextFloat() * 9f
            parts.add(Pt(level.slot.x, level.slot.y, cos(a) * s, sin(a) * s, 1.8f, 1.8f, 0.22f, cols[i % cols.size], 2))
        }
    }

    private fun updateParts(dt: Float) {
        val it = parts.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx * dt; p.y += p.vy * dt; p.life -= dt
            p.vx *= (1f - 1.6f * dt); p.vy *= (1f - 1.6f * dt)
            if (p.life <= 0f) it.remove()
        }
    }

    private fun updateCam(k: Float) {
        val tx = cx + cos(ca) * cv * 0.35f; val ty = cy + sin(ca) * cv * 0.35f
        camX += (tx - camX) * k; camY += (ty - camY) * k
        val vw = W / sc; val vh = H / sc
        camX = if (level.w + 4f <= vw) level.w / 2f else camX.coerceIn(vw / 2f - 2f, level.w - vw / 2f + 2f)
        camY = if (level.h + 4f <= vh) level.h / 2f else camY.coerceIn(vh / 2f - 2f, level.h - vh / 2f + 2f)
    }

    // ---------------- input ----------------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        synchronized(lock) {
            if (screen == Screen.PLAY) touchPlay(e)
            else if (e.actionMasked == MotionEvent.ACTION_UP) tap(e.x, e.y)
        }
        return true
    }

    private fun touchPlay(e: MotionEvent) {
        val act = e.actionMasked
        pL = false; pR = false; pGas = false; pBrk = false
        if (act != MotionEvent.ACTION_UP && act != MotionEvent.ACTION_CANCEL) {
            for (i in 0 until e.pointerCount) {
                if (act == MotionEvent.ACTION_POINTER_UP && i == e.actionIndex) continue
                val x = e.getX(i); val y = e.getY(i)
                if (bL.hit(x, y)) pL = true
                if (bR.hit(x, y)) pR = true
                if (bGas.hit(x, y)) pGas = true
                if (bBrk.hit(x, y)) pBrk = true
            }
        }
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
            val i = e.actionIndex; val x = e.getX(i); val y = e.getY(i)
            if (bGear.hit(x, y, 1.1f)) { if (abs(cv) < 1.5f) gearR = !gearR }
            else if (bPause.hit(x, y, 1.1f)) { screen = Screen.PAUSE; clearPress(); sfx.stopEngine() }
            else if (bRestart.hit(x, y, 1.1f)) startLevel(lvlIdx)
        }
    }

    private fun unlocked(i: Int): Boolean = i == 0 || prefs.getInt("s${i - 1}", 0) > 0

    private fun dlgPanel() = RectF(W / 2 - 50 * u, H / 2 - 34 * u, W / 2 + 50 * u, H / 2 + 34 * u)
    private fun dlgBtn(i: Int): RectF {
        val p = dlgPanel(); val l = p.left + 5 * u + i * 31 * u
        return RectF(l, p.bottom - 17 * u, l + 28 * u, p.bottom - 6 * u)
    }

    private fun tap(x: Float, y: Float) {
        when (screen) {
            Screen.MENU -> {
                if (bSnd.hit(x, y, 1.1f)) { toggleSound(); return }
                if (carRect.contains(x, y)) { cycleSkin(); return }
                for (i in tiles.indices) if (tiles[i].contains(x, y) && unlocked(i)) { startLevel(i); return }
            }
            Screen.PAUSE -> {
                if (bSnd.hit(x, y, 1.1f)) { toggleSound(); return }
                if (dlgBtn(0).contains(x, y)) { screen = Screen.PLAY }
                else if (dlgBtn(1).contains(x, y)) startLevel(lvlIdx)
                else if (dlgBtn(2).contains(x, y)) { screen = Screen.MENU }
            }
            Screen.WIN -> {
                if (dlgBtn(0).contains(x, y)) { if (lvlIdx + 1 < levels.size) startLevel(lvlIdx + 1) else screen = Screen.MENU }
                else if (dlgBtn(1).contains(x, y)) startLevel(lvlIdx)
                else if (dlgBtn(2).contains(x, y)) screen = Screen.MENU
            }
            else -> {}
        }
    }

    private fun cycleSkin() {
        for (step in 1..styles.size) {
            val n = (skinIdx + step) % styles.size
            if (unlocked(styles[n].unlockLevel - 1)) {
                skinIdx = n; prefs.edit().putInt("car", n).apply(); return
            }
        }
    }

    private fun toggleSound() {
        sfx.enabled = !sfx.enabled
        prefs.edit().putBoolean("snd", sfx.enabled).apply()
        if (!sfx.enabled) sfx.stopEngine()
    }

    // ---------------- drawing helpers ----------------
    private fun deg(a: Float) = a * 57.29578f

    private fun rbox(c: Canvas, x: Float, y: Float, w: Float, h: Float, a: Float, r: Float, p: Paint) {
        c.save(); c.translate(x, y); c.rotate(deg(a))
        c.drawRoundRect(-w / 2f, -h / 2f, w / 2f, h / 2f, r, r, p)
        c.restore()
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
                     al: Paint.Align = Paint.Align.CENTER) {
        txt.textSize = size; txt.color = color; txt.textAlign = al
        txt.setShadowLayer(u * 0.4f, 0f, u * 0.2f, col(0xAA000000))
        c.drawText(s, x, y, txt)
        txt.clearShadowLayer()
    }

    private fun tri(c: Canvas, x: Float, y: Float, r: Float, d: Float, p: Paint) {
        path.reset(); path.moveTo(r, 0f); path.lineTo(-r * 0.7f, -r * 0.85f); path.lineTo(-r * 0.7f, r * 0.85f); path.close()
        c.save(); c.translate(x, y); c.rotate(d); c.drawPath(path, p); c.restore()
    }

    private fun star(c: Canvas, x: Float, y: Float, r: Float, p: Paint) {
        path.reset()
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.45f
            val an = (-PI / 2 + i * PI / 5).toFloat()
            val px = x + cos(an) * rr; val py = y + sin(an) * rr
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close(); c.drawPath(path, p)
    }

    private fun fmt(t: Float): String = String.format(Locale.US, "%02d:%02d", t.toInt() / 60, t.toInt() % 60)

    private fun drawBmp(c: Canvas, bmp: Bitmap, x: Float, y: Float, a: Float, k: Float) {
        c.save(); c.translate(x, y); c.rotate(deg(a)); c.scale(k, k)
        c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, bmpPaint); c.restore()
    }

    // ---------------- draw ----------------
    private fun render(c: Canvas) {
        c.drawColor(col(0xFF0A0E13))
        if (screen == Screen.MENU) { drawMenu(c); return }
        drawWorld(c)
        vignette?.let { c.drawRect(0f, 0f, W, H, it) }
        drawHud(c)
        if (screen == Screen.PAUSE) drawPause(c)
        if (screen == Screen.WIN) drawWin(c)
    }

    private fun drawMenu(c: Canvas) {
        c.drawRect(0f, 0f, W, H, menuAsphalt)
        fill.color = col(0xC0070B12); c.drawRect(0f, 0f, W, H, fill)
        val sway = sin(anim * 1.2f) * 2f
        drawBmp(c, playerBmp, W * 0.2f, 16 * u, sway * 0.0174f, u * 0.1f)
        drawBmp(c, carBmps[3], W * 0.8f, 16 * u, PI.toFloat() - sway * 0.0174f, u * 0.1f)
        text(c, "ركن برو", W / 2, 16 * u, 14 * u, col(0xFFFFC107))
        txt.letterSpacing = 0.35f
        text(c, "PARKING PRO", W / 2, 23 * u, 3.6f * u, col(0xCCFFFFFF))
        txt.letterSpacing = 0f
        for (i in tiles.indices) {
            val r = tiles[i]; val ok = unlocked(i)
            fill.color = if (ok) col(0xCC1B2838) else col(0x88151B24)
            c.drawRoundRect(r, 2.5f * u, 2.5f * u, fill)
            stroke.strokeWidth = u * 0.35f
            stroke.color = if (ok) col(0xFFFFC107) else col(0x44FFFFFF)
            c.drawRoundRect(r, 2.5f * u, 2.5f * u, stroke)
            val us = u * ts
            if (ok) {
                text(c, (i + 1).toString(), r.centerX(), r.top + r.height() * 0.52f, 11 * us, Color.WHITE)
                val st = prefs.getInt("s$i", 0)
                for (k in 0 until 3) {
                    fill.color = if (k < st) col(0xFFFFC107) else col(0x55FFFFFF)
                    star(c, r.centerX() + (k - 1) * 6 * us, r.top + r.height() * 0.8f, 2.7f * us, fill)
                }
            } else {
                fill.color = col(0x88FFFFFF)
                c.drawRoundRect(r.centerX() - 3 * us, r.centerY() - 1 * us, r.centerX() + 3 * us, r.centerY() + 5 * us, us, us, fill)
                stroke.color = col(0x88FFFFFF); stroke.strokeWidth = us * 0.8f
                c.drawArc(r.centerX() - 2 * us, r.centerY() - 6 * us, r.centerX() + 2 * us, r.centerY() + 1.5f * us, 180f, 180f, false, stroke)
            }
        }
        text(c, styles[skinIdx].title, W * 0.2f, 24 * u, 2.8f * u, Color.WHITE)
        text(c, "اضغط السيارة لتغييرها", W * 0.2f, 27.2f * u, 2.2f * u, col(0xAAFFFFFF))
        var total = 0
        for (i in levels.indices) total += prefs.getInt("s$i", 0)
        text(c, "النجوم: $total/${levels.size * 3}", W * 0.8f, 24 * u, 2.8f * u, col(0xFFFFC107))
        drawSound(c)
        text(c, "Developed by Khader Abo Salha", W / 2, 97 * u, 3.4f * u, col(0xCCFFFFFF))
    }

    private fun drawSound(c: Canvas) {
        fill.color = col(0x99000000); c.drawCircle(bSnd.x, bSnd.y, bSnd.r, fill)
        stroke.color = col(0xAAFFFFFF); stroke.strokeWidth = u * 0.4f; c.drawCircle(bSnd.x, bSnd.y, bSnd.r - u * 0.3f, stroke)
        path.reset(); path.moveTo(bSnd.x - 2.6f * u, bSnd.y - 1.2f * u); path.lineTo(bSnd.x - 1f * u, bSnd.y - 1.2f * u)
        path.lineTo(bSnd.x + 1.4f * u, bSnd.y - 3f * u); path.lineTo(bSnd.x + 1.4f * u, bSnd.y + 3f * u)
        path.lineTo(bSnd.x - 1f * u, bSnd.y + 1.2f * u); path.lineTo(bSnd.x - 2.6f * u, bSnd.y + 1.2f * u); path.close()
        c.drawPath(path, icon)
        stroke.strokeWidth = u * 0.45f
        if (sfx.enabled) {
            c.drawArc(bSnd.x - 0.5f * u, bSnd.y - 2.2f * u, bSnd.x + 3.5f * u, bSnd.y + 2.2f * u, -50f, 100f, false, stroke)
        } else {
            stroke.color = col(0xFFFF5252)
            c.drawLine(bSnd.x - 3.5f * u, bSnd.y + 3.5f * u, bSnd.x + 3.5f * u, bSnd.y - 3.5f * u, stroke)
        }
    }

    private fun drawWorld(c: Canvas) {
        val lv = level
        c.save()
        c.translate(W / 2, H / 2); c.scale(sc, sc); c.translate(-camX, -camY)
        c.drawRect(0f, 0f, lv.w, lv.h, asphaltPaint)

        // painted bays under static cars
        stroke.color = col(0x99FFFFFF); stroke.strokeWidth = 0.09f
        for (o in lv.obs) if (o.kind == Kind.CAR && !o.moving) rbox(c, o.cx, o.cy, 5.3f, o.h + 0.75f, o.a, 0.05f, stroke)

        // target slot
        val sl = lv.slot
        val pulse = 0.5f + 0.5f * sin(anim * 4f)
        val sc3 = when (parkSt) { 2 -> col(0xFF2ECC71); 1 -> col(0xFFF1C40F); else -> col(0xFFFF4D4D) }
        fill.color = withA(sc3, (70 + 60 * pulse).toInt())
        rbox(c, sl.x, sl.y, sl.w, sl.h, sl.a, 0.1f, fill)
        stroke.color = col(0xFFFFFFFF); stroke.strokeWidth = 0.14f
        rbox(c, sl.x, sl.y, sl.w, sl.h, sl.a, 0.1f, stroke)
        c.save(); c.translate(sl.x, sl.y); c.rotate(deg(sl.a))
        txt.textSize = 2.2f; txt.color = col(0x99FFFFFF); txt.textAlign = Paint.Align.CENTER
        c.drawText("P", 0f, 0.8f, txt)
        c.restore()

        // skid marks
        fill.color = col(0x30000000)
        for (i in 0 until skidN) rbox(c, skid[i * 3], skid[i * 3 + 1], 0.55f, 0.2f, skid[i * 3 + 2], 0.08f, fill)

        // shadows
        for (o in lv.obs) {
            if (o.kind == Kind.WALL && o.color == 1) continue
            fill.color = col(0x44000000)
            val big = if (o.kind == Kind.CAR) 0.2f else 0.1f
            rbox(c, o.cx + 0.3f, o.cy + 0.4f, o.w + big, o.h + big, o.a, 0.4f, fill)
        }
        fill.color = col(0x55000000)
        rbox(c, cx + 0.3f, cy + 0.4f, 4.5f, 1.95f, ca, 0.6f, fill)

        // obstacles
        for (o in lv.obs) drawObs(c, o)

        // level theme: 1 sunset, 2 night, 3 wet
        if (lv.theme != 0) {
            fill.color = when (lv.theme) { 1 -> col(0x38FF8F00); 2 -> col(0x78060B24); else -> col(0x3040A4FF) }
            c.drawRect(0f, 0f, lv.w, lv.h, fill)
            if (lv.theme == 2) {
                stroke.color = withA(sc3, 230); stroke.strokeWidth = 0.14f
                rbox(c, sl.x, sl.y, sl.w, sl.h, sl.a, 0.1f, stroke)
            }
        }

        // player: headlight beam, glows, car
        c.save(); c.translate(cx, cy); c.rotate(deg(ca))
        path.reset(); path.moveTo(2.2f, -0.8f); path.lineTo(11f, -3.8f); path.lineTo(11f, 3.8f); path.lineTo(2.2f, 0.8f); path.close()
        c.drawPath(path, beamPaint)
        if (lv.theme == 2) c.drawPath(path, beamPaint)
        c.restore()
        drawBmp(c, playerBmp, cx, cy, ca, 1f / 40f)
        // wheels turn visual: small front wheels
        c.save(); c.translate(cx, cy); c.rotate(deg(ca))
        fill.color = col(0xFF0E0E10)
        val steerDeg = steer * 28f
        for (sy in floatArrayOf(-0.95f, 0.95f)) {
            c.save(); c.translate(1.4f, sy); c.rotate(steerDeg)
            c.drawRoundRect(-0.28f, -0.1f, 0.28f, 0.1f, 0.06f, 0.06f, fill)
            c.restore()
        }
        if (braking) {
            for (sy in floatArrayOf(-0.62f, 0.62f)) { c.save(); c.translate(-2.2f, sy); c.drawCircle(0f, 0f, 1.3f, redGlow); c.restore() }
        }
        if (gearR && abs(cv) > 0.05f || (gearR && pGas)) {
            for (sy in floatArrayOf(-0.62f, 0.62f)) { c.save(); c.translate(-2.2f, sy); c.drawCircle(0f, 0f, 1.1f, whiteGlow); c.restore() }
        }
        c.restore()

        // guidance arrow
        val dxs = sl.x - cx; val dys = sl.y - cy
        if (screen == Screen.PLAY && hypot(dxs, dys) > 6f) {
            val an = atan2(dys, dxs)
            fill.color = withA(col(0xFF2ECC71), (130 + 80 * sin(anim * 5f)).toInt())
            tri(c, cx + cos(an) * 3.8f, cy + sin(an) * 3.8f, 0.55f, deg(an), fill)
        }

        // particles
        for (p in parts) {
            val f = (p.life / p.max).coerceIn(0f, 1f)
            when (p.kind) {
                0 -> { fill.color = withA(p.color, (255 * f).toInt()); c.drawCircle(p.x, p.y, p.size, fill) }
                1 -> { fill.color = withA(p.color, (140 * f).toInt()); c.drawCircle(p.x, p.y, p.size * (1f + (1f - f) * 2.5f), fill) }
                else -> { fill.color = withA(p.color, (255 * f).toInt()); rbox(c, p.x, p.y, p.size * 1.6f, p.size, p.life * 6f, 0.03f, fill) }
            }
        }
        c.restore()
    }

    private fun drawObs(c: Canvas, o: Obs) {
        when (o.kind) {
            Kind.WALL -> {
                if (o.color == 1) {
                    rbox(c, o.cx, o.cy, o.w, o.h, o.a, 0.05f, stripePaint)
                } else {
                    fill.color = col(0xFF7F868E); rbox(c, o.cx, o.cy, o.w, o.h, o.a, 0.12f, fill)
                    fill.color = col(0xFFB6BCC4); rbox(c, o.cx, o.cy, o.w - 0.12f, o.h - 0.24f, o.a, 0.1f, fill)
                    fill.color = col(0x55FFFFFF); rbox(c, o.cx, o.cy - o.h * 0.18f, o.w - 0.3f, o.h * 0.2f, o.a, 0.05f, fill)
                }
            }
            Kind.CAR -> drawBmp(c, carBmps[o.color % carBmps.size], o.cx, o.cy, o.a, 1f / 40f)
            Kind.CONE -> {
                fill.color = col(0xFFE65100); rbox(c, o.cx, o.cy, 0.62f, 0.62f, 0f, 0.1f, fill)
                fill.color = col(0xFFFF7A00); c.drawCircle(o.cx, o.cy, 0.27f, fill)
                fill.color = Color.WHITE; c.drawCircle(o.cx, o.cy, 0.19f, fill)
                fill.color = col(0xFFFF7A00); c.drawCircle(o.cx, o.cy, 0.1f, fill)
            }
            Kind.BARREL -> {
                fill.color = if (o.color == 1) col(0xFF1E6FD9) else col(0xFFD32F2F)
                c.drawCircle(o.cx, o.cy, 0.46f, fill)
                stroke.color = col(0x66FFFFFF); stroke.strokeWidth = 0.05f
                c.drawCircle(o.cx, o.cy, 0.34f, stroke); c.drawCircle(o.cx, o.cy, 0.2f, stroke)
                fill.color = col(0x44FFFFFF); c.drawCircle(o.cx - 0.14f, o.cy - 0.14f, 0.14f, fill)
            }
            Kind.TREE -> {
                fill.color = col(0xFF6D4C41); rbox(c, o.cx, o.cy, o.w, o.h, 0f, 0.2f, fill)
                fill.color = col(0xFF5D4037); rbox(c, o.cx, o.cy, o.w - 0.2f, o.h - 0.2f, 0f, 0.15f, fill)
                c.save(); c.translate(o.cx, o.cy); c.drawCircle(0f, 0f, 1.0f, treePaint)
                fill.color = col(0x3300FF00); c.drawCircle(-0.35f, 0.3f, 0.4f, fill); c.drawCircle(0.4f, -0.2f, 0.35f, fill)
                c.restore()
            }
        }
    }

    private fun drawBtn(c: Canvas, b: Circ, pressed: Boolean, tint: Int) {
        fill.color = if (pressed) withA(tint, 210) else col(0x77000000)
        c.drawCircle(b.x, b.y, b.r, fill)
        stroke.color = withA(Color.WHITE, if (pressed) 255 else 150); stroke.strokeWidth = u * 0.5f
        c.drawCircle(b.x, b.y, b.r - u * 0.3f, stroke)
    }

    private fun drawHud(c: Canvas) {
        // steering
        drawBtn(c, bL, pL, col(0xFF42A5F5)); tri(c, bL.x, bL.y, bL.r * 0.42f, 180f, icon)
        drawBtn(c, bR, pR, col(0xFF42A5F5)); tri(c, bR.x, bR.y, bR.r * 0.42f, 0f, icon)
        // pedals
        drawBtn(c, bGas, pGas, col(0xFF2ECC71)); tri(c, bGas.x, bGas.y - bGas.r * 0.15f, bGas.r * 0.4f, -90f, icon)
        text(c, "بنزين", bGas.x, bGas.y + bGas.r * 0.62f, 3f * u, Color.WHITE)
        drawBtn(c, bBrk, pBrk, col(0xFFEF5350))
        fill.color = Color.WHITE; c.drawRoundRect(bBrk.x - bBrk.r * 0.3f, bBrk.y - bBrk.r * 0.5f, bBrk.x + bBrk.r * 0.3f, bBrk.y + bBrk.r * 0.05f, u * 0.6f, u * 0.6f, fill)
        text(c, "فرامل", bBrk.x, bBrk.y + bBrk.r * 0.62f, 2.8f * u, Color.WHITE)
        // gear
        fill.color = if (gearR) col(0xDDE53935) else col(0xDD2E7D32); c.drawCircle(bGear.x, bGear.y, bGear.r, fill)
        stroke.color = Color.WHITE; stroke.strokeWidth = u * 0.4f; c.drawCircle(bGear.x, bGear.y, bGear.r - u * 0.3f, stroke)
        text(c, if (gearR) "R" else "D", bGear.x, bGear.y + 2.8f * u, 8f * u, Color.WHITE)
        // pause / restart
        fill.color = col(0x99000000); c.drawCircle(bPause.x, bPause.y, bPause.r, fill); c.drawCircle(bRestart.x, bRestart.y, bRestart.r, fill)
        fill.color = Color.WHITE
        c.drawRect(bPause.x - 1.8f * u, bPause.y - 2.4f * u, bPause.x - 0.6f * u, bPause.y + 2.4f * u, fill)
        c.drawRect(bPause.x + 0.6f * u, bPause.y - 2.4f * u, bPause.x + 1.8f * u, bPause.y + 2.4f * u, fill)
        stroke.color = Color.WHITE; stroke.strokeWidth = u * 0.6f
        c.drawArc(bRestart.x - 2.5f * u, bRestart.y - 2.5f * u, bRestart.x + 2.5f * u, bRestart.y + 2.5f * u, 40f, 280f, false, stroke)
        tri(c, bRestart.x + 2.3f * u, bRestart.y - 0.6f * u, 1.3f * u, 60f, icon)
        // title & stats
        text(c, "المرحلة ${lvlIdx + 1}: ${level.name}", W / 2, 8 * u, 4f * u, Color.WHITE)
        text(c, fmt(time), 6 * u, 8 * u, 4.2f * u, col(0xFFFFC107), Paint.Align.LEFT)
        text(c, "اصطدامات: $hits", 6 * u, 15 * u, 3.4f * u, if (hits == 0) col(0xFF9CE59C) else col(0xFFFF8A80), Paint.Align.LEFT)
        text(c, "${(abs(cv) * 3.6f).toInt()} كم/س", W / 2, H - 4 * u, 3.8f * u, col(0xDDFFFFFF))
        if (hintT > 0f && screen == Screen.PLAY) {
            text(c, level.hint, W / 2, 22 * u, 3.5f * u, withA(Color.WHITE, (255 * min(1f, hintT)).toInt()))
        }
        if (parkSt > 0 && screen == Screen.PLAY) {
            val msg = if (parkSt == 2) (if (abs(cv) > 0.3f) "توقف تمامًا" else "ثبّت السيارة...") else "عدّل الوضعية داخل المستطيل"
            text(c, msg, W / 2, H - 20 * u, 4f * u, if (parkSt == 2) col(0xFF69F0AE) else col(0xFFFFE082))
            fill.color = col(0x88000000); c.drawRoundRect(W / 2 - 15 * u, H - 17 * u, W / 2 + 15 * u, H - 14.8f * u, u, u, fill)
            fill.color = col(0xFF2ECC71); c.drawRoundRect(W / 2 - 15 * u, H - 17 * u, W / 2 - 15 * u + 30 * u * (hold / 1.2f).coerceIn(0f, 1f), H - 14.8f * u, u, u, fill)
        }
    }

    private fun drawPanel(c: Canvas, title: String) {
        fill.color = col(0xAA000000); c.drawRect(0f, 0f, W, H, fill)
        val p = dlgPanel()
        fill.color = col(0xF0151D29); c.drawRoundRect(p, 3 * u, 3 * u, fill)
        stroke.color = col(0xFFFFC107); stroke.strokeWidth = u * 0.5f; c.drawRoundRect(p, 3 * u, 3 * u, stroke)
        text(c, title, p.centerX(), p.top + 12 * u, 7 * u, col(0xFFFFC107))
    }

    private fun dlgButton(c: Canvas, i: Int, label: String, color: Int) {
        val r = dlgBtn(i)
        fill.color = color; c.drawRoundRect(r, 2.5f * u, 2.5f * u, fill)
        text(c, label, r.centerX(), r.centerY() + 1.6f * u, 4.5f * u, Color.WHITE)
    }

    private fun drawPause(c: Canvas) {
        drawPanel(c, "إيقاف مؤقت")
        val p = dlgPanel()
        text(c, "Developed by Khader Abo Salha", p.centerX(), p.top + 26 * u, 3.4f * u, col(0xCCFFFFFF))
        text(c, "المرحلة ${lvlIdx + 1}: ${level.name}", p.centerX(), p.top + 36 * u, 3.8f * u, Color.WHITE)
        dlgButton(c, 0, "متابعة", col(0xFF2E7D32)); dlgButton(c, 1, "إعادة", col(0xFFEF6C00)); dlgButton(c, 2, "القائمة", col(0xFF455A64))
        drawSound(c)
    }

    private fun drawWin(c: Canvas) {
        drawPanel(c, "أحسنت! ركنت بنجاح")
        val p = dlgPanel()
        for (k in 0 until 3) {
            fill.color = if (k < stars) col(0xFFFFC107) else col(0x44FFFFFF)
            star(c, p.centerX() + (k - 1) * 14 * u, p.top + 28 * u, 6 * u, fill)
        }
        text(c, "الوقت ${fmt(time)}      اصطدامات: $hits", p.centerX(), p.top + 43 * u, 4f * u, Color.WHITE)
        val last = lvlIdx + 1 >= levels.size
        dlgButton(c, 0, if (last) "القائمة" else "التالي", col(0xFF2E7D32))
        dlgButton(c, 1, "إعادة", col(0xFFEF6C00)); dlgButton(c, 2, "القائمة", col(0xFF455A64))
    }
}
