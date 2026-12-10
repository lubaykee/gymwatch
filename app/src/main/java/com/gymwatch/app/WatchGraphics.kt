package com.gymwatch.app

import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.FrameLayout
import kotlin.math.*

fun drawVectorArrow(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, p: Paint, headLen: Double) {
    c.drawLine(x1, y1, x2, y2, p)
    val ang = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
    c.drawLine(x2, y2, (x2 - headLen * cos(ang - 0.55)).toFloat(), (y2 - headLen * sin(ang - 0.55)).toFloat(), p)
    c.drawLine(x2, y2, (x2 - headLen * cos(ang + 0.55)).toFloat(), (y2 - headLen * sin(ang + 0.55)).toFloat(), p)
}

class SquareRingFrame(ctx: Context) : FrameLayout(ctx) {
    private var progress = 1f
    private val fullPath = Path()
    private val segPath = Path()
    private val pathMeasure = PathMeasure()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#2A2A2A"); strokeWidth = ctx.dp(4).toFloat()
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = GymPalette.accent; strokeWidth = ctx.dp(4).toFloat(); strokeCap = Paint.Cap.ROUND
    }

    fun setProgress(p: Float) {
        progress = p.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fullPath.reset()
        val pad = context.dp(3).toFloat()
        val r = context.dp(18).toFloat()
        val wf = w.toFloat()
        val hf = h.toFloat()
        fullPath.moveTo(wf / 2f, pad); fullPath.lineTo(wf - pad - r, pad)
        fullPath.arcTo(RectF(wf - pad - 2 * r, pad, wf - pad, pad + 2 * r), -90f, 90f, false)
        fullPath.lineTo(wf - pad, hf - pad - r)
        fullPath.arcTo(RectF(wf - pad - 2 * r, hf - pad - 2 * r, wf - pad, hf - pad), 0f, 90f, false)
        fullPath.lineTo(pad + r, hf - pad)
        fullPath.arcTo(RectF(pad, hf - pad - 2 * r, pad + 2 * r, hf - pad), 90f, 90f, false)
        fullPath.lineTo(pad, pad + r)
        fullPath.arcTo(RectF(pad, pad, pad + 2 * r, pad + 2 * r), 180f, 90f, false)
        fullPath.lineTo(wf / 2f, pad)
        pathMeasure.setPath(fullPath, false)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        canvas.drawPath(fullPath, trackPaint)
        if (progress > 0f) {
            segPath.reset()
            pathMeasure.getSegment(0f, pathMeasure.length * progress, segPath, true)
            segPath.rLineTo(0f, 0f)
            canvas.drawPath(segPath, activePaint)
        }
    }
}

