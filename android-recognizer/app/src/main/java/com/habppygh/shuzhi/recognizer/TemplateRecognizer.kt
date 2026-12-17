package com.habppygh.shuzhi.recognizer

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/** 投影法 runs，对应原 char_bands.runs。 */
object CharBands {
    fun runs(profile: BooleanArray): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var start: Int? = null
        for (i in profile.indices) {
            val v = profile[i]
            if (v && start == null) {
                start = i
            } else if (!v && start != null) {
                out.add(Pair(start, i - 1))
                start = null
            }
        }
        if (start != null) out.add(Pair(start, profile.size - 1))
        return out
    }
}

/** N1_h24_center 归一化，对应原 m3_templates.normalize。 */
object TemplateNormalizer {
    const val CANVAS = 32
    const val TARGET = 24

    fun normalizeN1(mask: Mat, threshold: Int = 128, interp: Int = Imgproc.INTER_LINEAR): Mat {
        val w = mask.cols()
        val h = mask.rows()
        val bytes = MatUtil.bytes(mask)
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (bytes[rowOff + x].toInt() != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return Mat.zeros(CANVAS, CANVAS, CvType.CV_8UC1)

        val cw = maxX - minX + 1
        val ch = maxY - minY + 1
        val crop = ByteArray(cw * ch)
        for (y in 0 until ch) {
            for (x in 0 until cw) {
                if (bytes[(minY + y) * w + (minX + x)].toInt() != 0) crop[y * cw + x] = 255.toByte()
            }
        }
        val s = TARGET.toDouble() / ch.toDouble()
        val nw = maxOf(1, pyRoundInt(cw.toDouble() * s))
        val nh = TARGET

        var src: Mat? = null
        var resized: Mat? = null
        var r: Mat
        try {
            if (nw != cw || nh != ch) {
                src = MatUtil.matFromBytes(cw, ch, 1, crop)
                resized = Mat(nh, nw, CvType.CV_8UC1)
                Imgproc.resize(src, resized, Size(nw.toDouble(), nh.toDouble()), 0.0, 0.0, interp)
                if (interp != Imgproc.INTER_NEAREST) {
                    val rb = MatUtil.bytes(resized)
                    for (i in rb.indices) {
                        val v = rb[i].toInt() and 0xFF
                        rb[i] = if (v >= threshold) 255.toByte() else 0
                    }
                    resized.put(0, 0, rb)
                }
                r = resized
            } else {
                src = MatUtil.matFromBytes(cw, ch, 1, crop)
                r = src
            }

            val rBytes = MatUtil.bytes(r)
            val canvas = ByteArray(CANVAS * CANVAS)
            var x0 = pyRoundInt(CANVAS / 2.0 - nw / 2.0)
            var y0 = pyRoundInt(CANVAS / 2.0 - nh / 2.0)
            x0 = maxOf(0, minOf(CANVAS - nw, x0))
            y0 = maxOf(0, minOf(CANVAS - nh, y0))
            val copyW = minOf(nw, CANVAS - x0)
            val copyH = minOf(nh, CANVAS - y0)
            for (yy in 0 until copyH) {
                val dstOff = (y0 + yy) * CANVAS + x0
                val srcOff = yy * nw
                System.arraycopy(rBytes, srcOff, canvas, dstOff, copyW)
            }
            return MatUtil.matFromBytes(CANVAS, CANVAS, 1, canvas)
        } finally {
            src?.release()
            resized?.release()
        }
    }
}

class Template(val digit: Int, val id: String, val bits: LongArray)

class TemplateModel(
    val templates: List<Template>,
    val templateVersion: String,
    val info: JSONObject,
    val ok: Boolean
) {
    data class Top3(val digit: Int, val hamming: Double, val templateId: String)

    class Match(val pred: Int, val d1: Double, val top3: List<Top3>) {
        fun top3Json(): JSONArray {
            val a = JSONArray()
            top3.forEach { a.put(JSONObject().put("digit", it.digit).put("hamming", it.hamming).put("template_id", it.templateId)) }
            return a
        }
    }

    fun classify(norm: Mat): Match {
        val bytes = MatUtil.bytes(norm)
        val bits = LongArray(16)
        for (i in 0 until 1024) {
            if (bytes[i].toInt() != 0) bits[i / 64] = bits[i / 64] or (1L shl (i % 64))
        }
        val counts = IntArray(templates.size)
        for (ti in templates.indices) {
            val t = templates[ti]
            var c = 0
            for (j in 0 until 16) c += java.lang.Long.bitCount(bits[j] xor t.bits[j])
            counts[ti] = c
        }
        val order = templates.indices.sortedWith(Comparator { a, b ->
            var cmp = counts[a].compareTo(counts[b])
            if (cmp != 0) return@Comparator cmp
            cmp = templates[a].digit.compareTo(templates[b].digit)
            if (cmp != 0) return@Comparator cmp
            a.compareTo(b)
        })
        val top = order.take(3).map { idx ->
            val t = templates[idx]
            Top3(t.digit, pyRound(counts[idx].toDouble() / 1024.0, 6), t.id)
        }
        val best = templates[order[0]]
        val bestD1 = pyRound(counts[order[0]].toDouble() / 1024.0, 6)
        return Match(best.digit, bestD1, top)
    }
}

object TemplateLoader {
    private var cache: TemplateModel? = null
    private var cacheLoadMs: Long = 0
    private var cacheLoads: Int = 0

