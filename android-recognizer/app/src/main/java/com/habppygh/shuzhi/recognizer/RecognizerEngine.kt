package com.habppygh.shuzhi.recognizer

import org.json.JSONArray
import org.json.JSONObject
import org.opencv.core.Mat

/** 完整识别编排：动态布局 -> 行列提示板 -> 字块切分/1-NN/advance 分组 -> JSON。 */
class RecognizerEngine(private val model: TemplateModel) {

    fun recognize(img: Mat): JSONObject {
        val w = img.cols()
        val h = img.rows()
        val out = JSONObject()
        out.put("image_size", JSONArray().put(w).put(h))

        val layout = LayoutDetector.detectLayout(img)
        val layoutJson = layout.toJson()
        out.put("layout", layoutJson)
        out.put("layout_ok", layout.ok)
        out.put("board_size", layout.n ?: JSONObject.NULL)
        out.put("board_bbox", layout.board?.toBboxJson() ?: JSONObject.NULL)
        out.put("cell_size", if (layout.cellW != null && layout.cellH != null)
            JSONObject().put("w", layout.cellW).put("h", layout.cellH) else JSONObject.NULL)
        out.put("n_detection", layoutJson.getJSONObject("n_detection"))
        out.put("grid", layout.grid?.toJson() ?: JSONObject.NULL)

        val warnings = ArrayList<String>()
        val errors = ArrayList<String>()
        warnings.addAll(layout.warnings)
        if (!layout.ok) {
            errors.add(layout.error ?: "layout-not-ok")
        }

        val colArr = JSONArray()
        val rowArr = JSONArray()
        val colClues = JSONArray()
        val rowClues = JSONArray()
        val colCluesText = JSONArray()
        val rowCluesText = JSONArray()

        fun process(kind: String, axis: String, plates: List<Box>, arr: JSONArray,
                    clues: JSONArray, cluesText: JSONArray) {
            val tag = if (kind == "row") "R" else "C"
            val expectedN = layout.n
            if (expectedN != null && plates.size != expectedN) {
                val msg = "$tag-plate-count-mismatch: expected=$expectedN actual=${plates.size}"
                warnings.add(msg)
                errors.add(msg)
            }
            for (i in plates.indices) {
                val pr = PlateRecognizer.runPlate(img, plates[i], axis, model)
                arr.put(pr.toJson(i))
                val text = pr.newClues.joinToString(" ")
                cluesText.put(text)
                val vals = JSONArray()
                pr.clueValues().forEach { vals.put(it) }
                clues.put(vals)
                if (pr.glyphs.isEmpty()) {
                    warnings.add("$tag%02d empty-glyph-band".format(i))
                }
                for (c in pr.clues) {
                    if (c.twoDigit && !c.validTwoDigit) {
                        warnings.add("$tag%02d 可疑两位数分组 %s".format(i, c.text))
                    }
                }
            }
        }

        process("col", "y", layout.colPlates, colArr, colClues, colCluesText)
        process("row", "x", layout.rowPlates, rowArr, rowClues, rowCluesText)

        out.put("col_plates", colArr)
        out.put("row_plates", rowArr)
        out.put("col_clues", colClues)
        out.put("row_clues", rowClues)
        out.put("col_clues_text", colCluesText)
        out.put("row_clues_text", rowCluesText)

        val wa = JSONArray()
        warnings.forEach { wa.put(it) }
        out.put("warnings", wa)
        out.put("error", if (errors.isEmpty()) JSONObject.NULL else errors.joinToString("; "))
        out.put("status", when {
            errors.isNotEmpty() -> "error"
            warnings.isNotEmpty() -> "warning"
            else -> "success"
        })
        return out
    }
}