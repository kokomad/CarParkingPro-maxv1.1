package com.khader.parking

import kotlin.math.*

fun col(v: Long): Int = v.toInt()
fun withA(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

enum class Kind { WALL, CAR, CONE, BARREL, TREE }

class Obs(
    val kind: Kind, val x: Float, val y: Float, val w: Float, val h: Float, val a: Float = 0f,
    val color: Int = 0, val ax: Float = 0f, val ay: Float = 0f, val spd: Float = 0f, val ph: Float = 0f
) {
    var cx = x
    var cy = y
    val moving: Boolean get() = spd != 0f
    fun update(t: Float) {
        if (spd != 0f) {
            val s = sin(t * spd + ph)
            cx = x + ax * s; cy = y + ay * s
        } else { cx = x; cy = y }
    }
}

class Slot(val x: Float, val y: Float, val w: Float, val h: Float, val a: Float)

class Level(
    val name: String, val hint: String, val w: Float, val h: Float,
    val sx: Float, val sy: Float, val sa: Float, val slot: Slot, val par: Int, val obs: List<Obs>, val theme: Int = 0
)

object Levels {
    private val P = Math.PI.toFloat()
    private val Q = P / 2f

    private class B(val w: Float, val h: Float) {
        val o = ArrayList<Obs>()
        init {
            o.add(Obs(Kind.WALL, w / 2, -0.5f, w + 2f, 1f, 0f, 1))
            o.add(Obs(Kind.WALL, w / 2, h + 0.5f, w + 2f, 1f, 0f, 1))
            o.add(Obs(Kind.WALL, -0.5f, h / 2, 1f, h + 2f, 0f, 1))
            o.add(Obs(Kind.WALL, w + 0.5f, h / 2, 1f, h + 2f, 0f, 1))
        }
        fun wall(x1: Float, y1: Float, x2: Float, y2: Float, t: Float = 0.7f) {
            o.add(Obs(Kind.WALL, (x1 + x2) / 2, (y1 + y2) / 2, hypot(x2 - x1, y2 - y1), t, atan2(y2 - y1, x2 - x1), 0))
        }
        fun car(x: Float, y: Float, a: Float, c: Int) { o.add(Obs(Kind.CAR, x, y, 4.4f, 1.8f, a, c)) }
        fun cone(x: Float, y: Float) { o.add(Obs(Kind.CONE, x, y, 0.55f, 0.55f)) }
        fun barrel(x: Float, y: Float, c: Int = 0) { o.add(Obs(Kind.BARREL, x, y, 0.9f, 0.9f, 0f, c)) }
        fun tree(x: Float, y: Float) { o.add(Obs(Kind.TREE, x, y, 1.6f, 1.6f)) }
        fun mover(x: Float, y: Float, a: Float, c: Int, ax: Float, ay: Float, spd: Float, ph: Float) {
            o.add(Obs(Kind.CAR, x, y, 4.4f, 1.8f, a, c, ax, ay, spd, ph))
        }
        fun bays(y: Float, a: Float, x0: Float, x1: Float, pitch: Float, skip: Float) {
            val n = floor((x1 - x0) / pitch + 0.001f).toInt()
            for (i in 0..n) { val x = x0 + i * pitch; if (abs(x - skip) > 0.05f) car(x, y, a, i * 3 + 1) }
        }
        fun baysV(x: Float, a: Float, y0: Float, y1: Float, pitch: Float, skip: Float) {
            val n = floor((y1 - y0) / pitch + 0.001f).toInt()
            for (i in 0..n) { val y = y0 + i * pitch; if (abs(y - skip) > 0.05f) car(x, y, a, i * 3 + 2) }
        }
    }

    private fun make(
        name: String, hint: String, w: Float, h: Float, sx: Float, sy: Float, sa: Float,
        slot: Slot, par: Int, theme: Int = 0, f: B.() -> Unit
    ): Level {
        val b = B(w, h); b.f()
        return Level(name, hint, w, h, sx, sy, sa, slot, par, b.o, theme)
    }

    val all: List<Level> = listOf(
        make("البداية", "اضغط البنزين وانعطف بالأسهم ثم اركن داخل المستطيل الأخضر", 44f, 26f, 5f, 13f, 0f,
            Slot(35f, 13f, 5.8f, 3.2f, 0f), 30) {
            cone(18f, 9f); cone(18f, 17f); cone(24f, 13f); tree(30f, 4.5f); tree(30f, 21.5f)
        },
        make("الركن العمودي", "ادخل بالسيارة إلى الفراغ بين السيارتين", 46f, 28f, 8f, 19f, 0f,
            Slot(23f, 7f, 5.6f, 2.8f, Q), 40) {
            wall(0f, 3f, 46f, 3f, 0.8f)
            bays(7f, Q, 23f - 12.75f, 23f + 12.75f, 2.55f, 23f)
            bays(25f, -Q, 14f, 44f, 2.55f, -99f)
            cone(15f, 13f); cone(33f, 14f); tree(40f, 17f)
        },
        make("الركن الموازي", "تقدّم قليلًا ثم ارجع للخلف إلى الفراغ بجانب الرصيف", 50f, 24f, 8f, 12f, 0f,
            Slot(25f, 4.4f, 6.2f, 2.7f, 0f), 45) {
            wall(0f, 1.5f, 50f, 1.5f, 1f)
            listOf(9.95f, 14.75f, 19.55f, 30.45f, 35.25f, 40.05f, 44.85f).forEachIndexed { i, x -> car(x, 4.4f, 0f, i * 3 + 1) }
            listOf(12f, 20f, 34f, 42f).forEachIndexed { i, x -> car(x, 19.6f, P, i * 3 + 2) }
        },
        make("سلالم المخاريط", "تعرّج بين المخاريط ثم اركن بين السيارتين", 52f, 30f, 5f, 15f, 0f,
            Slot(44.5f, 15f, 5.6f, 2.8f, 0f), 55) {
            wall(49.2f, 0f, 49.2f, 30f, 0.8f)
            baysV(44.5f, 0f, 15f - 12.75f, 15f + 12.75f, 2.55f, 15f)
            wall(10f, 9.5f, 38f, 9.5f, 0.7f); wall(10f, 20.5f, 38f, 20.5f, 0.7f)
            cone(13f, 15f); cone(19f, 15f); cone(25f, 15f); cone(31f, 15f); cone(37f, 15f)
        },
        make("الكراج", "ادخل الكراج واركن عند الجدار الخلفي", 50f, 30f, 8f, 24f, 0f,
            Slot(44f, 15.5f, 5.6f, 3.0f, 0f), 50) {
            wall(33f, 10.8f, 49.6f, 10.8f, 0.8f); wall(33f, 20.2f, 49.6f, 20.2f, 0.8f)
            wall(49.4f, 10f, 49.4f, 21f, 1f)
            barrel(35.5f, 12.3f, 0); barrel(35.5f, 18.7f, 1); barrel(47.8f, 12f, 1); barrel(47.8f, 19f, 0)
            listOf(8f, 14f, 20f).forEachIndexed { i, x -> car(x, 5f, Q, i * 3 + 1) }
            tree(26f, 14f); cone(20f, 24f)
        },
        make("الركن المائل", "اركن بزاوية داخل الفراغ المائل", 52f, 30f, 6f, 22f, 0f,
            Slot(26f, 9f, 5.6f, 2.8f, 1.0f), 50) {
            wall(0f, 3.3f, 52f, 3.3f, 1f)
            bays(9f, 1.0f, 26f - 6 * 3.03f, 26f + 6 * 3.03f, 3.03f, 26f)
            bays(27.5f, -Q, 10f, 46f, 2.55f, -99f)
            tree(42f, 17f); cone(18f, 18f)
        },
        make("الفراغ الضيق", "فراغ أصغر وعقبات أكثر... تمهّل", 50f, 24f, 7f, 12f, 0f,
            Slot(25f, 4.4f, 5.5f, 2.5f, 0f), 50) {
            wall(0f, 1.5f, 50f, 1.5f, 1f)
            listOf(10.3f, 15.1f, 19.9f, 30.1f, 34.9f, 39.7f, 44.5f).forEachIndexed { i, x -> car(x, 4.4f, 0f, i * 3 + 1) }
            listOf(10f, 18f, 26f, 36f, 44f).forEachIndexed { i, x -> car(x, 19.6f, P, i * 3 + 2) }
            tree(14f, 11f); barrel(28f, 9f, 1); barrel(40f, 12f, 0); tree(20f, 15f)
        },
        make("حركة المرور", "انتبه للسيارات المتحركة واعبر في الوقت المناسب", 56f, 30f, 5f, 24f, 0f,
            Slot(46f, 7f, 5.6f, 2.8f, Q), 60) {
            wall(30f, 3f, 56f, 3f, 0.8f)
            bays(7f, Q, 46f - 10.2f, 46f + 7.65f, 2.55f, 46f)
            mover(20f, 17f, Q, 0, 0f, 7f, 0.9f, 0f)
            mover(31f, 17f, -Q, 4, 0f, 7f, 0.8f, P)
            cone(12f, 20f); cone(12f, 28f); tree(42f, 20f); tree(50f, 22f)
        },
        make("الزقاق الضيق", "اعبر الممر الضيق بحذر دون لمس الجدران", 58f, 30f, 4f, 15.6f, 0f,
            Slot(46f, 21f, 5.6f, 2.8f, Q), 60) {
            wall(10f, 13f, 34f, 13f, 0.8f); wall(10f, 18.2f, 34f, 18.2f, 0.8f)
            barrel(18f, 14.2f, 0); barrel(26f, 17f, 1); barrel(31f, 14.3f, 0)
            wall(34f, 25.4f, 58f, 25.4f, 0.8f)
            bays(21f, Q, 46f - 10.2f, 46f + 10.2f, 2.55f, 46f)
            tree(40f, 8f); tree(52f, 10f)
        },
        make("الموقف المزدحم", "ابحث عن المكان الفارغ بين السيارات المصطفة", 60f, 34f, 4f, 17f, 0f,
            Slot(30f, 7f, 5.6f, 2.8f, Q), 65) {
            wall(0f, 3f, 60f, 3f, 0.8f)
            bays(7f, Q, 30f - 11f * 2.55f, 30f + 11f * 2.55f, 2.55f, 30f)
            bays(27f, -Q, 2.55f, 57f, 2.55f, -99f)
            tree(20f, 12f); tree(42f, 22f); barrel(12f, 21f, 1); barrel(50f, 12f, 0)
            car(36f, 17f, 0f, 5); car(14f, 15f, P, 2)
        },
        make("تحدي المناورة", "مخاريط وسيارات متحركة وفراغ ضيق", 60f, 34f, 4f, 19f, 0f,
            Slot(50f, 7f, 5.6f, 2.55f, Q), 75) {
            wall(30f, 3f, 60f, 3f, 0.8f)
            bays(7f, Q, 50f - 9.6f, 50f + 7.2f, 2.4f, 50f)
            cone(10f, 17f); cone(14f, 22f); cone(18f, 17f); cone(22f, 22f)
            mover(30f, 19f, Q, 2, 0f, 8f, 0.9f, 0f)
            mover(41f, 17f, 0f, 6, 5f, 0f, 0.8f, 1.5f)
            barrel(36f, 28f, 1); barrel(46f, 26f, 0); tree(54f, 20f)
        },
        make("المحترف", "فراغ ضيق وحركة مرور... أثبت مهارتك", 64f, 34f, 4f, 24f, 0f,
            Slot(46f, 4.4f, 5.4f, 2.4f, 0f), 80) {
            wall(0f, 1.4f, 64f, 1.4f, 1f)
            listOf(31.35f, 36.15f, 40.95f, 51.05f, 55.85f, 60.65f).forEachIndexed { i, x -> car(x, 4.4f, 0f, i * 3 + 1) }
            listOf(26f, 31f, 36f, 41f, 46f, 51f, 56f, 61f).forEachIndexed { i, x -> car(x, 14.2f, P, i * 3 + 2) }
            mover(20f, 9.5f, 0f, 3, 10f, 0f, 0.7f, 0f)
            barrel(40f, 9f, 1); barrel(52f, 10f, 0)
            tree(10f, 20f); cone(14f, 28f); cone(30f, 24f); tree(44f, 26f)
        },
        make("الحي القديم", "اركن بين السيارتين وتجنّب المخاريط", 54f, 30f, 5f, 22f, 0f,
            Slot(30f, 7f, 5.6f, 2.8f, Q), 45, 1) {
            wall(0f, 3f, 54f, 3f, 0.8f)
            bays(7f, Q, 19.8f, 40.2f, 2.55f, 30f)
            bays(27.5f, -Q, 6f, 50f, 2.55f, -99f)
            tree(14f, 14f)
            tree(44f, 16f)
            cone(22f, 17f)
            cone(38f, 13f)
        },
        make("الأعمدة", "تعرّج بين الأعمدة ثم اركن في الفراغ", 56f, 30f, 5f, 24f, 0f,
            Slot(48f, 7f, 5.6f, 2.8f, Q), 55) {
            wall(30f, 3f, 56f, 3f, 0.8f)
            bays(7f, Q, 37.8f, 55.65f, 2.55f, 48f)
            wall(14f, 11.3f, 14f, 12.7f, 1.4f)
            wall(14f, 19.3f, 14f, 20.7f, 1.4f)
            wall(24f, 11.3f, 24f, 12.7f, 1.4f)
            wall(24f, 19.3f, 24f, 20.7f, 1.4f)
            wall(34f, 11.3f, 34f, 12.7f, 1.4f)
            wall(34f, 19.3f, 34f, 20.7f, 1.4f)
            barrel(42f, 15f, 1)
            barrel(52f, 18f, 0)
            cone(28f, 26f)
            tree(8f, 10f)
        },
        make("ركن الليل", "الرؤية ضعيفة... شغّل الأضواء واركن بهدوء", 50f, 24f, 6f, 12f, 0f,
            Slot(25f, 4.4f, 5.7f, 2.6f, 0f), 50, 2) {
            wall(0f, 1.5f, 50f, 1.5f, 1f)
            car(10.05f, 4.4f, 0f, 1)
            car(14.85f, 4.4f, 0f, 4)
            car(19.65f, 4.4f, 0f, 7)
            car(30.35f, 4.4f, 0f, 10)
            car(35.15f, 4.4f, 0f, 13)
            car(39.95f, 4.4f, 0f, 16)
            car(44.75f, 4.4f, 0f, 19)
            car(12f, 19.6f, P, 2)
            car(20f, 19.6f, P, 5)
            car(34f, 19.6f, P, 8)
            car(42f, 19.6f, P, 11)
            barrel(28f, 10f, 1)
            barrel(40f, 12f, 0)
            cone(16f, 12f)
            tree(46f, 12f)
        },
        make("الزاوية المائلة", "الرصيف مبلّل... اركن بزاوية بحذر", 54f, 30f, 48f, 20f, P,
            Slot(28f, 9f, 5.6f, 2.8f, 2.14f), 50, 3) {
            wall(0f, 3.3f, 54f, 3.3f, 1f)
            bays(9f, 2.14f, 9.82f, 46.18f, 3.03f, 28f)
            bays(27.5f, -Q, 6f, 50f, 2.55f, -99f)
            tree(10f, 17f)
            cone(36f, 18f)
        },
        make("شارع مزدوج", "اعبر بين السيارات المتحركة", 60f, 34f, 5f, 26f, 0f,
            Slot(50f, 7f, 5.6f, 2.6f, Q), 65) {
            wall(30f, 3f, 60f, 3f, 0.8f)
            bays(7f, Q, 40.4f, 57.2f, 2.4f, 50f)
            mover(20f, 17f, Q, 0, 0f, 7f, 0.9f, 0f)
            mover(31f, 17f, -Q, 4, 0f, 7f, 0.8f, P)
            mover(44f, 14f, 0f, 6, 6f, 0f, 0.7f, 1.5f)
            tree(10f, 12f)
            barrel(24f, 29f, 1)
            cone(10f, 30f)
        },
        make("الدوّار", "دُر حول الجزيرة ثم اركن عند الجدار", 60f, 34f, 5f, 17f, 0f,
            Slot(55f, 17f, 5.6f, 2.8f, 0f), 60, 1) {
            wall(22f, 17f, 38f, 17f, 14f)
            wall(59.2f, 0f, 59.2f, 34f, 0.8f)
            baysV(55f, 0f, 4.25f, 29.75f, 2.55f, 17f)
            mover(46f, 17f, Q, 3, 0f, 12f, 0.6f, 0f)
            cone(46f, 6f)
            cone(46f, 28f)
            tree(10f, 6f)
            tree(10f, 28f)
        },
        make("ممر البراميل", "تعرّج بين البراميل ثم اركن بالأعلى", 58f, 30f, 4f, 15.6f, 0f,
            Slot(46f, 7f, 5.6f, 2.6f, Q), 65, 2) {
            wall(10f, 13f, 34f, 13f, 0.8f)
            wall(10f, 18.2f, 34f, 18.2f, 0.8f)
            barrel(16f, 14.3f, 0)
            barrel(21f, 17f, 1)
            barrel(26f, 14.3f, 0)
            barrel(31f, 17f, 1)
            wall(34f, 3f, 58f, 3f, 0.8f)
            bays(7f, Q, 35.8f, 56.2f, 2.55f, 46f)
            tree(40f, 26f)
            tree(52f, 24f)
            cone(44f, 14f)
            cone(50f, 17f)
            mover(46f, 22f, 0f, 5, 6f, 0f, 0.7f, 0f)
        },
        make("الازدحام الكبير", "موقف مليء بالسيارات... ابحث عن الفراغ", 64f, 34f, 4f, 17f, 0f,
            Slot(40f, 7f, 5.6f, 2.6f, Q), 70, 1) {
            wall(0f, 3f, 64f, 3f, 0.8f)
            bays(7f, Q, 2.5f, 61.5f, 2.5f, 40f)
            bays(27f, -Q, 2.5f, 61.5f, 2.5f, -99f)
            mover(24f, 17f, Q, 3, 0f, 5f, 0.9f, 0f)
            mover(48f, 17f, -Q, 6, 0f, 5f, 0.8f, P)
            barrel(14f, 14f, 1)
            barrel(34f, 20f, 0)
            tree(58f, 17f)
        },
        make("التوازي القاسي", "فراغ ضيق جدًا وسيارة تعبر في الممر", 60f, 24f, 6f, 12f, 0f,
            Slot(30f, 4.4f, 5.4f, 2.5f, 0f), 70, 2) {
            wall(0f, 1.5f, 60f, 1.5f, 1f)
            car(10.55f, 4.4f, 0f, 1)
            car(15.35f, 4.4f, 0f, 4)
            car(20.15f, 4.4f, 0f, 7)
            car(24.95f, 4.4f, 0f, 10)
            car(35.05f, 4.4f, 0f, 13)
            car(39.85f, 4.4f, 0f, 16)
            car(44.65f, 4.4f, 0f, 19)
            car(49.45f, 4.4f, 0f, 22)
            car(54.25f, 4.4f, 0f, 25)
            car(10f, 19.6f, P, 2)
            car(18f, 19.6f, P, 5)
            car(26f, 19.6f, P, 8)
            car(36f, 19.6f, P, 11)
            car(44f, 19.6f, P, 14)
            car(52f, 19.6f, P, 17)
            mover(32f, 12f, 0f, 2, 9f, 0f, 0.7f, 0f)
            barrel(46f, 12f, 1)
            tree(14f, 13f)
        },
        make("المتاهة", "اتبع الممرات المتعرجة حتى تصل إلى الفراغ", 60f, 34f, 4f, 28f, 0f,
            Slot(56.8f, 24f, 5.6f, 2.8f, 0f), 80, 3) {
            wall(10f, 0f, 10f, 22f, 0.8f)
            wall(21f, 12f, 21f, 34f, 0.8f)
            wall(32f, 0f, 32f, 22f, 0.8f)
            wall(43f, 12f, 43f, 34f, 0.8f)
            baysV(56.8f, 0f, 13.8f, 31.65f, 2.55f, 24f)
            cone(15f, 18f)
            cone(26f, 28f)
            cone(37f, 18f)
            barrel(5f, 12f, 1)
            tree(50f, 8f)
        },
        make("سباق الوقت", "مخاريط وسيارات متحركة وفراغ ضيق في الليل", 64f, 34f, 4f, 26f, 0f,
            Slot(52f, 7f, 5.5f, 2.4f, Q), 70, 2) {
            wall(36f, 3f, 64f, 3f, 0.8f)
            bays(7f, Q, 42.4f, 59.2f, 2.4f, 52f)
            cone(12f, 22f)
            cone(18f, 28f)
            cone(24f, 22f)
            cone(30f, 28f)
            mover(36f, 20f, Q, 2, 0f, 8f, 0.9f, 0f)
            mover(44f, 17f, 0f, 6, 6f, 0f, 0.8f, 1.5f)
            barrel(38f, 30f, 1)
            barrel(48f, 28f, 0)
            tree(58f, 24f)
        },
        make("الأسطورة", "أصعب تحدٍّ: بوابة ضيقة وسيارات متحركة وفراغ صغير", 64f, 34f, 4f, 26f, 0f,
            Slot(50f, 7f, 5.4f, 2.35f, Q), 90, 2) {
            wall(26f, 0f, 26f, 14f, 0.8f)
            wall(26f, 19f, 26f, 34f, 0.8f)
            wall(36f, 3f, 64f, 3f, 0.8f)
            bays(7f, Q, 40.4f, 57.2f, 2.4f, 50f)
            cone(10f, 25f)
            cone(15f, 19f)
            cone(20f, 25f)
            mover(34f, 24f, Q, 3, 0f, 8f, 0.9f, 0f)
            mover(44f, 17f, 0f, 6, 6f, 0f, 0.8f, 1.5f)
            barrel(36f, 12f, 1)
            barrel(36f, 30f, 0)
            tree(58f, 22f)
            tree(58f, 28f)
        }
    )
}