    data class LoadResult(
        val model: TemplateModel,
        val cacheHit: Boolean,
        val loadMs: Long,
        val loadCount: Int
    )

    /** 进程内缓存：首次调用解码 117 份模板，后续识别直接复用，避免重复解码。 */
    @Synchronized
    fun getOrLoad(assets: AssetManager): LoadResult {
        val cached = cache
        if (cached != null) {
            return LoadResult(cached, true, cacheLoadMs, cacheLoads)
        }
        val t0 = android.os.SystemClock.elapsedRealtime()
        val model = load(assets)
        val dt = android.os.SystemClock.elapsedRealtime() - t0
        cache = model
        cacheLoadMs = dt
        cacheLoads += 1
        return LoadResult(model, false, dt, cacheLoads)
    }

    fun load(assets: AssetManager): TemplateModel {
        val manifestText = assets.open("templates/digits/manifest.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val manifest = JSONObject(manifestText)
        val expected = manifest.optInt("template_count", -1)
        val templateVersion = manifest.optString("template_version", "digits-unknown")
        val files = manifest.getJSONArray("files")
        data class Entry(val digit: Int, val name: String, val path: String)
        val entries = ArrayList<Entry>()
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            entries.add(Entry(f.getInt("digit"), f.getString("name"), f.getString("path")))
        }
        entries.sortWith(compareBy<Entry> { it.digit }.thenBy { it.name })

        val templates = ArrayList<Template>()
        val loadedByClass = sortedMapOf<Int, Int>()
        var bad = 0
        for (e in entries) {
            val mbytes = assets.open(e.path).use { it.readBytes() }
            val mb = MatOfByte(*mbytes)
            val mat = Imgcodecs.imdecode(mb, Imgcodecs.IMREAD_GRAYSCALE)
            try {
                if (!mat.empty() && mat.cols() == 32 && mat.rows() == 32) {
                    val gb = MatUtil.bytes(mat)
                    val bits = LongArray(16)
                    for (i in 0 until 1024) {
                        if ((gb[i].toInt() and 0xFF) > 127) bits[i / 64] = bits[i / 64] or (1L shl (i % 64))
                    }
                    templates.add(Template(e.digit, e.name.removeSuffix("_norm.png"), bits))
                    loadedByClass[e.digit] = (loadedByClass[e.digit] ?: 0) + 1
                } else {
                    bad++
                }
            } finally {
                mat.release()
                mb.release()
            }
        }
        val classes = JSONObject()
        for ((k, v) in loadedByClass) classes.put(k.toString(), v)
        val info = JSONObject()
            .put("expected", expected)
            .put("loaded", templates.size)
            .put("bad", bad)
            .put("classes", classes)
        val ok = expected > 0 && templates.size == expected && bad == 0
        return TemplateModel(templates, templateVersion, info, ok)
    }
}

/** 按字距(advance)分组与单板识别，对应原 tools/run_recognize_v2.py。 */
object PlateRecognizer {
    const val ADV_MERGE_MAX = 16.0

