package com.mediwise.ui.components

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.TimeUnit
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

private val VERTEX_SHADER = """
    attribute vec2 a_position;
    varying vec2 v_uv;
    void main() {
        v_uv = a_position * .5 + .5;
        gl_Position = vec4(a_position, 0.0, 1.0);
    }
""".trimIndent()

private val FRAGMENT_SHADER = """
    precision highp float;
    varying vec2 v_uv;
    uniform vec2 u_resolution;
    uniform vec2 u_mouse;
    uniform vec2 u_mouseVelocity;
    uniform float u_mouseMix;
    uniform float u_time;
    uniform float u_speed;
    uniform float u_intensity;
    uniform float u_pointer;
    uniform float u_seed;
    uniform float u_surfaceOpacity;
    uniform vec3 u_colorA;
    uniform vec3 u_colorB;
    uniform vec3 u_colorC;

    float hash(vec2 p) {
      p = fract(p * vec2(123.34, 456.21));
      p += dot(p, p + 45.32);
      return fract(p.x * p.y);
    }
    float noise(vec2 p) {
      vec2 i = floor(p), f = fract(p);
      f = f * f * (3.0 - 2.0 * f);
      return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
    }
    float fbm(vec2 p) {
      float value = 0.0;
      float amp = .53;
      mat2 rot = mat2(.80, -.60, .60, .80);
      for (int i = 0; i < 5; i++) {
        value += amp * noise(p);
        p = rot * p * 2.02 + vec2(17.13, 9.27);
        amp *= .49;
      }
      return value;
    }
    float softBlob(vec2 p, vec2 center, float radius, float softness) {
      return 1.0 - smoothstep(radius - softness, radius + softness, length(p - center));
    }
    void main() {
      vec2 uv = v_uv;
      float aspect = u_resolution.x / max(1.0, u_resolution.y);
      vec2 p = (uv - .5) * vec2(aspect, 1.0);
      vec2 mouse = (u_mouse - .5) * vec2(aspect, 1.0);
      vec2 delta = p - mouse;
      float dist = length(delta);
      float mouseField = exp(-dist * dist * 7.2) * u_mouseMix * u_pointer;
      vec2 normal = delta / max(dist, .035);
      vec2 tangent = vec2(-normal.y, normal.x);
      p += normal * mouseField * .115 + tangent * mouseField * (u_mouseVelocity.x - u_mouseVelocity.y) * .045;

      float t = u_time * u_speed;
      vec2 seedVec = vec2(u_seed * 1.713, u_seed * .937);
      float w1 = fbm(p * 1.22 + seedVec + vec2(t * .075, -t * .052));
      float w2 = fbm(p * 1.54 - seedVec * .37 + vec2(-t * .057, t * .064) + w1 * .82);
      vec2 q = p + (vec2(w1, w2) - .5) * (.58 * u_intensity);
      float broad = fbm(q * 1.12 + vec2(t * .041, -t * .033));
      float detail = fbm(q * 2.18 + vec2(-t * .083, t * .057) + broad * .95);
      float ribbon = .5 + .5 * sin(q.x * 3.15 + q.y * .76 + detail * 5.0 + t * .25 + u_seed);
      float colorMix = smoothstep(.16, .88, broad * .61 + ribbon * .39);
      vec3 fluid = mix(u_colorA, u_colorB, colorMix);
      float shadow = smoothstep(.43, .84, detail * .69 + (.5 + .5 * sin(q.y * 4.2 - q.x * .8 - t * .17)) * .31);
      fluid = mix(fluid, u_colorC, shadow * .74);

      float plume1 = softBlob(p, vec2(-aspect * .30 + .14 * sin(t * .08 + u_seed), .16 * cos(t * .11 + u_seed)), .62, .42);
      float plume2 = softBlob(p, vec2(aspect * .30 + .14 * cos(t * .07 - u_seed), -.24 + .11 * sin(t * .09)), .58, .40);
      float plume3 = softBlob(p, vec2(.10 * sin(t * .06 + 2.0), .26 * cos(t * .07)), .55, .45);
      float haze = clamp(plume1 * .72 + plume2 * .72 + plume3 * .55, 0.0, 1.0);
      float reveal = smoothstep(.0, .38, .52 + (broad - .5) * .85 + .12 * sin(uv.x * 5.0 + uv.y * 4.0 + t * .12));
      reveal *= mix(.82, 1.0, haze);
      reveal = clamp(reveal * u_intensity, 0.0, 1.0);

      float spec = pow(clamp(1.0 - abs(detail - .52) * 2.0, 0.0, 1.0), 5.0) * reveal;
      float caustic = pow(clamp(.52 + .48 * sin((q.x - q.y) * 5.2 + detail * 7.0 - t * .18), 0.0, 1.0), 7.0) * reveal;
      vec3 cyanGlow = mix(fluid, vec3(.85, .96, 1.0), spec * .22 + caustic * .12);
      cyanGlow *= .86 + .18 * haze;
      cyanGlow = mix(cyanGlow, cyanGlow * .88, u_surfaceOpacity * .25);
      float filament = smoothstep(.42, .86, detail) * reveal;
      float density = clamp(.28 + reveal * (.34 + .38 * haze) + filament * .22 + mouseField * .28, 0.0, 1.0);
      float alpha = clamp(.08 * haze + density * (.34 + .46 * u_intensity) + spec * .12, 0.0, .95);
      float edgeFade = smoothstep(1.18, .85, length((uv - .5) * vec2(1.0, .92)));
      alpha *= edgeFade;
      cyanGlow = pow(max(cyanGlow, 0.0), vec3(.94));
      gl_FragColor = vec4(cyanGlow * alpha, alpha);
    }
""".trimIndent()

