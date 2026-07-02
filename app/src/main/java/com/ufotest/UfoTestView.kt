package com.ufotest

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import kotlin.math.floor

/**
 * 参考 testufo.com 的显示流畅度测试视图。
 *
 * 每一条“测试带”里，一个 UFO 精灵与竖条纹背景以恒定的“像素/秒”速度水平移动。
 * 因为速度按时间（而非按帧）计算，所以刷新率越高、掉帧越少，画面就越顺滑。
 * 支持把某几条带限制在固定帧率（如 30fps），与满帧带并排对比抖动差异。
 */
class UfoTestView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs), Choreographer.FrameCallback {

    private val density = resources.displayMetrics.density

    /** 移动速度，单位 dp/秒。 */
    var speedDp: Float = 240f

    /** 每条带的帧率上限；0 表示跟随屏幕满帧刷新。 */
    var caps: List<Int> = listOf(0, 30)
        set(value) {
            field = if (value.isEmpty()) listOf(0) else value
            invalidate()
        }

    private var displayRefreshHz: Float = 60f

    private var startNanos: Long = 0L
    private var frameNanos: Long = 0L

    // 用于估算真实渲染帧率的时间戳环形缓冲
    private val frameTimes = LongArray(90)
    private var frameCount = 0
    private var frameIndex = 0
    private var measuredFps: Float = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val ufoPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()

