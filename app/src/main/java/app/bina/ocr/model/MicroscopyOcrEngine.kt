package app.bina.ocr.model

import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * On-device Microscopy LiteRT page OCR.
 *
 * The detector component geometry is axis-aligned (rather than the upstream
 * minimum-area rotated rectangle implementation); use this as a first native
 * runtime and keep the distinction visible in release notes until parity tests
 * against the reference pipeline are complete.
 */
class MicroscopyOcrEngine(modelDirectory: File, private val singleDetector: Boolean = false) : AutoCloseable {
    data class Line(val text: String, val confidence: Float, val box: IntArray)
    data class Result(val text: String, val lines: List<Line>, val detector: String)

    private val installationMarker = File(modelDirectory, ".complete").apply {
        require(isFile && readText().endsWith(":validated-v2")) { "Microscopy model has not been validated" }
    }
    private val options = Interpreter.Options().setNumThreads(3)
    private val mainDetector = Interpreter(File(modelDirectory, "det_main.tflite"), options)
    private val printDetector = if (singleDetector) null else Interpreter(File(modelDirectory, "det_print.tflite"), options)
    private val reader = Interpreter(File(modelDirectory, "reader.tflite"), options)
    private val chars: List<String> = run {
        val array = JSONObject(File(modelDirectory, "vocab.json").readText()).getJSONArray("chars")
        List(array.length()) { array.getString(it) }
    }

    init {
        require(chars.size >= 1600) { "Unexpected Microscopy vocabulary size: ${chars.size}" }
        require(reader.signatureKeys.toSet().containsAll(listOf("w256", "w512", "w1024", "w2048", "w4096"))) {
            "Reader signatures are incomplete"
        }
    }

    fun recognize(source: Bitmap): Result {
        val page = preparePage(source)
        try {
            val main = runBranch(mainDetector, page, 0.30f, 1.6f, "main")
            val printed = printDetector?.let { runBranch(it, page, 0.20f, 1.9f, "print") }
            val best = listOfNotNull(main, printed).maxByOrNull { branch ->
                branch.lines.filter { it.confidence >= 0.5f }.sumOf { it.text.length }
            } ?: Branch(emptyList(), "main")
            val accepted = best.lines.filter { it.confidence >= 0.5f && it.text.isNotBlank() }
            return Result(accepted.joinToString("\n") { it.text }, accepted, best.name)
        } finally {
            if (page !== source && !page.isRecycled) page.recycle()
        }
    }

