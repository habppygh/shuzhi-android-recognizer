package com.habppygh.shuzhi.recognizer

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs
import java.io.File
import java.io.FileOutputStream

/**
 * 阶段 2 最小冒烟 Activity：验证 OpenCV 5.1.0 x86_64 加载、117 模板资源加载、
 * 图片解码与共享目录原子写 JSON。后续阶段会替换为完整识别引擎。
 */
class MainActivity : Activity() {
    companion object {
        private const val TAG = "ShuzhiSmoke"
        private const val ACTION_RECOGNIZE = "com.habppygh.shuzhi.recognizer.ACTION_RECOGNIZE"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val started = SystemClock.elapsedRealtime()
        val response = JSONObject()
        val requestId = intent?.getStringExtra("request_id")
            ?: ("smoke-" + System.currentTimeMillis())
        val imagePath = intent?.getStringExtra("image_path")
            ?: "/sdcard/Download/shuzhi/input/smoke.png"
        val outputPath = intent?.getStringExtra("output_path")
            ?: "/sdcard/Download/shuzhi/results/smoke.json"
        val debugMode = intent?.getBooleanExtra("debug_mode", false) ?: false
        response.put("request_id", requestId)
        response.put("debug_mode", debugMode)
        response.put("algorithm_version", "android-smoke-0.1.0")
        response.put("template_version", "digits-117-f03ffb4")

        try {
            val loaded = OpenCVLoader.initLocal()
            if (!loaded) throw IllegalStateException("OpenCVLoader.initLocal() returned false")
            response.put("opencv_loaded", true)
            response.put("opencv_version", Core.getVersionString())
            Log.i(TAG, "OpenCV loaded: " + Core.getVersionString())

            val templateInfo = loadTemplatesFromAssets()
            response.put("template_info", templateInfo)

            val imageFile = File(imagePath)
            if (!imageFile.isFile) throw IllegalStateException("input image not found: $imagePath")
            val bytes = imageFile.readBytes()
            val mb = MatOfByte(*bytes)
            val mat = Imgcodecs.imdecode(mb, Imgcodecs.IMREAD_COLOR)
            try {
                if (mat.empty()) throw IllegalStateException("OpenCV failed to decode image: $imagePath")
                val mean = Core.mean(mat)
                response.put("image_ok", true)
                response.put("image_path", imagePath)
                response.put("image_size", JSONArray().put(mat.cols()).put(mat.rows()))
                response.put("image_channels", mat.channels())
                response.put("image_mean_bgr", JSONArray().put(mean.`val`[0]).put(mean.`val`[1]).put(mean.`val`[2]))
            } finally {
                mat.release()
                mb.release()
            }

            response.put("is_external_storage_manager",
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else false)

            val writeResult = writeJsonAtomically(outputPath, response)
            response.put("output_path", writeResult.first.absolutePath)
            response.put("atomic_rename_ok", writeResult.second)
            response.put("status", "success")
            response.put("error", JSONObject.NULL)
        } catch (t: Throwable) {
            Log.e(TAG, "smoke failed", t)
            response.put("status", "error")
            response.put("error", t.javaClass.simpleName + ": " + (t.message ?: ""))
            try {
                val fallback = File(getExternalFilesDir(null), "smoke-result.json")
                writeJsonAtomically(fallback.absolutePath, response)
                response.put("output_path", fallback.absolutePath)
            } catch (_: Throwable) {
            }
        }
        response.put("elapsed_ms", SystemClock.elapsedRealtime() - started)
        try {
            val target = response.optString("output_path", outputPath)
            writeJsonAtomically(target, response)
            Log.i(TAG, "result: " + response.toString())
        } catch (t: Throwable) {
            Log.e(TAG, "final write failed", t)
        }
        finish()
    }

    private fun loadTemplatesFromAssets(): JSONObject {
        val manifestText = assets.open("templates/digits/manifest.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val manifest = JSONObject(manifestText)
        val expected = manifest.getInt("template_count")
        val files = manifest.getJSONArray("files")
        val loadedByClass = sortedMapOf<Int, Int>()
        var loaded = 0
        var bad = 0
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            val digit = f.getInt("digit")
            val path = f.getString("path")
            val m = assets.open(path).use { it.readBytes() }
            val mb = MatOfByte(*m)
            val mat = Imgcodecs.imdecode(mb, Imgcodecs.IMREAD_GRAYSCALE)
            try {
                if (!mat.empty() && mat.cols() == 32 && mat.rows() == 32) {
                    loaded++
                    loadedByClass[digit] = (loadedByClass[digit] ?: 0) + 1
                } else {
                    bad++
                }
            } finally {
                mat.release()
                mb.release()
            }
        }
        val classObj = JSONObject()
        for ((k, v) in loadedByClass) classObj.put(k.toString(), v)
        return JSONObject()
            .put("expected", expected)
            .put("loaded", loaded)
            .put("bad", bad)
            .put("classes", classObj)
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