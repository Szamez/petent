package petent

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

const val ATRAMENT = 0xFF14308F.toInt()

/** Rysuje wpisaną wartość tak samo na ekranie i w PDF. W, H to rozmiar strony na płótnie, pt to jeden punkt drukarski. */
class Pioro(private val c: Canvas, private val W: Float, private val H: Float, private val pt: Float, kolor: Int = ATRAMENT) {
    private val tekst = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = kolor; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }
    private val linia = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = kolor; style = Paint.Style.STROKE; strokeWidth = 1.3f * pt; strokeCap = Paint.Cap.ROUND }

    fun pole(p: Pole, w: String, foto: Bitmap? = null) {
        val r = RectF(p.x * W, p.y * H, (p.x + p.w) * W, (p.y + p.h) * H)
        when {
            p.typ == "foto" -> foto?.let { zdjecie(it, r) }
            w.isBlank() -> Unit
            p.typ == "ptak" -> krzyzyk(r)
            p.typ == "opcje" -> w.split(",").mapNotNull { it.toIntOrNull() }.forEach { i -> p.op.getOrNull(i)?.let { krzyzyk(prost(it)) } }
            p.typ == "skresl" -> p.op.forEachIndexed { i, o -> if (i != w.toIntOrNull()) prost(o).let { c.drawLine(it.left, it.centerY(), it.right, it.centerY(), linia) } }
            p.k.isNotEmpty() -> kratki(p, w, r)
            p.typ == "kwota" -> kwota(p, w, r)
            else -> { r.top = (p.g ?: p.y) * H; p.gx?.let { r.left = it * W }; if (p.kr) r.offset(0f, -2.6f * pt); val s = if (p.typ == "email" || p.male) w else ladnie(p, w).uppercase(); if (p.ln > 1 && naLiniach(s, r, p.ln)) return; dowolny(s, r) }
        }
        if (p.typ == "peselnip" && w.isNotBlank()) p.sk[if (w.length == 10) "pesel" else "nip"]?.let { prost(it) }?.let { c.drawLine(it.left, it.centerY(), it.right, it.centerY(), linia) }
    }

    /** Puste rubryki w drukach, które każą je przekreślić. */
    fun przekresl(p: Pole) = c.drawLine((p.x + .01f) * W, (p.y + p.h * .62f) * H, (p.x + p.w - .01f) * W, (p.y + p.h * .62f) * H, linia)

    private fun prost(o: Prost) = RectF(o.x * W, o.y * H, (o.x + o.w) * W, (o.y + o.h) * H)
    private fun krzyzyk(r: RectF) { val a = minOf(r.width(), r.height()) * .34f; val x = r.centerX(); val y = r.centerY(); c.drawLine(x - a, y - a, x + a, y + a, linia); c.drawLine(x - a, y + a, x + a, y - a, linia) }

    private fun kratki(p: Pole, w: String, r: RectF) {
        val z = znakiDoKratek(p, w); val szer = p.k.minOf { it[1] } * W
        tekst.textSize = minOf(szer * 1.05f, r.height() * (if (p.dol) .5f else .78f), 13f * pt); tekst.textAlign = Paint.Align.CENTER
        val y = if (p.dol) r.bottom - 2.6f * pt else r.centerY() - (tekst.ascent() + tekst.descent()) / 2
        z.take(p.k.size).forEachIndexed { i, ch -> val k = p.k[i]; c.drawText(ch.toString(), (k[0] + k[1] / 2) * W, y, tekst) }
        tekst.textAlign = Paint.Align.LEFT
    }

    private fun kwota(p: Pole, w: String, r: RectF) {
        val zl = w.substringBefore(',').reversed().chunked(3).joinToString(" ").reversed(); val gr = w.substringAfter(',', "").padEnd(2, '0').take(2)
        val gora = (p.g ?: p.y) * H; tekst.textSize = minOf((r.bottom - gora) * .8f, 9.5f * pt)
        val prawo = p.prz?.let { it * W - 1f * pt } ?: (r.right - 11f * pt)
        while (tekst.measureText(zl) > prawo - r.left - 2 * pt && tekst.textSize > 5 * pt) tekst.textSize *= .95f
        val y = p.yb?.let { it * H - .4f * pt } ?: (r.bottom - 3.2f * pt)
        if (p.prz != null) { c.drawText(zl, prawo - tekst.measureText(zl), y, tekst); c.drawText(gr, p.prz * W + 3f * pt, y, tekst) }
        else { val s = if (gr == "00" && !p.male) zl else "$zl,$gr"; c.drawText(s, prawo - tekst.measureText(s), y, tekst) }
    }

    /** Tekst wiersz po wierszu na wykropkowanych liniach. Zwraca false, gdy nawet mały się nie mieści. */
    private fun naLiniach(s: String, r: RectF, ln: Int): Boolean {
        val odstep = r.height() / ln; val m = 2.2f * pt; var roz = minOf(odstep * .82f, 10.5f * pt)
        while (roz > 6f * pt) {
            tekst.textSize = roz; val u = StaticLayout.Builder.obtain(s, 0, s.length, tekst, (r.width() - 2 * m).toInt().coerceAtLeast(1)).setIncludePad(false).build()
            if (u.lineCount <= ln) { for (i in 0 until u.lineCount) c.drawText(s.substring(u.getLineStart(i), u.getLineEnd(i)).trimEnd(), r.left + m, r.top + odstep * (i + 1), tekst); return true }
            roz *= .94f
        }
        return false
    }

    private fun dowolny(s: String, r: RectF) {
        val m = 2.2f * pt; val szer = (r.width() - 2 * m).coerceAtLeast(1f); var roz = minOf(r.height() * .82f, 10.5f * pt).coerceAtLeast(5f * pt)
        fun uklad(z: Float): StaticLayout { tekst.textSize = z; return StaticLayout.Builder.obtain(s, 0, s.length, tekst, szer.toInt().coerceAtLeast(1)).setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL).build() }
        var u = uklad(roz)
        while ((u.height > r.height() + .6f * pt || (0 until u.lineCount).any { u.getLineWidth(it) > szer + 1 }) && roz > 4.5f * pt) { roz *= .94f; u = uklad(roz) }
        c.save(); c.clipRect(r.left, r.top - pt, r.right, r.bottom + pt)
        c.translate(r.left + m, if (u.lineCount > 1 || r.height() > 34 * pt) r.top + if (r.height() > 34 * pt) m else 0f else r.top + (r.height() - u.height) / 2)
        u.draw(c); c.restore()
    }

    private fun zdjecie(b: Bitmap, r: RectF) {
        val s = minOf(r.width() / b.width, r.height() / b.height); val w = b.width * s; val h = b.height * s
        c.drawBitmap(b, Rect(0, 0, b.width, b.height), RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
