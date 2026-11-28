package br.com.conversorhdr10

import android.opengl.GLES20

/**
 * First GPU shader stage for HDR10 (PQ/Rec.2020) to SDR (BT.709).
 *
 * Input contract: an external OES texture whose sampled RGB values are still
 * PQ-encoded Rec.2020 components. Android decoder/surface color conversion must
 * be verified on each device before this shader can be used in a real pipeline.
 *
 * Output: nonlinear BT.709 RGB, intended for an SDR encoder surface.
 * This is a baseline operator, not a production-grade perceptual/gamut mapper.
 */
object Hdr10ToSdrShader {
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
        uniform float uHdrWhiteNits;
        varying vec2 vTexCoord;

        const float PQ_M1 = 0.1593017578125;
        const float PQ_M2 = 78.84375;
        const float PQ_C1 = 0.8359375;
        const float PQ_C2 = 18.8515625;
        const float PQ_C3 = 18.6875;

        float pqToNits(float codeValue) {
            float v = pow(clamp(codeValue, 0.0, 1.0), 1.0 / PQ_M2);
            float numerator = max(v - PQ_C1, 0.0);
            float denominator = max(PQ_C2 - PQ_C3 * v, 0.000001);
            return 10000.0 * pow(numerator / denominator, 1.0 / PQ_M1);
        }

        float bt709Encode(float linearValue) {
            float v = max(linearValue, 0.0);
            return v < 0.018 ? 4.5 * v : 1.099 * pow(v, 0.45) - 0.099;
        }

        vec3 rec2020ToRec709(vec3 c) {
            return vec3(
                1.6604910 * c.r - 0.5876411 * c.g - 0.0728499 * c.b,
               -0.1245505 * c.r + 1.1328999 * c.g - 0.0083494 * c.b,
               -0.0181508 * c.r - 0.1005789 * c.g + 1.1187297 * c.b
            );
        }

        void main() {
            vec3 pq = texture2D(uTexture, vTexCoord).rgb;
            vec3 hdrNits = vec3(
                pqToNits(pq.r),
                pqToNits(pq.g),
                pqToNits(pq.b)
            );

            float y = max(dot(hdrNits, vec3(0.2627, 0.6780, 0.0593)), 0.0);
            if (y <= 0.000001) {
                gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                return;
            }

            float x = y / max(uSdrWhiteNits, 1.0);
            float white = max(uHdrWhiteNits / max(uSdrWhiteNits, 1.0), 1.0);
            float mappedY = clamp(
                x * (1.0 + x / (white * white)) / (1.0 + x),
                0.0,
                1.0
            );
            float scale = mappedY / x;

            vec3 mapped2020 = (hdrNits / uSdrWhiteNits) * scale;
            vec3 linear709 = clamp(rec2020ToRec709(mapped2020), 0.0, 1.0);
            vec3 encoded709 = vec3(
                bt709Encode(linear709.r),
                bt709Encode(linear709.g),
                bt709Encode(linear709.b)
            );
            gl_FragColor = vec4(clamp(encoded709, 0.0, 1.0), 1.0);
        }
    """

    /**
     * Compiles and links the shader program on the current EGL/GLES context.
     * The caller owns the returned program and must delete it with glDeleteProgram.
     */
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
            error("OpenGL não conseguiu criar o programa de shader.")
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
            error("Falha ao vincular shader HDR10 → SDR: $log")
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
            error("Falha ao compilar shader HDR10 → SDR: $log")
        }
        return shader
    }
}
