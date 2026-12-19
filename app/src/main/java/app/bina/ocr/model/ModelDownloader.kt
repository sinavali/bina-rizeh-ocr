package app.bina.ocr.model

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Installs immutable public model artifacts into app-private storage. */
class ModelDownloader(private val context: Context) {
    data class Artifact(val fileName: String)
    data class Model(val id: String, val revision: String, val artifacts: List<Artifact>)

    companion object {
        private const val REPOSITORY = "Reza2kn/Bina-0.4-Microscopy-LiteRT"
        val MICROSCOPY = Model(
            id = "microscopy",
            revision = "89989479f5c0652ae40c7472e730711de2d433f0",
            artifacts = listOf(Artifact("reader.tflite"), Artifact("det_main.tflite"),
                Artifact("det_print.tflite"), Artifact("vocab.json"))
        )
    }

    private fun directory(model: Model) = File(File(context.filesDir, "models"), model.id)

    fun isInstalled(model: Model): Boolean {
        val dir = directory(model)
        return File(dir, ".complete").isFile &&
            model.artifacts.all { File(dir, it.fileName).let { f -> f.isFile && f.length() > 0 } }
    }

    suspend fun download(model: Model, onProgress: (String, Long, Long) -> Unit = { _, _, _ -> }) =
        withContext(Dispatchers.IO) {
            val dir = directory(model)
            if (isInstalled(model)) return@withContext dir
            dir.mkdirs()
            File(dir, ".complete").delete()
            for (artifact in model.artifacts) {
                val target = File(dir, artifact.fileName)
                if (target.isFile && target.length() > 0) continue
                val partial = File(dir, artifact.fileName + ".part")
                val url = URL("https://huggingface.co/$REPOSITORY/resolve/${model.revision}/${artifact.fileName}")
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 60000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "BinaRizehOCR-Android")
                }
                try {
                    connection.connect()
                    check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode} for ${artifact.fileName}" }
                    val total = connection.contentLengthLong
                    connection.inputStream.buffered().use { input ->
                        partial.outputStream().buffered().use { output ->
                            val buffer = ByteArray(65536)
                            var downloaded = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                output.write(buffer, 0, count)
                                downloaded += count
                                onProgress(artifact.fileName, downloaded, total)
                            }
                            output.flush()
                        }
                    }
                    check(partial.length() > 0) { "Empty artifact: ${artifact.fileName}" }
                    check(partial.renameTo(target)) { "Could not install ${artifact.fileName}" }
                } catch (error: Throwable) {
                    partial.delete()
                    throw error
                } finally {
                    connection.disconnect()
                }
            }
            check(model.artifacts.all { File(dir, it.fileName).isFile })
            File(dir, ".complete").writeText(model.revision)
            dir
        }
}