    private data class Branch(val lines: List<Line>, val name: String)
    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        val centerY get() = (top + bottom) / 2
    }

    private fun preparePage(source: Bitmap): Bitmap {
        val scale = min(1f, 1024f / max(source.width, source.height))
        val w = max(32, (source.width * scale).roundToInt() / 32 * 32)
        val h = max(32, (source.height * scale).roundToInt() / 32 * 32)
        val resized = Bitmap.createScaledBitmap(source, w, h, true)
        return resized
    }

    private fun runBranch(interpreter: Interpreter, page: Bitmap, threshold: Float, heightFactor: Float, name: String): Branch {
        interpreter.resizeInput(0, intArrayOf(1, page.height, page.width, 3))
        interpreter.allocateTensors()
        val input = ByteBuffer.allocateDirect(page.width * page.height * 3 * 4).order(ByteOrder.nativeOrder())
        val pixels = IntArray(page.width * page.height)
        page.getPixels(pixels, 0, page.width, 0, 0, page.width, page.height)
        pixels.forEach { color ->
            input.putFloat((Color.red(color) / 127.5f) - 1f)
            input.putFloat((Color.green(color) / 127.5f) - 1f)
            input.putFloat((Color.blue(color) / 127.5f) - 1f)
        }
        input.rewind()
        val outputShape = interpreter.getOutputTensor(0).shape()
        val output = ByteBuffer.allocateDirect(outputShape.fold(1) { a, b -> a * b } * 4).order(ByteOrder.nativeOrder())
        interpreter.run(input, output)
        output.rewind()
        val map = FloatArray(outputShape.fold(1) { a, b -> a * b }) { output.float }
        val mapH = outputShape[1]
        val mapW = outputShape[2]
        val boxes = components(map, mapW, mapH, threshold).mapNotNull { component ->
            if (component.width < 2 || component.height < 1) return@mapNotNull null
            val h = component.height.toFloat() * 2f
            val xPad = (h * 0.3f).roundToInt()
            val yPad = (h * (heightFactor - 1f) / 2f).roundToInt()
            Box(
                (component.left * 2 - xPad).coerceAtLeast(0),
                (component.top * 2 - yPad).coerceAtLeast(0),
                (component.right * 2 + xPad).coerceAtMost(page.width),
                (component.bottom * 2 + yPad).coerceAtMost(page.height)
            )
        }.filter { it.width >= 8 && it.height >= 8 }
        val ordered = orderRightToLeft(boxes)
        val lines = ordered.mapNotNull { box ->
            val crop = Bitmap.createBitmap(page, box.left, box.top, box.width, box.height)
            try { readLine(crop, box) } finally { crop.recycle() }
        }
        return Branch(lines, name)
    }

    private fun components(values: FloatArray, width: Int, height: Int, threshold: Float): List<Box> {
        val visited = BooleanArray(width * height)
        val queue = IntArray(width * height)
        val result = ArrayList<Box>()
        for (start in values.indices) {
            if (visited[start] || values[start] < threshold) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var minX = start % width
            var maxX = minX
            var minY = start / width
            var maxY = minY
            var count = 0
            while (head < tail) {
                val index = queue[head++]
                val x = index % width
                val y = index / width
                count++
                minX = min(minX, x); maxX = max(maxX, x)
                minY = min(minY, y); maxY = max(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until width || ny !in 0 until height) continue
                    val next = ny * width + nx
                    if (!visited[next] && values[next] >= threshold) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }
            if (count >= 4) result += Box(minX, minY, maxX + 1, maxY + 1)
        }
        return result
    }

    private fun orderRightToLeft(boxes: List<Box>): List<Box> {
        if (boxes.isEmpty()) return emptyList()
        val sorted = boxes.sortedBy { it.centerY }
        val rows = ArrayList<MutableList<Box>>()
        for (box in sorted) {
            val row = rows.lastOrNull()
            val medianHeight = row?.map { it.height }?.sorted()?.let { it[it.size / 2] } ?: box.height
            if (row == null || kotlin.math.abs(box.centerY - row.map { it.centerY }.average()) > max(8.0, medianHeight * 0.55)) {
                rows += mutableListOf(box)
            } else row += box
        }
        return rows.flatMap { it.sortedByDescending(Box::right) }
    }

    private fun readLine(crop: Bitmap, box: Box): Line? {
        val scaledWidth = min(4096, max(8, (crop.width * 64f / crop.height).roundToInt()))
        val bucket = listOf(256, 512, 1024, 2048, 4096).first { it >= scaledWidth }
        val scaled = Bitmap.createScaledBitmap(crop, scaledWidth, 64, true)
        val ink = ByteBuffer.allocateDirect(64 * bucket * 4).order(ByteOrder.nativeOrder())
        val row = IntArray(scaledWidth)
        for (y in 0 until 64) {
            scaled.getPixels(row, 0, scaledWidth, 0, y, scaledWidth, 1)
            for (x in 0 until bucket) {
                val value = if (x < scaledWidth) {
                    val c = row[x]
                    (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                } else 0f
                ink.putFloat(1f - value)
            }
        }
        scaled.recycle()
        ink.rewind()
        val signatureKey = "w$bucket"
        val outputName = reader.getSignatureOutputs(signatureKey).singleOrNull() ?: return null
        val outputTensor = reader.getOutputTensorFromSignature(outputName, "w$bucket")
        val output = ByteBuffer.allocateDirect(outputTensor.numBytes()).order(ByteOrder.nativeOrder())
        val inputs = hashMapOf<String, Any>("args_0" to ink, "args_1" to intArrayOf(scaledWidth))
        val outputs = hashMapOf<String, Any>(outputName to output)
        reader.runSignature(inputs, outputs, signatureKey)
        output.rewind()
        val timeSteps = bucket / 4
        var previous = 0
        val decoded = StringBuilder()
        var confidence = 0f
        var confidenceCount = 0
        repeat(timeSteps) {
            var bestIndex = 0
            var bestValue = Float.NEGATIVE_INFINITY
            for (classIndex in 0 until 1625) {
                val value = output.float
                if (value > bestValue) { bestValue = value; bestIndex = classIndex }
            }
            if (bestIndex != 0 && bestIndex != previous) {
                val token = bestIndex - 1
                if (token in chars.indices) decoded.append(chars[token])
                confidence += kotlin.math.exp(bestValue).coerceIn(0f, 1f)
                confidenceCount++
            }
            previous = bestIndex
        }
        val logical = app.bina.ocr.core.PersianText.visualToLogical(decoded.toString())
        val score = if (confidenceCount == 0) 0f else confidence / confidenceCount
        return Line(logical, score, intArrayOf(box.left, box.top, box.right, box.bottom))
    }

    override fun close() {
        mainDetector.close()
        printDetector?.close()
        reader.close()
    }
}