    fun groupByAdvance(starts: List<Int>, advMax: Double = ADV_MERGE_MAX): List<List<Int>> {
        if (starts.isEmpty()) return emptyList()
        val groups = ArrayList<MutableList<Int>>()
        var cur = mutableListOf(0)
        for (j in 1 until starts.size) {
            if ((starts[j] - starts[j - 1]) <= advMax) {
                cur.add(j)
            } else {
                groups.add(cur)
                cur = mutableListOf(j)
            }
        }
        groups.add(cur)
        return groups
    }

    class Glyph(
        val s: Int, val e: Int, val w: Int, val h: Int,
        val pred: Int, val d1: Double,
        val bbox: IntArray, val inkPx: Int,
        val normSha256: String, val top3: JSONArray
    ) {
        val start: Int get() = s
        fun toJson(): JSONObject = JSONObject()
            .put("s", s).put("e", e).put("start", s)
            .put("w", w).put("h", h)
            .put("pred", pred).put("d1", d1)
            .put("bbox", JSONArray().put(bbox[0]).put(bbox[1]).put(bbox[2]).put(bbox[3]))
            .put("ink_px", inkPx)
            .put("norm_sha256", normSha256)
            .put("top3", top3)
    }

    class Clue(
        val text: String,
        val glyphIdx: List<Int>,
        val advancesInside: List<Int>,
        val twoDigit: Boolean,
        val validTwoDigit: Boolean,
        val value: Int
    )

    class PlateResult(
        val plate: Box,
        val glyphs: List<Glyph>,
        val advances: List<Int>,
        val edgeGaps: List<Int>,
        val oldClues: List<String>,
        val newClues: List<String>,
        val groups: List<List<Int>>,
        val clues: List<Clue>,
        val residue: Int
    ) {
        fun clueValues(): List<Int> = clues.map { it.value }

        fun toJson(index: Int): JSONObject {
            val ga = JSONArray(); glyphs.forEach { ga.put(it.toJson()) }
            val aa = JSONArray(); advances.forEach { aa.put(it) }
            val eg = JSONArray(); edgeGaps.forEach { eg.put(it) }
            val oc = JSONArray(); oldClues.forEach { oc.put(it) }
            val nc = JSONArray(); newClues.forEach { nc.put(it) }
            val gr = JSONArray(); groups.forEach { g ->
                val x = JSONArray(); g.forEach { x.put(it) }; gr.put(x)
            }
            val ca = JSONArray(); clues.forEach { c ->
                val gi = JSONArray(); c.glyphIdx.forEach { gi.put(it) }
                val ai = JSONArray(); c.advancesInside.forEach { ai.put(it) }
                ca.put(JSONObject()
                    .put("text", c.text)
                    .put("glyph_idx", gi)
                    .put("advances_inside", ai)
                    .put("two_digit", c.twoDigit)
                    .put("valid_two_digit", c.validTwoDigit))
            }
            return JSONObject()
                .put("band_count", glyphs.size)
                .put("glyphs", ga)
                .put("advances", aa)
                .put("edge_gaps", eg)
                .put("old_clues", oc)
                .put("new_clues", nc)
                .put("groups", gr)
                .put("clues", ca)
                .put("residue", residue)
                .put("i", index)
                .put("plate", plate.toJson(false))
        }
    }

