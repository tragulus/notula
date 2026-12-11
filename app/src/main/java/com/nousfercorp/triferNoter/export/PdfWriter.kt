package com.nousfercorp.triferNoter.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.media.ExifInterface
import java.io.File

/** PDF A4 lewat [PdfDocument] bawaan Android: teks dibungkus otomatis, tabel bergaris, foto diperkecil. */
object PdfWriter {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 50f
    private val contentW = (PAGE_W - 2 * MARGIN).toInt()

    fun write(blocks: List<Block>, out: File, footer: String) {
        val doc = PdfDocument()
        val ctx = PageCtx(doc, footer)
        try {
            for (b in blocks) ctx.draw(b)
            ctx.finish()
            out.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    private class PageCtx(val doc: PdfDocument, val footer: String) {
        private var pageNo = 0
        private var page: PdfDocument.Page? = null
        private var y = MARGIN

        private val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = Color.rgb(17, 17, 17) }
        private val muted = TextPaint(body).apply { color = Color.rgb(120, 120, 120) }
        private val bold = TextPaint(body).apply { typeface = Typeface.DEFAULT_BOLD }
        private val heading = TextPaint(bold).apply { textSize = 13f }
        private val title = TextPaint(bold).apply { textSize = 18f }
        private val small = TextPaint(muted).apply { textSize = 8.5f }
        private val line = Paint().apply { color = Color.rgb(187, 187, 187); strokeWidth = 0.6f; style = Paint.Style.STROKE }
        private val headFill = Paint().apply { color = Color.rgb(242, 242, 242); style = Paint.Style.FILL }

        private val canvas: Canvas get() = (page ?: newPage()).canvas

        private fun newPage(): PdfDocument.Page {
            page?.let { closePage(it) }
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            page = p
            y = MARGIN
            return p
        }

        private fun closePage(p: PdfDocument.Page) {
            p.canvas.drawText("$footer · hal. $pageNo", MARGIN, PAGE_H - 24f, small)
            doc.finishPage(p)
            page = null
        }

        fun finish() {
            if (page == null) newPage()
            page?.let { closePage(it) }
        }

        private fun ensure(h: Float) {
            if (page == null) newPage()
            if (y + h > PAGE_H - MARGIN) newPage()
        }

        private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(10))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.5f, 1f)
                .build()

        /** Gambar teks panjang, boleh terpotong antar halaman per baris. */
        private fun text(text: String, paint: TextPaint, x: Float = MARGIN, width: Int = contentW, after: Float = 4f) {
            val l = layout(text, paint, width)
            var lineIdx = 0
            while (lineIdx < l.lineCount) {
                val lineH = (l.getLineBottom(lineIdx) - l.getLineTop(lineIdx)).toFloat()
                ensure(lineH)
                val c = canvas
                c.save()
                c.translate(x, y - l.getLineTop(lineIdx))
                c.clipRect(0f, l.getLineTop(lineIdx).toFloat(), width.toFloat(), l.getLineBottom(lineIdx).toFloat())
                l.draw(c)
                c.restore()
                y += lineH
                lineIdx++
            }
            y += after
        }

        fun draw(b: Block) {
            when (b) {
                is Block.Title -> text(b.text, title, after = 10f)
                is Block.Heading -> {
                    ensure(40f)
                    y += 10f
                    text(b.text, heading, after = 6f)
                }
                is Block.Paragraph -> text(b.text, if (b.muted) muted else body)
                is Block.Field -> text("${b.label}: ${b.value}", body, after = 2f)
                is Block.Table -> table(b)
                is Block.Image -> image(b)
            }
        }

        private fun table(t: Block.Table) {
            val widths = t.weights.map { (it * contentW).toInt() }
            val pad = 4f
            fun row(cells: List<String>, header: Boolean) {
                val layouts = cells.mapIndexed { i, c -> layout(c, if (header) bold else body, widths[i] - (2 * pad).toInt()) }
                val h = layouts.maxOf { it.height } + 2 * pad
                ensure(h)
                val c = canvas
                var x = MARGIN
                for ((i, l) in layouts.withIndex()) {
                    val w = widths[i].toFloat()
                    if (header) c.drawRect(x, y, x + w, y + h, headFill)
                    c.drawRect(x, y, x + w, y + h, line)
                    c.save()
                    c.translate(x + pad, y + pad)
                    l.draw(c)
                    c.restore()
                    x += w
                }
                y += h
            }
            row(t.headers, header = true)
            t.rows.forEach { row(it, header = false) }
            y += 8f
        }

        private fun image(img: Block.Image) {
            val bmp = decode(img.file, contentW * 2) ?: return
            try {
                val scale = minOf(contentW.toFloat() / bmp.width, 360f / bmp.height)
                val w = bmp.width * scale
                val h = bmp.height * scale
                ensure(h + 24f)
                canvas.drawBitmap(bmp, null, Rect(MARGIN.toInt(), y.toInt(), (MARGIN + w).toInt(), (y + h).toInt()), null)
                y += h + 4f
                text(img.caption, muted, after = 10f)
            } finally {
                bmp.recycle()
            }
        }
    }

    /** Muat foto diperkecil (hemat memori) dan putar sesuai EXIF. */
    fun decode(file: File, maxSide: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val raw = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rotation = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rotation == 0f) raw else {
            val m = android.graphics.Matrix().apply { postRotate(rotation) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
        }
    }.getOrNull()
}
