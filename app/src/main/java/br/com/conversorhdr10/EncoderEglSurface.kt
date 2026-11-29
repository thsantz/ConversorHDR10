package br.com.conversorhdr10

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.EGLExt
import android.view.Surface

/**
 * EGL window surface bound to a MediaCodec encoder input Surface.
 * Create and use on the dedicated GL thread. Owns EGL resources, not the Android
 * Surface, encoder, or muxer.
 */
class EncoderEglSurface(
    private val nativeSurface: Surface,
    recordable: Boolean = true,
    private val rgbComponentBits: Int = 8,
    private val useHdr10PqColorSpace: Boolean = false
) : AutoCloseable {
    /** Framebuffer component sizes only; this does not establish HDR10 signaling. */
    var selectedRgbComponentBits: Int = 0
        private set
    var selectedAlphaComponentBits: Int = 0
        private set
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var released = false
    private var initialized = false

    init {
        require(nativeSurface.isValid) { "A superfície de entrada do encoder não é válida." }
        require(rgbComponentBits == 8 || rgbComponentBits == 10) {
            "A superfície EGL aceita apenas seleção RGB de 8 ou 10 bits."
        }
        initialize(recordable)
    }

    private fun initialize(recordable: Boolean) {
        try {
            initializeResources(recordable)
        } catch (failure: Throwable) {
            releaseEglResources()
            released = true
            throw failure
        }
    }

    private fun initializeResources(recordable: Boolean) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "Não foi possível obter o display EGL." }
        val versions = IntArray(2)
        checkEgl(EGL14.eglInitialize(display, versions, 0, versions, 1), "eglInitialize")
        initialized = true

        val attributes = mutableListOf(
            // Component sizes are minimum requirements for eglChooseConfig.
            EGL14.EGL_RED_SIZE, rgbComponentBits,
            EGL14.EGL_GREEN_SIZE, rgbComponentBits,
            EGL14.EGL_BLUE_SIZE, rgbComponentBits,
            EGL14.EGL_ALPHA_SIZE, if (rgbComponentBits == 10) 2 else 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT
        )
        if (recordable) {
            attributes += 0x3142 // EGL_RECORDABLE_ANDROID
            attributes += 1
        }
        attributes += EGL14.EGL_NONE

        if (useHdr10PqColorSpace) {
            val extensions = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()
                .split(' ')
                .filter { it.isNotBlank() }
                .toSet()
            check("EGL_KHR_gl_colorspace" in extensions &&
                "EGL_EXT_gl_colorspace_bt2020_pq" in extensions) {
                "O dispositivo não anuncia EGL_KHR_gl_colorspace e EGL_EXT_gl_colorspace_bt2020_pq."
            }
            check(rgbComponentBits >= 10) {
                "A superfície PQ HDR10 exige solicitação de framebuffer RGB de pelo menos 10 bits."
            }
        }

        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        checkEgl(
            EGL14.eglChooseConfig(
                display, attributes.toIntArray(), 0,
                configs, 0, configs.size, count, 0
            ) && count[0] > 0,
            "eglChooseConfig"
        )
        val config = checkNotNull(configs[0]) { "Nenhuma configuração EGL compatível." }
        selectedRgbComponentBits = minOf(
            queryConfigAttribute(config, EGL14.EGL_RED_SIZE),
            queryConfigAttribute(config, EGL14.EGL_GREEN_SIZE),
            queryConfigAttribute(config, EGL14.EGL_BLUE_SIZE)
        )
        selectedAlphaComponentBits = queryConfigAttribute(config, EGL14.EGL_ALPHA_SIZE)
        check(selectedRgbComponentBits >= rgbComponentBits) {
            "A configuração EGL retornou apenas $selectedRgbComponentBits bits RGB; " +
                "$rgbComponentBits bits foram solicitados."
        }
        if (rgbComponentBits == 10) {
            check(selectedAlphaComponentBits >= 2) {
                "A configuração EGL de 10 bits não possui alpha de pelo menos 2 bits."
            }
        }

        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "Não foi possível criar contexto OpenGL ES 2." }

        val surfaceAttributes = if (useHdr10PqColorSpace) {
            intArrayOf(
                EGL_GL_COLORSPACE_KHR, EGL_GL_COLORSPACE_BT2020_PQ_EXT,
                EGL14.EGL_NONE
            )
        } else {
            intArrayOf(EGL14.EGL_NONE)
        }
        windowSurface = EGL14.eglCreateWindowSurface(
            display, config, nativeSurface, surfaceAttributes, 0
        )
        check(windowSurface != EGL14.EGL_NO_SURFACE) {
            "Não foi possível criar a superfície EGL do encoder: ${eglError()}"
        }
    }

    fun makeCurrent() {
        check(!released) { "A superfície EGL já foi liberada." }
        checkEgl(EGL14.eglMakeCurrent(display, windowSurface, windowSurface, context), "eglMakeCurrent")
    }

    fun setPresentationTime(presentationTimeNs: Long) {
        check(!released) { "A superfície EGL já foi liberada." }
        require(presentationTimeNs >= 0L) { "Timestamp de apresentação inválido." }
        checkEgl(
            EGLExt.eglPresentationTimeANDROID(display, windowSurface, presentationTimeNs),
            "eglPresentationTimeANDROID"
        )
    }

    fun swapBuffers(): Boolean {
        check(!released) { "A superfície EGL já foi liberada." }
        return EGL14.eglSwapBuffers(display, windowSurface).also {
            if (!it) error("eglSwapBuffers falhou: ${eglError()}")
        }
    }

    override fun close() {
        if (released) return
        releaseEglResources()
        released = true
    }

    /**
     * Best-effort cleanup is also used when initialization fails halfway through.
     * This class must be closed on the GL thread that owns its EGL context.
     */
    private fun releaseEglResources() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            runCatching {
                EGL14.eglMakeCurrent(
                    display,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
            }
            if (windowSurface != EGL14.EGL_NO_SURFACE) {
                runCatching { EGL14.eglDestroySurface(display, windowSurface) }
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(display, context) }
            }
            if (initialized) runCatching { EGL14.eglTerminate(display) }
        }
        windowSurface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
        initialized = false
    }

    private fun queryConfigAttribute(config: EGLConfig, attribute: Int): Int {
        val value = IntArray(1)
        checkEgl(
            EGL14.eglGetConfigAttrib(display, config, attribute, value, 0),
            "eglGetConfigAttrib"
        )
        return value[0]
    }

    private fun eglError(): String = "0x" + Integer.toHexString(EGL14.eglGetError())

    private companion object {
        // EGL_KHR_gl_colorspace / EGL_EXT_gl_colorspace_bt2020_pq values.
        const val EGL_GL_COLORSPACE_KHR = 0x309D
        const val EGL_GL_COLORSPACE_BT2020_PQ_EXT = 0x3340
    }
    private fun checkEgl(success: Boolean, operation: String) {
        check(success) { "$operation falhou: ${eglError()}" }
    }
}
