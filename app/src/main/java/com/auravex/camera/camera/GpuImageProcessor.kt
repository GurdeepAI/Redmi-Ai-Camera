package com.auravex.camera.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.opengl.EGL14
import android.opengl.GLES20
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** GPU-backed, off-screen still-image renderer. Preview/camera capture never waits on this pipeline. */
data class GpuImageSettings(
    val exposure: Float = 0.12f,
    val contrast: Float = 1.08f,
    val saturation: Float = 1.04f,
    val sharpening: Float = 0.18f,
    val denoise: Float = 0f
) {
    fun bounded() = copy(
        exposure = exposure.coerceIn(-2f, 2f),
        contrast = contrast.coerceIn(0.25f, 2.5f),
        saturation = saturation.coerceIn(0f, 2f),
        sharpening = sharpening.coerceIn(0f, 1f),
        denoise = denoise.coerceIn(0f, 1f)
    )
}

object GpuImageProcessor {
    private const val MAX_PIXELS = 8_000_000L
    private const val VERTEX = """
        attribute vec2 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() { gl_Position = vec4(aPosition, 0.0, 1.0); vTexCoord = aTexCoord; }
    """
    private const val FRAGMENT = """
        precision highp float;
        varying vec2 vTexCoord;
        uniform sampler2D uTexture;
        uniform vec2 uTexel;
        uniform float uExposure;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uSharpen;
        uniform float uDenoise;
        uniform sampler2D uLut;
        uniform float uLutEnabled;
        uniform float uLutSize;
        void main() {
            vec4 center = texture2D(uTexture, vTexCoord);
            vec3 north = texture2D(uTexture, vTexCoord + vec2(0.0, uTexel.y)).rgb;
            vec3 south = texture2D(uTexture, vTexCoord - vec2(0.0, uTexel.y)).rgb;
            vec3 east = texture2D(uTexture, vTexCoord + vec2(uTexel.x, 0.0)).rgb;
            vec3 west = texture2D(uTexture, vTexCoord - vec2(uTexel.x, 0.0)).rgb;
            float centerLuma = dot(center.rgb, vec3(0.2126, 0.7152, 0.0722));
            float wN = exp(-abs(dot(north, vec3(0.2126, 0.7152, 0.0722)) - centerLuma) * 18.0);
            float wS = exp(-abs(dot(south, vec3(0.2126, 0.7152, 0.0722)) - centerLuma) * 18.0);
            float wE = exp(-abs(dot(east, vec3(0.2126, 0.7152, 0.0722)) - centerLuma) * 18.0);
            float wW = exp(-abs(dot(west, vec3(0.2126, 0.7152, 0.0722)) - centerLuma) * 18.0);
            vec3 smoothColor = (center.rgb + north*wN + south*wS + east*wE + west*wW) /
                (1.0 + wN + wS + wE + wW);
            vec3 denoised = mix(center.rgb, smoothColor, uDenoise);
            vec3 color = denoised + (center.rgb * 4.0 - north - south - east - west) * uSharpen;
            color *= exp2(uExposure);
            color = (color - 0.5) * uContrast + 0.5;
            float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
            color = mix(vec3(luma), color, uSaturation);
            color = clamp(color, 0.0, 1.0);
            if (uLutEnabled > 0.5) {
                float edge = uLutSize - 1.0;
                vec3 coord = color * edge;
                float blue0 = floor(coord.b);
                float blue1 = min(blue0 + 1.0, edge);
                float x0 = (blue0 * uLutSize + coord.r + 0.5) / (uLutSize * uLutSize);
                float x1 = (blue1 * uLutSize + coord.r + 0.5) / (uLutSize * uLutSize);
                float y = (coord.g + 0.5) / uLutSize;
                vec3 slice0 = texture2D(uLut, vec2(x0, y)).rgb;
                vec3 slice1 = texture2D(uLut, vec2(x1, y)).rgb;
                color = mix(slice0, slice1, fract(coord.b));
            }
            gl_FragColor = vec4(color, center.a);
        }
    """

    /** Produces an in-memory graded preview; caller owns and must recycle the returned bitmap. */
    fun renderPreview(
        context: Context,
        source: android.net.Uri,
        lut: CubeLut?,
        settings: GpuImageSettings = GpuImageSettings(),
        cropAspect: Float? = null
    ): Bitmap {
        val decoded = decodeBounded(context, source)
        val cropped = crop(decoded, cropAspect)
        if (cropped !== decoded) decoded.recycle()
        return try { render(cropped, settings.bounded(), lut) }
        finally { if (!cropped.isRecycled) cropped.recycle() }
    }

