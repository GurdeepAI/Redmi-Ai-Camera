package com.auravex.camera.camera

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AiPhotoAnalysis(
    val scene: String,
    val confidence: Float,
    val labels: List<String>,
    val faceCount: Int,
    val recommendation: String
) {
    fun summary(): String {
        val tags = labels.take(4).joinToString(", ").ifBlank { "No confident scene labels" }
        return "AI scene: $scene (${(confidence * 100).toInt()}%) • Faces: $faceCount • $tags. $recommendation"
    }
}

/** Entirely on-device image understanding. No image bytes are uploaded. */
object AiPhotoAnalyzer {
    fun analyze(context: Context, uri: Uri): AiPhotoAnalysis {
        val image = InputImage.fromFilePath(context, uri)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .build()
        )
        try {
            val labels = Tasks.await(labeler.process(image), 25, TimeUnit.SECONDS)
                .sortedByDescending { it.confidence }
                .filter { it.confidence >= 0.35f }
                .take(8)
            val faces = Tasks.await(detector.process(image), 20, TimeUnit.SECONDS)
            val scene = SceneEnhancementPolicy.choose(labels.map { it.text to it.confidence })
            val top = labels.firstOrNull { it.text.equals(scene.first, ignoreCase = true) }
            return AiPhotoAnalysis(
                scene = scene.first,
                confidence = top?.confidence ?: scene.second,
                labels = labels.map { it.text },
                faceCount = faces.size,
                recommendation = scene.third
            )
        } finally {
            runCatching { labeler.close() }
            runCatching { detector.close() }
        }
    }
}

/** Deterministic, conservative scene-to-processing policy; no generative face changes. */
object SceneEnhancementPolicy {
    fun choose(labels: List<Pair<String, Float>>): Triple<String, Float, String> {
        val ranked = labels.map { it.first.lowercase(Locale.US) to it.second.coerceIn(0f, 1f) }
        fun score(keys: Set<String>) = ranked.filter { (name, _) -> keys.any { name.contains(it) } }
            .maxOfOrNull { it.second } ?: 0f
        val night = score(setOf("night", "dark", "low light", "indoor"))
        val portrait = score(setOf("person", "people", "face", "portrait", "human"))
        val landscape = score(setOf("landscape", "mountain", "sky", "nature", "plant", "water", "beach"))
        val food = score(setOf("food", "dish", "meal", "fruit", "vegetable"))
        val text = score(setOf("document", "text", "paper", "book", "screenshot"))
        val best = listOf(
            Triple("Night / Indoor", night, "Use gentle exposure lift and edge-aware denoising."),
            Triple("Portrait", portrait, "Preserve skin detail; use restrained sharpening and natural colour."),
            Triple("Landscape", landscape, "Use moderate local contrast and colour recovery."),
            Triple("Food", food, "Use mild colour and saturation enhancement."),
            Triple("Document", text, "Prioritise edge clarity and neutral colour.")
        ).maxByOrNull { it.second }!!
        return if (best.second < 0.35f)
            Triple("General", ranked.maxOfOrNull { it.second } ?: 0f, "Apply balanced enhancement; scene confidence is low.")
        else best
    }

    fun settings(scene: String): GpuImageSettings = when (scene) {
        "Night / Indoor" -> GpuImageSettings(exposure = 0.28f, contrast = 1.04f, saturation = 1.02f, sharpening = 0.10f, denoise = 0.72f)
        "Portrait" -> GpuImageSettings(exposure = 0.08f, contrast = 1.03f, saturation = 1.02f, sharpening = 0.08f, denoise = 0.18f)
        "Landscape" -> GpuImageSettings(exposure = 0.08f, contrast = 1.14f, saturation = 1.10f, sharpening = 0.24f, denoise = 0.22f)
        "Food" -> GpuImageSettings(exposure = 0.10f, contrast = 1.08f, saturation = 1.12f, sharpening = 0.14f, denoise = 0.16f)
        "Document" -> GpuImageSettings(exposure = 0.06f, contrast = 1.20f, saturation = 0.0f, sharpening = 0.42f, denoise = 0.28f)
        else -> GpuImageSettings(exposure = 0.08f, contrast = 1.06f, saturation = 1.04f, sharpening = 0.14f, denoise = 0.20f)
    }
}
