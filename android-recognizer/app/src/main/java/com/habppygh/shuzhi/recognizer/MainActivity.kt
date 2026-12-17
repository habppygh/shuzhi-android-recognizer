package com.habppygh.shuzhi.recognizer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import org.json.JSONObject
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs
import java.io.File
import java.io.FileOutputStream
import com.habppygh.shuzhi.recognizer.solver.SolverIntegration
import com.habppygh.shuzhi.recognizer.coordinate.CoordinateIntegration
import com.habppygh.shuzhi.recognizer.coordinate.CoordinateOverlayService

/**
 * 阶段 3 完整识别 Activity：ACTION_RECOGNIZE 文件 IPC 入口。
 * 输入 extras：request_id / image_path / output_path / debug_mode / solve（可选）
 * S5 可选 extras：coordinates（计算格子中心坐标）/ overlay（显示中心点与分隔线验证层）
 * 输出：原子写 JSON（status / board_size / board_bbox / row_clues / col_clues / warnings / error 等）
 * S4：仅当请求 solve=true 时，额外输出独立的 solver 字段；缺省/false 保持旧行为不变。
 * S5：仅当 coordinates=true 时输出独立 coordinates 字段；overlay=true 仅用于可视化验证，不执行点击。
 */
class MainActivity : Activity() {
    companion object {
        private const val TAG = "ShuzhiRecognizer"
        private const val ALGORITHM_VERSION = "android-0.5.0"
        private const val ACTION_RECOGNIZE = "com.habppygh.shuzhi.recognizer.ACTION_RECOGNIZE"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val started = SystemClock.elapsedRealtime()
        val response = JSONObject()

        // 两种请求方式：1) request_path 指向 JSON 请求文件（Auto.js 6 第一版文件 IPC）；
        // 2) 兼容直接 Intent extras。显式 extras 优先于请求文件字段。
        val requestPath = intent?.getStringExtra("request_path")
        var reqJson: JSONObject? = null
        var requestError: String? = null
        if (!requestPath.isNullOrEmpty()) {
            val rf = File(requestPath)
            if (!rf.isFile) {
                requestError = "request file not found: $requestPath"
            } else {
                try {
                    reqJson = JSONObject(rf.readText(Charsets.UTF_8))
                } catch (t: Throwable) {
                    requestError = "invalid request json: " + (t.message ?: t.javaClass.simpleName)
                }
            }
        }
        fun pickStr(extraKey: String, jsonKey: String, def: String): String {
            val ev = intent?.getStringExtra(extraKey)
            if (!ev.isNullOrEmpty()) return ev
            if (reqJson != null && reqJson!!.has(jsonKey) && !reqJson!!.isNull(jsonKey)) {
                val sv = reqJson!!.optString(jsonKey, "")
                if (sv.isNotEmpty()) return sv
            }
            return def
        }
        val requestId = pickStr("request_id", "request_id", "rec-" + System.currentTimeMillis())
        val imagePath = pickStr("image_path", "image_path", "/sdcard/Download/shuzhi/input/smoke.png")
        val outputPath = pickStr("output_path", "output_path", "/sdcard/Download/shuzhi/results/smoke.json")
        val debugMode = if (intent?.hasExtra("debug_mode") == true) {
            intent.getBooleanExtra("debug_mode", false)
        } else {
            reqJson?.optBoolean("debug_mode", false) ?: false
        }
        val solveRequested = if (intent?.hasExtra("solve") == true) {
            intent.getBooleanExtra("solve", false)
        } else {
            reqJson?.optBoolean("solve", false) ?: false
        }
        val coordinatesRequested = if (intent?.hasExtra("coordinates") == true) {
            intent.getBooleanExtra("coordinates", false)
        } else {
            reqJson?.optBoolean("coordinates", false) ?: false
        }
        val overlayRequested = if (intent?.hasExtra("overlay") == true) {
            intent.getBooleanExtra("overlay", false)
        } else {
            reqJson?.optBoolean("overlay", false) ?: false
        }

        response.put("request_id", requestId)
        response.put("debug_mode", debugMode)
        response.put("algorithm_version", ALGORITHM_VERSION)
        if (!requestPath.isNullOrEmpty()) response.put("request_path", requestPath)

        try {
            if (requestError != null) throw IllegalStateException(requestError)
            val loaded = OpenCVLoader.initLocal()
            if (!loaded) throw IllegalStateException("OpenCVLoader.initLocal() returned false")
            response.put("opencv_loaded", true)
            response.put("opencv_version", Core.getVersionString())
            Log.i(TAG, "OpenCV loaded: " + Core.getVersionString())

            val tplStart = SystemClock.elapsedRealtime()
            val tpl = TemplateLoader.getOrLoad(assets)
            val tplElapsed = SystemClock.elapsedRealtime() - tplStart
            val model = tpl.model
            response.put("template_version", model.templateVersion)
            response.put("template_info", model.info)
            response.put("template_cache_hit", tpl.cacheHit)
            response.put("template_load_ms", tplElapsed)
            response.put("template_decode_ms", if (tpl.cacheHit) 0L else tpl.loadMs)
            response.put("template_load_count", tpl.loadCount)
            Log.i(TAG, "template: cacheHit=${tpl.cacheHit} load=${tplElapsed}ms decode=${if (tpl.cacheHit) 0L else tpl.loadMs}ms count=${tpl.loadCount}")
            if (!model.ok) {
                throw IllegalStateException(
                    "template-load-incomplete: expected=${model.info.optInt("expected")} " +
                        "loaded=${model.info.optInt("loaded")} bad=${model.info.optInt("bad")}"
                )
            }

            val imageFile = File(imagePath)
            if (!imageFile.isFile) throw IllegalStateException("input image not found: $imagePath")
            val bytes = imageFile.readBytes()
            val mb = MatOfByte(*bytes)
            val mat = Imgcodecs.imdecode(mb, Imgcodecs.IMREAD_COLOR)
            try {
                if (mat.empty()) throw IllegalStateException("OpenCV failed to decode image: $imagePath")
                val mean = Core.mean(mat)
                response.put("image_path", imagePath)
                response.put("image_ok", true)
                response.put("image_size", org.json.JSONArray().put(mat.cols()).put(mat.rows()))
                response.put("image_channels", mat.channels())
                response.put("image_mean_bgr", org.json.JSONArray()
                    .put(mean.`val`[0]).put(mean.`val`[1]).put(mean.`val`[2]))
                val engineResult = RecognizerEngine(model).recognize(mat)
                val keys = engineResult.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    response.put(k, engineResult.get(k))
                }
            } finally {
                mat.release()
                mb.release()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "recognize failed", t)
            response.put("status", "error")
            response.put("error", t.javaClass.simpleName + ": " + (t.message ?: ""))
        }