    private val stripeLight = Color.rgb(0xF5, 0xF7, 0xFA)
    private val stripeDark = Color.rgb(0xB8, 0xC2, 0xCC)
    private val headerBg = Color.rgb(0x10, 0x14, 0x18)
    private val accent = Color.rgb(0x3D, 0xDC, 0x84)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        displayRefreshHz = currentRefreshRate()
        startNanos = 0L
        frameCount = 0
        frameIndex = 0
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this)
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (startNanos == 0L) startNanos = frameTimeNanos
        frameNanos = frameTimeNanos

        frameTimes[frameIndex] = frameTimeNanos
        frameIndex = (frameIndex + 1) % frameTimes.size
        if (frameCount < frameTimes.size) frameCount++
        updateMeasuredFps()

        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun updateMeasuredFps() {
        if (frameCount < 2) return
        val newest = (frameIndex - 1 + frameTimes.size) % frameTimes.size
        val oldest = if (frameCount < frameTimes.size) 0
        else frameIndex % frameTimes.size
        val span = frameTimes[newest] - frameTimes[oldest]
        if (span > 0) {
            measuredFps = (frameCount - 1) * 1e9f / span
        }
    }

    private fun currentRefreshRate(): Float {
        val d = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R)
            display else null
        val r = d?.refreshRate ?: 60f
        return if (r > 1f) r else 60f
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val elapsed = if (startNanos == 0L) 0f else (frameNanos - startNanos) / 1e9f
        val speedPx = speedDp * density

        val headerH = 64f * density
        drawHeader(canvas, w, headerH, speedPx)

        val n = caps.size
        val bandTop0 = headerH
        val bandH = (h - headerH) / n
        for (i in 0 until n) {
            val cap = caps[i]
            val top = bandTop0 + i * bandH
            drawBand(canvas, top, bandH, w, cap, elapsed, speedPx)
        }
    }

    private fun drawHeader(canvas: Canvas, w: Float, headerH: Float, speedPx: Float) {
        bgPaint.color = headerBg
        canvas.drawRect(0f, 0f, w, headerH, bgPaint)

        val fps = measuredFps
        val pxPerFrame = if (fps > 0.1f) speedPx / fps else 0f
        val cols = listOf(
            "帧率" to (if (fps > 0.1f) String.format("%.1f fps", fps) else "-- fps"),
            "刷新率" to String.format("%.1f Hz", displayRefreshHz),
            "像素/帧" to String.format("%.1f", pxPerFrame),
            "像素/秒" to String.format("%.0f", speedPx)
        )
        val colW = w / cols.size
        textPaint.textSize = 26f * density
        labelPaint.textSize = 13f * density
        labelPaint.textAlign = Paint.Align.CENTER
        for ((idx, c) in cols.withIndex()) {
            val cx = colW * idx + colW / 2f
            labelPaint.color = Color.rgb(0x9A, 0xA5, 0xB1)
            canvas.drawText(c.first, cx, headerH * 0.36f, labelPaint)
            textPaint.color = accent
            canvas.drawText(c.second, cx, headerH * 0.82f, textPaint)
        }
        labelPaint.textAlign = Paint.Align.LEFT
    }

    private fun drawBand(
        canvas: Canvas,
        top: Float,
        bandH: Float,
        w: Float,
        cap: Int,
        elapsed: Float,
        speedPx: Float
    ) {
        val bottom = top + bandH
        canvas.save()
        canvas.clipRect(0f, top, w, bottom)

        val t = if (cap <= 0) elapsed else floor(elapsed * cap) / cap
        val positionPx = speedPx * t

        // 竖条纹背景（向右滚动）
        val stripeW = 40f * density
        val period = stripeW * 2f
        val shift = positionPx % period
        var x = -period + shift
        var k = 0
        while (x < w) {
            bgPaint.color = if (k % 2 == 0) stripeLight else stripeDark
            canvas.drawRect(x, top, x + stripeW, bottom, bgPaint)
            x += stripeW
            k++
        }

        // 多个 UFO 精灵，等间距铺满整行并整体无缝滚动
        val ufoH = bandH * 0.6f
        val ufoW = ufoH * 1.7f
        val cy = top + bandH / 2f
        val spacing = ufoW * 2.2f
        val offset = positionPx % spacing
        val count = (w / spacing).toInt() + 2
        var i = -1
        while (i <= count) {
            val cx = i * spacing + offset
            drawUfo(canvas, cx, cy, ufoW, ufoH)
            i++
        }

        // 条带标签
        val label = if (cap <= 0) "满帧 (跟随刷新率)" else "限制 ${cap}fps"
        labelPaint.textSize = 15f * density
        val padd = 10f * density
        val tw = labelPaint.measureText(label)
        bgPaint.color = Color.argb(0xAA, 0x10, 0x14, 0x18)
        canvas.drawRect(0f, top, tw + padd * 2, top + 26f * density, bgPaint)
        labelPaint.color = Color.WHITE
        canvas.drawText(label, padd, top + 18f * density, labelPaint)

        // 分隔线
        bgPaint.color = Color.rgb(0x10, 0x14, 0x18)
        canvas.drawRect(0f, bottom - 1f, w, bottom, bgPaint)

        canvas.restore()
    }

    private fun drawUfo(canvas: Canvas, cx: Float, cy: Float, w: Float, h: Float) {
        val bodyW = w
        val bodyH = h * 0.34f
        val bodyCy = cy + h * 0.10f

        // 碟身阴影
        ufoPaint.color = Color.rgb(0x6B, 0x74, 0x7D)
        oval.set(cx - bodyW / 2f, bodyCy - bodyH / 2f + bodyH * 0.25f, cx + bodyW / 2f, bodyCy + bodyH / 2f + bodyH * 0.25f)
        canvas.drawOval(oval, ufoPaint)

        // 碟身
        ufoPaint.color = Color.rgb(0xC7, 0xCC, 0xD1)
        oval.set(cx - bodyW / 2f, bodyCy - bodyH / 2f, cx + bodyW / 2f, bodyCy + bodyH / 2f)
        canvas.drawOval(oval, ufoPaint)

        // 舱盖玻璃
        val domeW = w * 0.5f
        val domeH = h * 0.55f
        val domeCy = bodyCy - bodyH * 0.15f
        ufoPaint.color = Color.rgb(0x8A, 0xB4, 0xF8)
        oval.set(cx - domeW / 2f, domeCy - domeH, cx + domeW / 2f, domeCy + domeH * 0.15f)
        canvas.drawOval(oval, ufoPaint)

        // 外星人头
        val headR = w * 0.14f
        val headCy = domeCy - domeH * 0.35f
        ufoPaint.color = accent
        canvas.drawCircle(cx, headCy, headR, ufoPaint)
        // 眼睛
        ufoPaint.color = Color.rgb(0x10, 0x14, 0x18)
        canvas.drawCircle(cx - headR * 0.4f, headCy, headR * 0.22f, ufoPaint)
        canvas.drawCircle(cx + headR * 0.4f, headCy, headR * 0.22f, ufoPaint)

        // 碟身彩灯
        val lightY = bodyCy + bodyH * 0.05f
        val lightR = bodyH * 0.16f
        val colors = intArrayOf(
            Color.rgb(0xFF, 0xD5, 0x4F),
            Color.rgb(0xFF, 0x8A, 0x65),
            Color.rgb(0xFF, 0xD5, 0x4F),
            Color.rgb(0x4F, 0xC3, 0xF7),
            Color.rgb(0xFF, 0xD5, 0x4F)
        )
        for (i in colors.indices) {
            val fx = cx + (i - 2) * bodyW * 0.17f
            ufoPaint.color = colors[i]
            canvas.drawCircle(fx, lightY, lightR, ufoPaint)
        }
    }
}
