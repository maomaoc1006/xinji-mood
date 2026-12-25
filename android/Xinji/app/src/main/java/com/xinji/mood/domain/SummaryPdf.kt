package com.xinji.mood.domain

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

object SummaryPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 44f

    fun write(output: OutputStream, doc: SummaryDoc) {
        val pdf = PdfDocument()
        try {
            render(pdf, doc)
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    private fun render(pdf: PdfDocument, doc: SummaryDoc) {
        val titlePaint = TextPaint().apply { color = Color.rgb(47, 62, 70); textSize = 18f; isAntiAlias = true; isFakeBoldText = true }
        val headPaint = TextPaint().apply { color = Color.rgb(74, 101, 114); textSize = 12.5f; isAntiAlias = true; isFakeBoldText = true }
        val bodyPaint = TextPaint().apply { color = Color.rgb(47, 62, 70); textSize = 10.5f; isAntiAlias = true }
        val footPaint = TextPaint().apply { color = Color.rgb(122, 135, 141); textSize = 9f; isAntiAlias = true }
        val linePaint = Paint().apply { color = Color.rgb(220, 228, 231); strokeWidth = 0.8f }

        val width = PAGE_W - MARGIN * 2
        var pageNo = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
        var canvas: Canvas = page.canvas
        var y = MARGIN

        fun newPage() {
            pdf.finishPage(page)
            pageNo++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            canvas = page.canvas
            y = MARGIN
        }

        fun drawLayout(text: String, paint: TextPaint, spacingAfter: Float = 5f, align: android.text.Layout.Alignment = android.text.Layout.Alignment.ALIGN_NORMAL) {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
                .setAlignment(align)
                .setLineSpacing(0f, 1.3f)
                .build()
            if (y + layout.height > PAGE_H - MARGIN - 16f) newPage()
            canvas.save()
            canvas.translate(MARGIN, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + spacingAfter
        }

        drawLayout("心迹 · 就诊摘要", titlePaint, 10f)
        drawLayout(doc.greeting + "　　" + doc.periodLine, bodyPaint, 8f)
        canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
        y += 12f

        doc.sections.forEach { sec ->
            drawLayout(sec.heading, headPaint, 4f)
            sec.lines.forEach { line -> drawLayout(line, bodyPaint, 4f) }
            y += 8f
        }
        y += 6f
        if (y > PAGE_H - MARGIN - 30f) newPage()
        canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
        y += 8f
        drawLayout(doc.footer, footPaint, 2f)
        drawLayout("第 $pageNo 页 · 由「心迹」生成，仅保存在本机", footPaint, 0f, android.text.Layout.Alignment.ALIGN_OPPOSITE)

        pdf.finishPage(page)
    }
}
