package com.ufotest

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var ufoView: UfoTestView
    private lateinit var controls: LinearLayout

    // 对比预设：0 = 满帧（跟随刷新率），其余为固定帧率上限
    private val presets = listOf(
        listOf(0) to "单行 · 满帧",
        listOf(0, 30) to "满帧 vs 30",
        listOf(0, 60, 30) to "满帧 vs 60 vs 30",
        listOf(0, 60, 30, 15) to "满帧 vs 60/30/15"
    )
    private var presetIndex = 1

    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { controls.visibility = View.GONE }
    private val autoHideMs = 5000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        ufoView = findViewById(R.id.ufoView)
        controls = findViewById(R.id.controls)
        val speedLabel = findViewById<TextView>(R.id.speedLabel)
        val speedBar = findViewById<SeekBar>(R.id.speedBar)
        val compareBtn = findViewById<Button>(R.id.compareBtn)

        applyPreset()
        compareBtn.text = "对比模式: ${presets[presetIndex].second}"

        speedBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val dp = 60f + progress * 6f
                ufoView.speedDp = dp
                speedLabel.text = "速度: ${dp.toInt()} dp/s"
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        compareBtn.setOnClickListener {
            presetIndex = (presetIndex + 1) % presets.size
            applyPreset()
            compareBtn.text = "对比模式: ${presets[presetIndex].second}"
        }

        showControlsTemporarily()
    }

    private fun applyPreset() {
        ufoView.caps = presets[presetIndex].first
    }

    /** 显示控制面板，并在 5 秒无操作后自动隐藏。 */
    private fun showControlsTemporarily() {
        if (controls.visibility != View.VISIBLE) controls.visibility = View.VISIBLE
        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.postDelayed(hideRunnable, autoHideMs)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        showControlsTemporarily()
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE ->
                showControlsTemporarily()
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onDestroy() {
        hideHandler.removeCallbacks(hideRunnable)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enterImmersive()
            requestHighestRefreshRate()
        }
    }

    private fun enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    /** 请求屏幕以支持的最高刷新率运行，确保测试反映面板真实上限。 */
    private fun requestHighestRefreshRate() {
        val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay
        val modes = disp?.supportedModes ?: return
        val current = disp.mode ?: return
        val best = modes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        val lp = window.attributes
        lp.preferredDisplayModeId = best.modeId
        window.attributes = lp
    }
}