private class FluidGlassRenderer : GLSurfaceView.Renderer {
    private val vertices = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f, 1f)
    private var vertexBuffer: FloatBuffer? = null
    private var program = 0
    private var startNs = 0L

    @Volatile private var width = 1
    @Volatile private var height = 1
    @Volatile private var touchX = 0.76f
    @Volatile private var touchY = 0.46f
    @Volatile private var targetTouchX = 0.76f
    @Volatile private var targetTouchY = 0.46f
    @Volatile private var velX = 0f
    @Volatile private var velY = 0f
    @Volatile private var mouseMix = 0f
    @Volatile private var lastTouchNs = 0L
    @Volatile private var touching = false

    private var uResolution = 0
    private var uMouse = 0
    private var uMouseVelocity = 0
    private var uMouseMix = 0
    private var uTime = 0
    private var uSpeed = 0
    private var uIntensity = 0
    private var uPointer = 0
    private var uSeed = 0
    private var uSurfaceOpacity = 0
    private var uColorA = 0
    private var uColorB = 0
    private var uColorC = 0

    fun onTouch(xNorm: Float, yNorm: Float, action: Int) {
        val now = System.nanoTime()
        val dt = ((now - lastTouchNs) / 1_000_000L).coerceAtLeast(8L) / 16.67f
        lastTouchNs = now
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            velX = ((xNorm - targetTouchX) / dt).coerceIn(-0.12f, 0.12f)
            velY = ((yNorm - targetTouchY) / dt).coerceIn(-0.12f, 0.12f)
            targetTouchX = xNorm
            targetTouchY = yNorm
            mouseMix = 1f
            touching = true
        } else {
            touching = false
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        val pos = GLES20.glGetAttribLocation(program, "a_position")
        val buf = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(vertices).position(0)
        vertexBuffer = buf
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, buf)

        uResolution = GLES20.glGetUniformLocation(program, "u_resolution")
        uMouse = GLES20.glGetUniformLocation(program, "u_mouse")
        uMouseVelocity = GLES20.glGetUniformLocation(program, "u_mouseVelocity")
        uMouseMix = GLES20.glGetUniformLocation(program, "u_mouseMix")
        uTime = GLES20.glGetUniformLocation(program, "u_time")
        uSpeed = GLES20.glGetUniformLocation(program, "u_speed")
        uIntensity = GLES20.glGetUniformLocation(program, "u_intensity")
        uPointer = GLES20.glGetUniformLocation(program, "u_pointer")
        uSeed = GLES20.glGetUniformLocation(program, "u_seed")
        uSurfaceOpacity = GLES20.glGetUniformLocation(program, "u_surfaceOpacity")
        uColorA = GLES20.glGetUniformLocation(program, "u_colorA")
        uColorB = GLES20.glGetUniformLocation(program, "u_colorB")
        uColorC = GLES20.glGetUniformLocation(program, "u_colorC")
        startNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClearColor(0.29f, 0.62f, 1.0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        touchX += (targetTouchX - touchX) * 0.105f
        touchY += (targetTouchY - touchY) * 0.105f
        velX *= 0.90f
        velY *= 0.90f
        if (!touching) mouseMix *= 0.955f

        val seconds = (System.nanoTime() - startNs) / TimeUnit.SECONDS.toNanos(1).toFloat()
        GLES20.glUniform2f(uResolution, width.toFloat(), height.toFloat())
        GLES20.glUniform2f(uMouse, touchX, touchY)
        GLES20.glUniform2f(uMouseVelocity, velX, velY)
        GLES20.glUniform1f(uMouseMix, mouseMix.coerceIn(0f, 1.2f))
        GLES20.glUniform1f(uTime, seconds + 1.7f)
        GLES20.glUniform1f(uSpeed, 1.6f)
        GLES20.glUniform1f(uIntensity, 1.45f)
        GLES20.glUniform1f(uPointer, 1.1f)
        GLES20.glUniform1f(uSeed, 1.7f)
        GLES20.glUniform1f(uSurfaceOpacity, 0.9f)
        // Brand blue + cyan palette
        GLES20.glUniform3f(uColorA, 0x7A / 255f, 0xE8 / 255f, 0xFF / 255f)
        GLES20.glUniform3f(uColorB, 0x9B / 255f, 0xD4 / 255f, 0xFF / 255f)
        GLES20.glUniform3f(uColorC, 0x2B / 255f, 0x8A / 255f, 0xEE / 255f)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
    }

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }
}

private class FluidGlassView(context: android.content.Context, val rendererImpl: FluidGlassRenderer) :
    GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        setRenderer(rendererImpl)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        rendererImpl.onTouch(
            (event.x / w).coerceIn(0f, 1f),
            (1f - event.y / h).coerceIn(0f, 1f),
            event.actionMasked
        )
        return false
    }
}

@Composable
fun FluidGlassBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val renderer = remember { FluidGlassRenderer() }
    val glView = remember { FluidGlassView(context, renderer) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    AndroidView(factory = { glView }, modifier = modifier)
}