class MachineIconView(ctx: Context, private val iconId: String) : View(ctx) {
    private val pW = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pY = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = GymPalette.accent; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pYF = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = GymPalette.accent }

    override fun onDraw(canvas: Canvas) {
        val s = min(width, height) / 48f
        pW.strokeWidth = 2.8f * s; pY.strokeWidth = 2.8f * s
        canvas.save(); canvas.translate((width - 48f * s) / 2f, (height - 48f * s) / 2f); canvas.scale(s, s)
        when (iconId) {
            "chest" -> { canvas.drawLine(12f, 14f, 12f, 34f, pW); canvas.drawLine(12f, 34f, 24f, 34f, pW); canvas.drawLine(18f, 34f, 18f, 40f, pW); canvas.drawLine(10f, 40f, 26f, 40f, pW); canvas.drawLine(24f, 14f, 24f, 24f, pY); canvas.drawLine(24f, 24f, 30f, 24f, pY); drawVectorArrow(canvas, 31f, 20f, 40f, 20f, pY, 4.5) }
            "lat" -> { canvas.drawLine(24f, 7f, 24f, 14f, pW); canvas.drawLine(13f, 36f, 35f, 36f, pW); canvas.drawLine(24f, 36f, 24f, 41f, pW); canvas.drawLine(16f, 30f, 32f, 30f, pW); canvas.drawLine(10f, 17f, 16f, 14f, pY); canvas.drawLine(16f, 14f, 32f, 14f, pY); canvas.drawLine(32f, 14f, 38f, 17f, pY); drawVectorArrow(canvas, 24f, 19f, 24f, 27f, pY, 4.5) }
            "pulley" -> { canvas.drawLine(10f, 34f, 22f, 34f, pW); canvas.drawLine(16f, 34f, 16f, 40f, pW); canvas.drawLine(36f, 16f, 36f, 36f, pW); canvas.drawLine(12f, 18f, 14f, 34f, pW); canvas.drawLine(27f, 24f, 36f, 24f, pW); drawVectorArrow(canvas, 25f, 24f, 16f, 24f, pY, 4.5) }
            "verticalrow" -> { canvas.drawLine(15f, 34f, 29f, 34f, pW); canvas.drawLine(22f, 34f, 22f, 40f, pW); canvas.drawLine(31f, 14f, 31f, 34f, pW); canvas.drawLine(23f, 16f, 23f, 26f, pY); drawVectorArrow(canvas, 28f, 22f, 14f, 22f, pY, 4.5) }
            "shoulder" -> { canvas.drawLine(16f, 18f, 16f, 34f, pW); canvas.drawLine(16f, 34f, 32f, 34f, pW); canvas.drawLine(24f, 34f, 24f, 40f, pW); canvas.drawLine(14f, 20f, 20f, 20f, pY); canvas.drawLine(28f, 20f, 34f, 20f, pY); drawVectorArrow(canvas, 24f, 22f, 24f, 10f, pY, 4.5) }
            "delts" -> { canvas.drawLine(24f, 14f, 24f, 36f, pW); canvas.drawLine(16f, 36f, 32f, 36f, pW); canvas.drawLine(19f, 20f, 10f, 14f, pY); canvas.drawLine(29f, 20f, 38f, 14f, pY) }
            "pectoral" -> { canvas.drawLine(24f, 12f, 24f, 36f, pW); canvas.drawLine(16f, 36f, 32f, 36f, pW); canvas.drawLine(10f, 16f, 10f, 26f, pY); canvas.drawLine(38f, 16f, 38f, 26f, pY); drawVectorArrow(canvas, 13f, 21f, 20f, 21f, pY, 4.0); drawVectorArrow(canvas, 35f, 21f, 28f, 21f, pY, 4.0) }
            "armcurl" -> { canvas.drawLine(12f, 36f, 34f, 36f, pW); canvas.drawLine(18f, 36f, 26f, 20f, pW); canvas.drawCircle(26f, 24f, 3f, pYF); drawVectorArrow(canvas, 34f, 30f, 23f, 14f, pY, 4.5) }
            "armext" -> { canvas.drawLine(14f, 14f, 14f, 34f, pW); canvas.drawLine(14f, 34f, 28f, 34f, pW); canvas.drawLine(20f, 34f, 20f, 40f, pW); canvas.drawCircle(24f, 20f, 2.5f, pYF); drawVectorArrow(canvas, 24f, 20f, 34f, 28f, pY, 4.5) }
            "legpress" -> { canvas.drawLine(9f, 22f, 16f, 35f, pW); canvas.drawLine(16f, 35f, 25f, 35f, pW); canvas.drawLine(10f, 40f, 38f, 40f, pW); canvas.drawLine(34f, 11f, 40f, 23f, pY); drawVectorArrow(canvas, 22f, 28f, 31f, 19f, pY, 4.5) }
            "legext" -> { canvas.drawLine(12f, 16f, 14f, 30f, pW); canvas.drawLine(14f, 30f, 28f, 30f, pW); canvas.drawLine(16f, 30f, 16f, 40f, pW); canvas.drawLine(28f, 30f, 33f, 38f, pW); canvas.drawCircle(28f, 30f, 2.8f, pYF); drawVectorArrow(canvas, 33f, 34f, 38f, 20f, pY, 4.5) }
            "legcurl" -> { canvas.drawLine(10f, 26f, 32f, 26f, pW); canvas.drawLine(14f, 26f, 14f, 38f, pW); canvas.drawLine(28f, 26f, 28f, 38f, pW); canvas.drawCircle(30f, 26f, 2.8f, pYF); drawVectorArrow(canvas, 38f, 28f, 28f, 39f, pY, 4.5) }
            "abductor" -> { canvas.drawLine(15f, 33f, 33f, 33f, pW); canvas.drawLine(24f, 33f, 24f, 40f, pW); canvas.drawLine(18f, 40f, 30f, 40f, pW); canvas.drawLine(19f, 16f, 21f, 28f, pW); canvas.drawLine(29f, 16f, 27f, 28f, pW); drawVectorArrow(canvas, 16f, 21f, 9f, 21f, pY, 4.0); drawVectorArrow(canvas, 32f, 21f, 39f, 21f, pY, 4.0) }
            "adductor" -> { canvas.drawLine(15f, 33f, 33f, 33f, pW); canvas.drawLine(24f, 33f, 24f, 40f, pW); canvas.drawLine(18f, 40f, 30f, 40f, pW); canvas.drawLine(11f, 16f, 16f, 28f, pW); canvas.drawLine(37f, 16f, 32f, 28f, pW); drawVectorArrow(canvas, 14f, 21f, 21f, 21f, pY, 4.0); drawVectorArrow(canvas, 34f, 21f, 27f, 21f, pY, 4.0) }
            "glute" -> { canvas.drawLine(12f, 22f, 26f, 22f, pW); canvas.drawLine(26f, 22f, 20f, 38f, pW); canvas.drawLine(14f, 22f, 10f, 38f, pW); canvas.drawLine(26f, 24f, 38f, 18f, pY); drawVectorArrow(canvas, 31f, 29f, 40f, 22f, pY, 4.5) }
            "abs" -> { canvas.drawLine(12f, 18f, 16f, 34f, pW); canvas.drawLine(16f, 34f, 28f, 34f, pW); canvas.drawLine(18f, 34f, 18f, 40f, pW); canvas.drawLine(18f, 40f, 26f, 40f, pW); canvas.drawRect(25f, 13f, 31f, 22f, pY); drawVectorArrow(canvas, 24f, 15f, 34f, 26f, pY, 4.5) }
            "lowerback" -> { canvas.drawLine(14f, 34f, 30f, 34f, pW); canvas.drawLine(22f, 34f, 22f, 40f, pW); canvas.drawLine(22f, 34f, 28f, 18f, pW); drawVectorArrow(canvas, 26f, 22f, 12f, 16f, pY, 4.5) }
            "bike" -> { canvas.drawCircle(15f, 33f, 7f, pW); canvas.drawCircle(15f, 33f, 2.5f, pYF); canvas.drawLine(15f, 33f, 24f, 22f, pW); canvas.drawLine(24f, 22f, 32f, 34f, pW); canvas.drawLine(32f, 34f, 15f, 33f, pW); canvas.drawLine(32f, 34f, 35f, 16f, pW); canvas.drawLine(35f, 16f, 39f, 16f, pW) }
            "treadmill" -> { canvas.drawLine(8f, 36f, 38f, 30f, pW); canvas.drawLine(35f, 31f, 39f, 14f, pW); canvas.drawLine(39f, 14f, 34f, 14f, pW); canvas.drawCircle(21f, 14f, 3f, pYF); canvas.drawLine(21f, 18f, 19f, 25f, pY); canvas.drawLine(19f, 25f, 25f, 29f, pY); canvas.drawLine(19f, 25f, 14f, 31f, pY) }
            "body_upper" -> { canvas.drawCircle(24f, 10f, 3.5f, pYF); canvas.drawLine(11f, 20f, 17f, 17f, pY); canvas.drawLine(17f, 17f, 31f, 17f, pY); canvas.drawLine(31f, 17f, 37f, 20f, pY); canvas.drawRect(18f, 17f, 30f, 31f, pW); canvas.drawLine(20f, 31f, 20f, 40f, pW); canvas.drawLine(28f, 31f, 28f, 40f, pW) }
            "body_legs" -> { canvas.drawRect(18f, 10f, 30f, 22f, pW); canvas.drawLine(18f, 22f, 14f, 32f, pY); canvas.drawLine(14f, 32f, 18f, 40f, pY); canvas.drawLine(30f, 22f, 34f, 32f, pY); canvas.drawLine(34f, 32f, 30f, 40f, pY) }
            "body_core" -> { canvas.drawCircle(11f, 24f, 3f, pYF); canvas.drawLine(15f, 26f, 38f, 33f, pY); canvas.drawLine(17f, 27f, 17f, 35f, pW); canvas.drawLine(17f, 35f, 21f, 35f, pW); canvas.drawLine(8f, 37f, 40f, 37f, pW) }
        }
        canvas.restore()
    }
}

