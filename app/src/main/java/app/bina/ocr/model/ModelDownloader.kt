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
            artifacts = listOf(
                Artifact("reader.tflite"),
                Artifact("det_main.tflite"),
                Artifact("det_print.tflite"),
                Artifact("vocab.json")
            )
        )
    }

    private fun directory(model: Model) = File(File(context.filesDir, "models"), model.id)

    fun isInstalled(model: Model): Boolean {
        val dir = directory(model)
        val marker = File(dir, ".complete")
        return marker.isFile && marker.readText() == "${model.revision}:validated-v2" &&
            model.artifacts.all { artifact ->
                File(dir, artifact.fileName).let { it.isFile && it.length() > 0 }
            }
    }

    suspend fun download(
        model: Model,
        onProgress: (fileName: String, downloaded: Long, total: Long) -> Unit = { _, _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val dir = directory(model)
        if (isInstalled(model)) return@withContext dir
        check(model.id.matches(Regex("[a-z0-9-]+"))) { "Invalid model ID" }
        dir.mkdirs()

        // Without a complete marker, previous files may be truncated. Start clean
        // instead of silently treating a partial artifact as a valid cached model.
        File(dir, ".complete").delete()
        model.artifacts.forEach { artifact ->
            File(dir, artifact.fileName).delete()
            File(dir, artifact.fileName + ".part").delete()
        }

        for (artifact in model.artifacts) {
            val target = File(dir, artifact.fileName)
            val partial = File(dir, artifact.fileName + ".part")
            val url = URL("https://huggingface.co/$REPOSITORY/resolve/${model.revision}/${artifact.fileName}")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 90_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "BinaRizehOCR-Android")
            }
            try {
                connection.connect()
                check(connection.responseCode in 200..299) {
                    "HTTP ${connection.responseCode} downloading ${artifact.fileName}"
                }
                val expectedLength = connection.contentLengthLong
                var downloaded = 0L
                connection.inputStream.buffered().use { input ->
                    partial.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            output.write(buffer, 0, count)
                            downloaded += count
                            onProgress(artifact.fileName, downloaded, expectedLength)
                        }
                        output.flush()
                    }
                }
                check(downloaded > 0L) { "Empty model artifact: ${artifact.fileName}" }
                check(expectedLength <= 0L || downloaded == expectedLength) {
                    "Incomplete download for ${artifact.fileName}: received $downloaded of $expectedLength bytes"
                }
                check(partial.renameTo(target)) { "Could not install ${artifact.fileName}" }
            } catch (error: Throwable) {
                partial.delete()
                target.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }

        check(model.artifacts.all { File(dir, it.fileName).let { file -> file.isFile && file.length() > 0 } }) {
            "Model installation is incomplete"
        }
        // Validate every LiteRT file before marking the model as installed.
        ModelValidator.validate(context, dir)
        val marker = File(dir, ".complete")
        marker.writeText("${model.revision}:validated-v2")
        check(marker.readText() == "${model.revision}:validated-v2") { "Could not verify model installation marker" }
        dir
    }
}
