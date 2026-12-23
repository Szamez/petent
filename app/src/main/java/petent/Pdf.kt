package petent

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream

/** Gotowy dokument: oryginalna strona wzoru, a na niej to, co wpisał użytkownik. */
fun zapiszPdf(d: Dokument, w: Map<String, String>, foto: Bitmap?, obraz: (String) -> Bitmap, wyj: OutputStream) {
    val pdf = PdfDocument()
    try {
        d.strony.forEachIndexed { i, s ->
            val st = pdf.startPage(PdfDocument.PageInfo.Builder(Math.round(s.w), Math.round(s.h), i + 1).create()); val b = obraz(s.plik)
            st.canvas.drawBitmap(b, null, RectF(0f, 0f, s.w, s.h), Paint(Paint.FILTER_BITMAP_FLAG))
            val pioro = Pioro(st.canvas, s.w, s.h, 1f)
            d.pola.filter { it.s == i }.forEach { p ->
                val x = w[p.id].orEmpty()
                if (d.kreskuj && x.isBlank() && p.typ !in setOf("podpis", "urzad", "foto", "ptak", "opcje", "skresl")) pioro.przekresl(p) else pioro.pole(p, x, foto)
            }
            pdf.finishPage(st); b.recycle()
        }
        pdf.writeTo(wyj)
    } finally { pdf.close() }
}

fun plikGotowy(ctx: Context, nazwa: String): File = File(ctx.cacheDir, "gotowe").apply { mkdirs() }.let { File(it, nazwa) }
fun nazwaPliku(d: Dokument, rozsz: String = "pdf") = uprosc(d.nazwa).replace(Regex("[^a-z0-9]+"), "-").trim('-') + ".$rozsz"

fun wyslij(ctx: Context, f: File, typ: String) {
    val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".pliki", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(typ).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = android.content.ClipData.newRawUri("", u) }, t("Wyślij plik")))
}

fun drukuj(ctx: Context, f: File, nazwa: String, strony: Int) {
    val a = object : PrintDocumentAdapter() {
        override fun onLayout(st: PrintAttributes?, n: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, e: Bundle?) =
            cb.onLayoutFinished(PrintDocumentInfo.Builder(nazwa).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(strony).build(), true)
        override fun onWrite(p: Array<out PageRange>?, d: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) = try {
            f.inputStream().use { i -> ParcelFileDescriptor.AutoCloseOutputStream(d).use { i.copyTo(it) } }; cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: java.io.IOException) { cb.onWriteFailed(e.message) }
    }
    (ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(nazwa, a, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
}

fun otworz(ctx: Context, i: Intent) = try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) { Toast.makeText(ctx, t("Brak aplikacji, która to otworzy"), Toast.LENGTH_LONG).show() }
