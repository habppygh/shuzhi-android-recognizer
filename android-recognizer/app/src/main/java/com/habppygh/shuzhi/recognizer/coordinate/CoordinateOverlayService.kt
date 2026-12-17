package com.habppygh.shuzhi.recognizer.coordinate

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import org.json.JSONObject
import java.io.File

/**
 * S5 调试用系统悬浮验证层（TYPE_APPLICATION_OVERLAY）：
 * 直接叠加在当前游戏画面之上显示所有格子中心点和分隔线，不暂停游戏、不向游戏发送点击。
 * 点击屏幕或按返回键仅移除本验证层。
 *
 * 需要用户一次性授予“显示在其他应用上层”（SYSTEM_ALERT_WINDOW）权限。
 */
class CoordinateOverlayService : Service() {
    companion object {
        private const val TAG = "ShuzhiCoordOverlay"
        const val EXTRA_RESPONSE_PATH = "response_path"
    }

    private var overlayView: CoordinateOverlayView? = null
    private var windowManager: WindowManager? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 每次启动只保留一个验证层，先清理旧的。
        removeOverlay()

        val responsePath = intent?.getStringExtra(EXTRA_RESPONSE_PATH)
        if (responsePath.isNullOrEmpty()) {
            toast("S5 overlay: response_path missing")
            stopSelf()
            return START_NOT_STICKY
        }
        val responseFile = File(responsePath)
        if (!responseFile.isFile) {
            toast("S5 overlay: response file not found")
            stopSelf()
            return START_NOT_STICKY
        }
        val coordinates = try {
            JSONObject(responseFile.readText(Charsets.UTF_8)).optJSONObject("coordinates")
        } catch (t: Throwable) {
            Log.e(TAG, "read response failed: $responsePath", t)
            null
        }
        if (coordinates == null || coordinates.optString("status") != "OK") {
            toast("S5 overlay: coordinates not available")
            stopSelf()
            return START_NOT_STICKY
        }

        val view = CoordinateOverlayView(this, coordinates).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            onCloseRequested = {
                Log.i(TAG, "overlay closed by user")
                stopSelf()
            }
            setOnClickListener {
                Log.i(TAG, "overlay closed by tap")
                stopSelf()
            }
        }

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            title = "ShuzhiCoordOverlay"
        }

        return try {
            wm.addView(view, params)
            windowManager = wm
            overlayView = view
            view.requestFocus()
            Log.i(
                TAG,
                "overlay shown: path=$responsePath rows=${coordinates.optInt("rows")} " +
                    "cols=${coordinates.optInt("cols")} cells=${coordinates.optJSONArray("cells")?.length()} " +
                    "type=${params.type}"
            )
            START_NOT_STICKY
        } catch (t: Throwable) {
            Log.e(TAG, "add overlay window failed", t)
            toast("S5 overlay: add window failed (" + t.javaClass.simpleName + ")")
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        overlayView = null
        try {
            windowManager?.removeView(view)
            Log.i(TAG, "overlay removed")
        } catch (t: Throwable) {
            Log.e(TAG, "remove overlay failed", t)
        }
        windowManager = null
    }

    private fun toast(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }
}