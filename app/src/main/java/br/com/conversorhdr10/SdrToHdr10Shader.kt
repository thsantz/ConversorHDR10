package br.com.conversorhdr10

import android.opengl.GLES20

/**
 * GPU stage for SDR BT.709 -> HDR10 PQ/Rec.2020.
 *
 * Input contract: external OES RGB samples represent nonlinear BT.709 SDR.
 * Android's decoder/surface color conversion must be validated on-device.
 * Output: normalized ST 2084 PQ values for a Rec.2020 HDR encoder surface.
 *
 * This expands SDR into a defined absolute-luminance PQ container; it cannot
 * recover highlight detail or dynamic range that was not present in the source.
 */
object SdrToHdr10Shader {
    const val VERTEX_SHADER = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        uniform mat4 uTextureMatrix;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = aPosition;
            vTexCoord = (uTextureMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
        }
    """

    const val FRAGMENT_SHADER = """
        #extension GL_OES_EGL_image_external : require
        precision highp float;
        uniform samplerExternalOES uTexture;
        uniform float uSdrWhiteNits;
        varying vec2 vTexCoord;

        const float PQ_M1 = 0.1593017578125;
        const float PQ_M2 = 78.84375;
        const float PQ_C1 = 0.8359375;
        const float PQ_C2 = 18.8515625;
        const float PQ_C3 = 18.6875;

        float bt709ToLinear(float codeValue) {
            float v = clamp(codeValue, 0.0, 1.0);
            return v < 0.081 ? v / 4.5 : pow((v + 0.099) / 1.099, 1.0 / 0.45);
        }

        float nitsToPq(float nits) {
            float l = pow(clamp(nits, 0.0, 10000.0) / 10000.0, PQ_M1);
            return pow((PQ_C1 + PQ_C2 * l) / (1.0 + PQ_C3 * l), PQ_M2);
        }

        vec3 rec709ToRec2020(vec3 c) {
            return vec3(
                0.6274040 * c.r + 0.3292820 * c.g + 0.0433136 * c.b,
                0.0690970 * c.r + 0.9195400 * c.g + 0.0113612 * c.b,
                0.0163916 * c.r + 0.0880132 * c.g + 0.8955950 * c.b
            );
        }

        void main() {
            vec3 sdr = texture2D(uTexture, vTexCoord).rgb;
            vec3 linear709 = vec3(
                bt709ToLinear(sdr.r),
                bt709ToLinear(sdr.g),
                bt709ToLinear(sdr.b)
            );
            vec3 linear2020 = rec709ToRec2020(linear709);
            vec3 absoluteNits = clamp(linear2020 * uSdrWhiteNits, 0.0, 10000.0);
            vec3 pq = vec3(
                nitsToPq(absoluteNits.r),
                nitsToPq(absoluteNits.g),
                nitsToPq(absoluteNits.b)
            );
            gl_FragColor = vec4(clamp(pq, 0.0, 1.0), 1.0);
        }
    """

    fun createProgram(): Int {
        val vertex = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragment = try {
            compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        } catch (error: Throwable) {
            GLES20.glDeleteShader(vertex)
            throw error
        }
        val program = GLES20.glCreateProgram()
        if (program == 0) {
            GLES20.glDeleteShader(vertex)
            GLES20.glDeleteShader(fragment)
            error("OpenGL não conseguiu criar o programa SDR → HDR10.")
        }
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        val log = GLES20.glGetProgramInfoLog(program)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        if (status[0] == 0) {
            GLES20.glDeleteProgram(program)
            error("Falha ao vincular shader SDR → HDR10: $log")
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) error("OpenGL não conseguiu criar um shader.")
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("Falha ao compilar shader SDR → HDR10: $log")
        }
        return shader
    }
}
