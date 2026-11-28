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
    recordable: Boolean = true
) : AutoCloseable {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var released = false
    private var initialized = false

    init {
        require(nativeSurface.isValid) { "A superfície de entrada do encoder não é válida." }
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
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT
        )
        if (recordable) {
            attributes += 0x3142 // EGL_RECORDABLE_ANDROID
            attributes += 1
        }
        attributes += EGL14.EGL_NONE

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

        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "Não foi possível criar contexto OpenGL ES 2." }

        windowSurface = EGL14.eglCreateWindowSurface(
            display, config, nativeSurface, intArrayOf(EGL14.EGL_NONE), 0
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

    private fun eglError(): String = "0x" + Integer.toHexString(EGL14.eglGetError())
    private fun checkEgl(success: Boolean, operation: String) {
        check(success) { "$operation falhou: ${eglError()}" }
    }
}