    fun runPlate(img: Mat, plate: Box, axis: String, model: TemplateModel): PlateResult {
        val pair = InkMask.cleanPlate(img, plate)
        val clean = pair.first
        val rx0 = pair.second[0]
        val ry0 = pair.second[1]
        val mask = clean.mask
        try {
            val mw = mask.cols()
            val mh = mask.rows()
            if (mw <= 0 || mh <= 0) {
                return PlateResult(plate, emptyList(), emptyList(), emptyList(), emptyList(),
                    emptyList(), emptyList(), emptyList(), clean.residue.size)
            }
            val maskBytes = MatUtil.bytes(mask)
            val profile: BooleanArray
            if (axis == "x") {
                val p = BooleanArray(mw)
                for (y in 0 until mh) {
                    val off = y * mw
                    for (x in 0 until mw) if (maskBytes[off + x].toInt() != 0) p[x] = true
                }
                profile = p
            } else {
                val p = BooleanArray(mh)
                for (y in 0 until mh) {
                    val off = y * mw
                    for (x in 0 until mw) {
                        if (maskBytes[off + x].toInt() != 0) { p[y] = true; break }
                    }
                }
                profile = p
            }
            val bands = CharBands.runs(profile)
            val glyphs = ArrayList<Glyph>()
            for (band in bands) {
                val s = band.first
                val e = band.second
                var minX = Int.MAX_VALUE
                var maxX = -1
                var minY = Int.MAX_VALUE
                var maxY = -1
                if (axis == "x") {
                    for (y in 0 until mh) {
                        val rowOff = y * mw
                        var rowMin = Int.MAX_VALUE
                        var rowMax = -1
                        for (x in s..e) {
                            if (maskBytes[rowOff + x].toInt() != 0) {
                                if (x < rowMin) rowMin = x
                                if (x > rowMax) rowMax = x
                            }
                        }
                        if (rowMax >= 0) {
                            if (rowMin < minX) minX = rowMin
                            if (rowMax > maxX) maxX = rowMax
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                } else {
                    for (y in s..e) {
                        val rowOff = y * mw
                        for (x in 0 until mw) {
                            if (maskBytes[rowOff + x].toInt() != 0) {
                                if (x < minX) minX = x
                                if (x > maxX) maxX = x
                                if (y < minY) minY = y
                                if (y > maxY) maxY = y
                            }
                        }
                    }
                }
                if (maxX < 0 || maxY < 0) continue
                val tw = maxX - minX + 1
                val th = maxY - minY + 1
                val tight = ByteArray(tw * th)
                var ink = 0
                for (yy in 0 until th) {
                    val srcOff = (minY + yy) * mw + minX
                    for (xx in 0 until tw) {
                        if (maskBytes[srcOff + xx].toInt() != 0) {
                            tight[yy * tw + xx] = 1
                            ink++
                        }
                    }
                }
                val tightMat = MatUtil.matFromBytes(tw, th, 1, tight)
                var norm: Mat? = null
                try {
                    norm = TemplateNormalizer.normalizeN1(tightMat)
                    val match = model.classify(norm)
                    val normBytes = MatUtil.bytes(norm)
                    val sha = MatUtil.sha256(normBytes)
                    val bx: Int
                    val by: Int
                    if (axis == "x") {
                        bx = rx0 + s + (minX - s)
                        by = ry0 + minY
                    } else {
                        bx = rx0 + minX
                        by = ry0 + s + (minY - s)
                    }
                    glyphs.add(Glyph(s, e, tw, th, match.pred, match.d1, intArrayOf(bx, by, tw, th),
                        ink, sha, match.top3Json()))
                } finally {
                    norm?.release()
                    tightMat.release()
                }
            }
            val starts = glyphs.map { it.start }
            val groups = groupByAdvance(starts)
            val advs = (1 until starts.size).map { starts[it] - starts[it - 1] }
            val gaps = (1 until glyphs.size).map { glyphs[it].s - glyphs[it - 1].e - 1 }
            val clues = ArrayList<Clue>()
            for (g in groups) {
                val digits = g.map { glyphs[it].pred }
                val text = digits.joinToString("")
                val valInt = text.toIntOrNull() ?: 0
                val multi = g.size > 1 || digits.any { it >= 10 }
                val valid = if (multi) valInt in 10..15 else true
                val advInside = if (g.size > 1) g.drop(1).map { advs[it - 1] } else emptyList()
                clues.add(Clue(text, g, advInside, multi, valid, valInt))
            }
            val oldClues = glyphs.map { it.pred.toString() }
            val newClues = clues.map { it.text }
            return PlateResult(plate, glyphs, advs, gaps, oldClues, newClues, groups, clues, clean.residue.size)
        } finally {
            mask.release()
        }
    }
}