    /** Reads a JPEG, processes it on an EGL/GLES2 off-screen surface, and saves a new JPEG. */
    fun processAndSave(
        context: Context,
        source: android.net.Uri,
        settings: GpuImageSettings = GpuImageSettings(),
        lut: CubeLut? = null,
        cropAspect: Float? = null
    ): android.net.Uri {
        val decoded = decodeBounded(context, source)
        val cropped = crop(decoded, cropAspect)
        if (cropped !== decoded) decoded.recycle()
        val rendered = try { render(cropped, settings.bounded(), lut) } finally { if (!cropped.isRecycled) cropped.recycle() }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "AURAVEX_GPU_${System.currentTimeMillis()}.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AURAVEX")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: run { rendered.recycle(); error("Could not create output photo") }
        try {
            resolver.openOutputStream(uri, "w")?.use { stream ->
                check(rendered.compress(Bitmap.CompressFormat.JPEG, 95, stream)) { "JPEG encoding failed" }
            } ?: error("Could not open output photo")
            if (Build.VERSION.SDK_INT >= 29) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            return uri
        } catch (failure: Throwable) {
            resolver.delete(uri, null, null)
            throw failure
        } finally {
            rendered.recycle()
        }
    }

    private fun crop(bitmap: Bitmap, aspectRatio: Float?): Bitmap {
        val rect = PhotoCropMath.centerCrop(bitmap.width, bitmap.height, aspectRatio)
        if (rect.left == 0 && rect.top == 0 && rect.width == bitmap.width && rect.height == bitmap.height) return bitmap
        return Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width, rect.height)
    }

    private fun decodeBounded(context: Context, uri: android.net.Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Unable to read source photo")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported source image" }
        var sample = 1
        while (bounds.outWidth.toLong() / sample * (bounds.outHeight.toLong() / sample) > MAX_PIXELS || bounds.outWidth / sample > 4096 || bounds.outHeight / sample > 4096) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } ?: error("Unable to decode source photo")
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }

    private fun render(bitmap: Bitmap, settings: GpuImageSettings, lut: CubeLut?): Bitmap {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "EGL display unavailable" }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(display, versions, 0, versions, 1)) { "EGL initialization failed" }
        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        var inputTexture = 0
        var lutTextureId = 0
        var outputTexture = 0
        var framebuffer = 0
        var program = 0
        try {
            val config = chooseConfig(display)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT) { "OpenGL ES 2 context unavailable" }
            surface = EGL14.eglCreatePbufferSurface(display, config,
                intArrayOf(EGL14.EGL_WIDTH, bitmap.width, EGL14.EGL_HEIGHT, bitmap.height, EGL14.EGL_NONE), 0)
            check(surface != EGL14.EGL_NO_SURFACE) { "Off-screen GPU surface unavailable" }
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "Could not activate GPU context" }

            val maxTexture = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexture, 0)
            require(bitmap.width <= maxTexture[0] && bitmap.height <= maxTexture[0]) { "Photo exceeds GPU texture limit" }

            inputTexture = texture(bitmap.width, bitmap.height, bitmap)
            if (lut != null) lutTextureId = uploadLutTexture(lut)
            outputTexture = texture(bitmap.width, bitmap.height, null)
            val fb = IntArray(1)
            GLES20.glGenFramebuffers(1, fb, 0)
            framebuffer = fb[0]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, outputTexture, 0)
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) {
                "GPU framebuffer is incomplete"
            }

            program = linkProgram(VERTEX, FRAGMENT)
            GLES20.glUseProgram(program)
            val vertices = floatBuffer(floatArrayOf(-1f,-1f, 0f,0f,  1f,-1f, 1f,0f,  -1f,1f, 0f,1f,  1f,1f, 1f,1f))
            val position = GLES20.glGetAttribLocation(program, "aPosition")
            val texCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
            vertices.position(0)
            GLES20.glEnableVertexAttribArray(position)
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, vertices)
            vertices.position(2)
            GLES20.glEnableVertexAttribArray(texCoord)
            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, vertices)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTexture)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uTexel"), 1f / bitmap.width, 1f / bitmap.height)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uExposure"), settings.exposure)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uContrast"), settings.contrast)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSaturation"), settings.saturation)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSharpen"), settings.sharpening)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uDenoise"), settings.denoise)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLutEnabled"), if (lut != null) 1f else 0f)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLutSize"), (lut?.size ?: 2).toFloat())
            if (lutTextureId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTextureId)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uLut"), 1)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            }
            GLES20.glViewport(0, 0, bitmap.width, bitmap.height)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            val pixels = ByteBuffer.allocateDirect(bitmap.width * bitmap.height * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, bitmap.width, bitmap.height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "GPU image rendering failed" }
            pixels.rewind()
            val colors = IntArray(bitmap.width * bitmap.height)
            for (i in colors.indices) {
                val red = pixels.get().toInt() and 0xff
                val green = pixels.get().toInt() and 0xff
                val blue = pixels.get().toInt() and 0xff
                val alpha = pixels.get().toInt() and 0xff
                colors[i] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
            }
            return Bitmap.createBitmap(colors, bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        } finally {
            if (program != 0) GLES20.glDeleteProgram(program)
            if (framebuffer != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
            if (inputTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(inputTexture), 0)
            if (lutTextureId != 0) GLES20.glDeleteTextures(1, intArrayOf(lutTextureId), 0)
            if (outputTexture != 0) GLES20.glDeleteTextures(1, intArrayOf(outputTexture), 0)
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
        }
    }

    private fun chooseConfig(display: android.opengl.EGLDisplay): android.opengl.EGLConfig {
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        val attrs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "No compatible GPU framebuffer configuration"
        }
        return configs[0]!!
    }

    private fun texture(width: Int, height: Int, bitmap: Bitmap?): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        if (bitmap != null) android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        else GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        return ids[0]
    }

    private fun uploadLutTexture(lut: CubeLut): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val bytes = lut.atlasRgba()
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); position(0) }
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, lut.size * lut.size, lut.size, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Could not upload LUT texture" }
        return ids[0]
    }

    private fun linkProgram(vertex: String, fragment: String): Int {
        fun compile(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) {
                val log = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                "GPU shader compilation failed: $log"
            }
            return shader
        }
        val vs = compile(GLES20.GL_VERTEX_SHADER, vertex)
        val fs = try { compile(GLES20.GL_FRAGMENT_SHADER, fragment) } catch (failure: Throwable) {
            GLES20.glDeleteShader(vs); throw failure
        }
        val result = GLES20.glCreateProgram()
        GLES20.glAttachShader(result, vs)
        GLES20.glAttachShader(result, fs)
        GLES20.glLinkProgram(result)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetProgramInfoLog(result)
            GLES20.glDeleteProgram(result)
            error("GPU shader link failed: $log")
        }
        return result
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(values); position(0) }
}