        if (solveRequested) {
            // 求解结果写入独立 solver 字段；识别器的 status/error 保持原样，不被 Solver 覆盖。
            SolverIntegration.attachIfRequested(response, true)
            Log.i(TAG, "solver requested: status=" + response.optJSONObject("solver")?.optString("status"))
        }

        if (coordinatesRequested) {
            // S5：仅在识别成功、Solver 唯一解且独立校验通过时计算坐标；不改变 solver/识别字段。
            CoordinateIntegration.attachIfRequested(response, true)
            val coordinatesJson = response.optJSONObject("coordinates")
            Log.i(TAG, "coordinates requested: status=" + coordinatesJson?.optString("status") +
                " source=" + coordinatesJson?.optString("source") +
                " cells=" + coordinatesJson?.optJSONArray("cells")?.length())
        }

        response.put("is_external_storage_manager",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else false)
        response.put("output_path", outputPath)
        response.put("atomic_rename_ok", true)
        response.put("elapsed_ms", SystemClock.elapsedRealtime() - started)

        var wrote = false
        try {
            val res = writeJsonAtomically(outputPath, response)
            if (!res.second) {
                response.put("atomic_rename_ok", false)
                writeJsonAtomically(outputPath, response)
            }
            wrote = true
            Log.i(TAG, "result written: $outputPath status=${response.optString("status")} elapsed=${response.optLong("elapsed_ms")}ms")
        } catch (t: Throwable) {
            Log.e(TAG, "primary write failed: $outputPath", t)
        }
        if (!wrote) {
            try {
                val fallback = File(getExternalFilesDir(null), "result.json")
                response.put("output_path", fallback.absolutePath)
                response.put("atomic_rename_ok", false)
                writeJsonAtomically(fallback.absolutePath, response)
                Log.i(TAG, "fallback result written: ${fallback.absolutePath}")
            } catch (t: Throwable) {
                Log.e(TAG, "fallback write failed", t)
            }
        }
        // S5：验证用系统悬浮层（仅显示中心点和分隔线，不发送任何点击；不暂停游戏）；点击/返回键可关闭。
        if (overlayRequested && coordinatesRequested && wrote) {
            val coordinatesJson = response.optJSONObject("coordinates")
            if (coordinatesJson?.optString("status") == "OK") {
                val actualPath = response.optString("output_path", outputPath)
                if (Settings.canDrawOverlays(this)) {
                    val overlayIntent = Intent(this, CoordinateOverlayService::class.java)
                    overlayIntent.putExtra(CoordinateOverlayService.EXTRA_RESPONSE_PATH, actualPath)
                    startService(overlayIntent)
                    Log.i(TAG, "coordinate overlay service started: $actualPath")
                } else {
                    Log.w(TAG, "coordinate overlay skipped: SYSTEM_ALERT_WINDOW not granted")
                    Toast.makeText(this, "S5 悬浮层需要“显示在其他应用上层”权限", Toast.LENGTH_LONG).show()
                    try {
                        startActivity(Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (t: Throwable) {
                        Log.e(TAG, "open overlay permission settings failed", t)
                    }
                }
            }
        }
        finish()
    }

    private fun writeJsonAtomically(path: String, obj: JSONObject): Pair<File, Boolean> {
        val target = File(path)
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            if (!parent.mkdirs() && !parent.exists()) throw IllegalStateException("cannot create dir: $parent")
        }
        val tmp = File(target.parentFile, target.name + ".tmp")
        val text = obj.toString(2)
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        if (target.exists()) target.delete()
        val renamed = tmp.renameTo(target)
        if (!renamed) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return Pair(target, renamed)
    }
}