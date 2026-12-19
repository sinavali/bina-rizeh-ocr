package app.bina.ocr.model

import android.content.Context
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Verifies downloaded LiteRT files are readable and expose the expected tensors. */
object ModelValidator {
    suspend fun validate(context: Context, modelDirectory: File) = withContext(Dispatchers.IO) {
        val readerFile = File(modelDirectory, "reader.tflite")
        val mainDetectorFile = File(modelDirectory, "det_main.tflite")
        val printDetectorFile = File(modelDirectory, "det_print.tflite")
        val vocabularyFile = File(modelDirectory, "vocab.json")
        listOf(readerFile, mainDetectorFile, printDetectorFile, vocabularyFile).forEach {
            check(it.isFile && it.length() > 0) { "Missing model asset: ${it.name}" }
        }

        val options = Interpreter.Options().setNumThreads(2)
        Interpreter(mainDetectorFile, options).use { interpreter ->
            val input = interpreter.getInputTensor(0)
            val output = interpreter.getOutputTensor(0)
            check(input.dataType() == DataType.FLOAT32 && input.shape().size == 4 && input.shape()[3] == 3) {
                "Unexpected main detector input tensor"
            }
            check(output.dataType() == DataType.FLOAT32 && output.shape().size == 4 && output.shape()[3] == 1) {
                "Unexpected main detector output tensor"
            }
        }
        Interpreter(printDetectorFile, options).use { interpreter ->
            val input = interpreter.getInputTensor(0)
            val output = interpreter.getOutputTensor(0)
            check(input.dataType() == DataType.FLOAT32 && input.shape().size == 4 && input.shape()[3] == 3) {
                "Unexpected print detector input tensor"
            }
            check(output.dataType() == DataType.FLOAT32 && output.shape().size == 4 && output.shape()[3] == 1) {
                "Unexpected print detector output tensor"
            }
        }
        Interpreter(readerFile, options).use { interpreter ->
            val signatures = interpreter.signatureKeys
            listOf("w256", "w512", "w1024", "w2048", "w4096").forEach { key ->
                check(key in signatures) { "Reader signature missing: $key" }
                val width = key.removePrefix("w").toInt()
                val inputs = interpreter.getSignatureInputs(key).toSet()
                val outputs = interpreter.getSignatureOutputs(key).toList()
                check(inputs.containsAll(listOf("args_0", "args_1"))) { "Reader inputs missing for $key" }
                check(outputs.size == 1) { "Unexpected reader outputs for $key" }
                val image = interpreter.getInputTensorFromSignature("args_0", key)
                val trueWidth = interpreter.getInputTensorFromSignature("args_1", key)
                val output = interpreter.getOutputTensorFromSignature(outputs.single(), key)
                check(image.dataType() == DataType.FLOAT32 && image.shape().contentEquals(intArrayOf(1, 1, 64, width))) {
                    "Unexpected reader image input for $key"
                }
                check(trueWidth.dataType() == DataType.INT32 && trueWidth.shape().contentEquals(intArrayOf(1))) {
                    "Unexpected reader width input for $key"
                }
                check(output.dataType() == DataType.FLOAT32 && output.shape().contentEquals(intArrayOf(1, width / 4, 1625))) {
                    "Unexpected reader output for $key"
                }
            }
        }
        val vocabulary = JSONObject(vocabularyFile.readText())
        check((vocabulary.optJSONArray("chars")?.length() ?: 0) > 0) {
            "Vocabulary does not contain a chars array"
        }
    }
}