class PostureDiagramView(ctx: Context, private val iconId: String) : View(ctx) {
    private val pM = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#666666"); strokeWidth = 3f; strokeCap = Paint.Cap.ROUND }
    private val pW = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 3.2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pY = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = GymPalette.accent; strokeWidth = 2.8f; strokeCap = Paint.Cap.ROUND }
    private val pYF = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = GymPalette.accent }
    private val pTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GymPalette.accent; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD }

    override fun onDraw(canvas: Canvas) {
        val s = min(width / 260f, height / 112f)
        canvas.save(); canvas.translate((width - 260f * s) / 2f, (height - 112f * s) / 2f); canvas.scale(s, s)
        when (iconId) {
            "chest", "shoulder", "armext" -> {
                canvas.drawLine(78f, 28f, 78f, 86f, pM); canvas.drawLine(78f, 86f, 126f, 86f, pM)
                canvas.drawCircle(94f, 30f, 8f, pW); canvas.drawLine(92f, 39f, 92f, 74f, pW); canvas.drawLine(92f, 74f, 124f, 76f, pW); canvas.drawLine(124f, 76f, 128f, 96f, pW)
                when (iconId) {
                    "shoulder" -> { canvas.drawLine(94f, 48f, 114f, 36f, pW); canvas.drawCircle(114f, 36f, 4.5f, pYF); drawVectorArrow(canvas, 134f, 46f, 134f, 18f, pY, 6.5); canvas.drawText("SPINTA VERTICALE", 145f, 32f, pTxt) }
                    "armext" -> { canvas.drawLine(96f, 46f, 102f, 64f, pW); canvas.drawLine(102f, 64f, 126f, 54f, pW); canvas.drawCircle(102f, 64f, 4f, pYF); drawVectorArrow(canvas, 134f, 48f, 134f, 76f, pY, 6.5); canvas.drawText("GOMITI AI FIANCHI", 145f, 52f, pTxt) }
                    else -> { canvas.drawLine(94f, 49f, 138f, 49f, pW); canvas.drawCircle(138f, 49f, 4.5f, pYF); drawVectorArrow(canvas, 148f, 49f, 184f, 49f, pY, 6.5); canvas.drawText("MANIGLIE METÀ PETTO", 142f, 34f, pTxt) }
                }
            }
            "lat" -> {
                canvas.drawLine(95f, 88f, 165f, 88f, pM); canvas.drawLine(130f, 88f, 130f, 102f, pM); canvas.drawCircle(130f, 34f, 8f, pW)
                canvas.drawLine(130f, 43f, 135f, 68f, pW); canvas.drawLine(135f, 68f, 112f, 72f, pW); canvas.drawLine(131f, 46f, 106f, 24f, pW); canvas.drawLine(131f, 46f, 156f, 24f, pW)
                canvas.drawLine(86f, 22f, 174f, 22f, pY); canvas.drawCircle(106f, 22f, 4f, pYF); canvas.drawCircle(156f, 22f, 4f, pYF)
                drawVectorArrow(canvas, 130f, 26f, 130f, 42f, pY, 6.5); canvas.drawText("PRESA AMPIA • PETTO ALTO", 16f, 18f, pTxt)
            }
            "pulley", "verticalrow" -> {
                canvas.drawLine(40f, 86f, 135f, 86f, pM); canvas.drawLine(185f, 30f, 185f, 96f, pM); canvas.drawCircle(84f, 30f, 8f, pW)
                canvas.drawLine(84f, 39f, 84f, 76f, pW); canvas.drawLine(84f, 76f, 136f, 76f, pW); canvas.drawLine(136f, 76f, 178f, 64f, pW)
                canvas.drawLine(84f, 48f, 128f, 56f, pW); canvas.drawCircle(128f, 56f, 4.5f, pYF); drawVectorArrow(canvas, 126f, 42f, 92f, 42f, pY, 6.5)
                canvas.drawText("SCHIENA DRITTA • TIRA INDIETRO", 18f, 16f, pTxt)
            }
            "delts", "pectoral", "abductor", "adductor" -> {
                canvas.drawLine(104f, 82f, 156f, 82f, pM); canvas.drawLine(130f, 82f, 130f, 100f, pM); canvas.drawCircle(130f, 22f, 7.5f, pW)
                canvas.drawRect(118f, 34f, 142f, 70f, pW); canvas.drawLine(118f, 42f, 86f, 42f, pW); canvas.drawLine(142f, 42f, 174f, 42f, pW)
                canvas.drawCircle(86f, 42f, 4.5f, pYF); canvas.drawCircle(174f, 42f, 4.5f, pYF)
                if (iconId == "pectoral" || iconId == "adductor") {
                    drawVectorArrow(canvas, 92f, 28f, 120f, 28f, pY, 6.5); drawVectorArrow(canvas, 168f, 28f, 140f, 28f, pY, 6.5); canvas.drawText("CHIUDI AL CENTRO", 82f, 14f, pTxt)
                } else {
                    drawVectorArrow(canvas, 82f, 28f, 54f, 28f, pY, 6.5); drawVectorArrow(canvas, 178f, 28f, 206f, 28f, pY, 6.5); canvas.drawText("APRI IN CONTROLLO", 80f, 14f, pTxt)
                }
            }
            "legpress" -> {
                canvas.drawLine(58f, 56f, 88f, 86f, pM); canvas.drawLine(88f, 86f, 122f, 86f, pM); canvas.drawLine(174f, 26f, 194f, 64f, pM)
                canvas.drawCircle(68f, 40f, 8f, pW); canvas.drawLine(74f, 49f, 94f, 78f, pW); canvas.drawLine(94f, 78f, 134f, 58f, pW); canvas.drawLine(134f, 58f, 178f, 44f, pW)
                canvas.drawCircle(94f, 78f, 4f, pYF); canvas.drawCircle(178f, 44f, 4.5f, pYF); drawVectorArrow(canvas, 142f, 36f, 168f, 24f, pY, 6.5)
                canvas.drawText("NO BLOCCO GINOCCHIA", 128f, 96f, pTxt)
            }
            "legext", "legcurl" -> {
                canvas.drawLine(74f, 28f, 74f, 74f, pM); canvas.drawLine(74f, 74f, 132f, 74f, pM); canvas.drawCircle(90f, 26f, 8f, pW)
                canvas.drawLine(88f, 35f, 88f, 68f, pW); canvas.drawLine(88f, 68f, 136f, 68f, pW); canvas.drawCircle(136f, 68f, 5f, pYF)
                if (iconId == "legext") {
                    canvas.drawLine(136f, 68f, 142f, 96f, pW); drawVectorArrow(canvas, 152f, 90f, 174f, 62f, pY, 6.5); canvas.drawText("GINOCCHIO AL PERNO", 136f, 36f, pTxt)
                } else {
                    canvas.drawLine(136f, 68f, 176f, 68f, pW); drawVectorArrow(canvas, 174f, 78f, 138f, 98f, pY, 6.5); canvas.drawText("TALLONI AI GLUTEI", 138f, 36f, pTxt)
                }
            }
            "armcurl" -> {
                canvas.drawLine(74f, 88f, 142f, 88f, pM); canvas.drawLine(124f, 44f, 142f, 74f, pM); canvas.drawCircle(94f, 30f, 8f, pW)
                canvas.drawLine(94f, 39f, 94f, 76f, pW); canvas.drawLine(94f, 76f, 124f, 78f, pW); canvas.drawLine(98f, 46f, 136f, 58f, pW); canvas.drawLine(136f, 58f, 158f, 44f, pW)
                canvas.drawCircle(136f, 58f, 4.5f, pYF); drawVectorArrow(canvas, 168f, 52f, 144f, 24f, pY, 6.5); canvas.drawText("GOMITI FISSI AL PAD", 142f, 82f, pTxt)
            }
            "glute" -> {
                canvas.drawLine(72f, 48f, 106f, 48f, pM); canvas.drawLine(88f, 48f, 88f, 94f, pM); canvas.drawCircle(114f, 30f, 7.5f, pW)
                canvas.drawLine(110f, 38f, 94f, 62f, pW); canvas.drawLine(94f, 62f, 92f, 94f, pW); canvas.drawLine(94f, 62f, 148f, 58f, pY); canvas.drawCircle(148f, 58f, 4.5f, pYF)
                drawVectorArrow(canvas, 138f, 74f, 168f, 56f, pY, 6.5); canvas.drawText("SPINGI COL TALLONE", 132f, 32f, pTxt)
            }
            "abs", "lowerback" -> {
                canvas.drawLine(84f, 78f, 136f, 78f, pM); canvas.drawLine(108f, 78f, 108f, 96f, pM); canvas.drawCircle(104f, 30f, 8f, pW)
                canvas.drawLine(104f, 39f, 108f, 76f, pW); canvas.drawLine(108f, 76f, 138f, 78f, pW); canvas.drawLine(138f, 78f, 142f, 96f, pW)
                if (iconId == "abs") { drawVectorArrow(canvas, 122f, 24f, 148f, 52f, pY, 6.5); canvas.drawText("ARROTOLA & ESPIRA", 140f, 28f, pTxt) }
                else { drawVectorArrow(canvas, 100f, 28f, 74f, 52f, pY, 6.5); canvas.drawText("ESTENDI FINO A 180°", 136f, 30f, pTxt) }
            }
            "bike", "treadmill" -> {
                canvas.drawLine(50f, 92f, 210f, 92f, pM); canvas.drawCircle(120f, 26f, 7.5f, pW)
                canvas.drawLine(118f, 35f, 114f, 62f, pW); canvas.drawLine(114f, 62f, 128f, 84f, pW); canvas.drawCircle(120f, 66f, 4.5f, pYF)
                drawVectorArrow(canvas, 134f, 26f, 164f, 26f, pY, 6.5)
                canvas.drawText(if (iconId == "bike") "GINOCCHIO ~25°" else "SGUARDO AVANTI 1-2%", 142f, 54f, pTxt)
            }
            "body_upper", "body_core" -> {
                canvas.drawLine(36f, 88f, 224f, 88f, pM); canvas.drawCircle(78f, 48f, 7f, pW); canvas.drawLine(86f, 52f, 194f, 74f, pW)
                canvas.drawLine(90f, 54f, 90f, 86f, pW); canvas.drawCircle(90f, 86f, 4.5f, pYF); canvas.drawLine(76f, 40f, 198f, 62f, pY)
                canvas.drawText("LINEA RETTA TESTA-TALLONI", 82f, 28f, pTxt)
            }
            else -> {
                canvas.drawLine(50f, 92f, 210f, 92f, pM); canvas.drawCircle(118f, 24f, 7.5f, pW)
                canvas.drawLine(114f, 32f, 96f, 62f, pW); canvas.drawLine(96f, 62f, 134f, 64f, pW); canvas.drawLine(134f, 64f, 126f, 90f, pW)
                canvas.drawCircle(96f, 62f, 4f, pYF); canvas.drawCircle(134f, 64f, 4f, pYF)
                drawVectorArrow(canvas, 164f, 40f, 164f, 78f, pY, 6.5); canvas.drawText("FIANCHI INDIETRO", 14f, 44f, pTxt)
            }
        }
        canvas.restore()
    }
}
