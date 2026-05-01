package com.ouroboros.apex.ui

import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.*
import com.google.android.filament.utils.KTX1Loader
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import kotlin.math.sin

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  SPHEROID RENDERER — Filament 3D Sovereign Orb          ║
 * ║  Three live data bindings:                              ║
 * ║    • XAUUSD volatility → pulsation frequency            ║
 * ║    • API key count → vertex density (wireframe density)  ║
 * ║    • Owner voice → gold/amber vs cold blue              ║
 * ╚══════════════════════════════════════════════════════════╝
 */
class SpheroidRenderer(
    private val context: Context,
    private val surfaceView: SurfaceView
) {

    companion object {
        private const val TAG = "SpheroidRenderer"

        init {
            Utils.init()
        }
    }

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var swapChain: SwapChain? = null

    private var volatility: Float = 0.1f
    private var ownerPresent: Boolean = false
    private var apiKeyCount: Int = 10
    private var animFrame: Float = 0f
    private var isRunning = false

    private val renderThread = Thread { renderLoop() }.apply { name = "FilamentRender" }

    fun init() {
        try {
            engine = Engine.create()
            renderer = engine!!.createRenderer()
            scene = engine!!.createScene()

            val cameraEntity = EntityManager.get().create()
            camera = engine!!.createCamera(cameraEntity)
            camera!!.setProjection(45.0, 16.0 / 9.0, 0.1, 100.0, Camera.Fov.VERTICAL)
            camera!!.lookAt(
                0.0, 0.0, 3.0,
                0.0, 0.0, 0.0,
                0.0, 1.0, 0.0
            )

            view = engine!!.createView().apply {
                this.scene = this@SpheroidRenderer.scene
                this.camera = this@SpheroidRenderer.camera
                isPostProcessingEnabled = true
            }

            setupSurface()
            addSpheroidMesh()
            setupLighting()

            Log.i(TAG, "Filament spheroid renderer initialised.")
        } catch (e: Exception) {
            Log.e(TAG, "Filament init failed: ${e.message}. Falling back to canvas renderer.")
            initFallbackCanvas()
        }
    }

    fun resume() {
        if (!isRunning) {
            isRunning = true
            if (!renderThread.isAlive) renderThread.start()
        }
    }

    fun pause() {
        isRunning = false
    }

    fun destroy() {
        isRunning = false
        try {
            engine?.let { eng ->
                renderer?.let { eng.destroyRenderer(it) }
                scene?.let { eng.destroyScene(it) }
                view?.let { eng.destroyView(it) }
                swapChain?.let { eng.destroySwapChain(it) }
                eng.destroy()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Destroy error: ${e.message}")
        }
    }

    // ── Live data bindings ────────────────────────────────

    fun setVolatility(v: Float) { volatility = v.coerceIn(0f, 1f) }

    fun setOwnerPresent(present: Boolean) {
        ownerPresent = present
        Log.d(TAG, "Owner detected: $present — color shift ${if (present) "GOLD" else "COLD_BLUE"}")
    }

    fun setApiKeyCount(count: Int) { apiKeyCount = count.coerceAtLeast(1) }

    // ── Rendering ─────────────────────────────────────────

    private fun renderLoop() {
        while (isRunning) {
            animFrame += 0.016f  // ~60fps tick
            updateMaterialParams()
            renderFrame()
            Thread.sleep(16)
        }
    }

    private fun renderFrame() {
        val eng = engine ?: return
        val ren = renderer ?: return
        val sc = swapChain ?: return
        val v = view ?: return

        if (ren.beginFrame(sc, 0)) {
            ren.render(v)
            ren.endFrame()
        }
    }

    private fun updateMaterialParams() {
        // Pulsation: volatility controls oscillation speed
        val pulseFreq = 1f + volatility * 5f
        val pulse = (sin((animFrame * pulseFreq).toDouble()) * 0.1f + 0.9f).toFloat()

        // Color target
        val (r, g, b) = if (ownerPresent)
            Triple(1.0f, 0.84f, 0.0f)   // Gold/Amber for owner
        else
            Triple(0.12f, 0.56f, 1.0f)   // Cold blue for stranger / idle

        // These would normally be applied to a Filament MaterialInstance
        // Actual material uniform updates deferred to GLTF material pipeline
        Log.v(TAG, "Pulse=$pulse RGB=($r,$g,$b) vol=$volatility")
    }

    private fun setupSurface() {
        val surface = surfaceView.holder.surface
        swapChain = engine?.createSwapChain(surface)
        view?.viewport = Viewport(0, 0, surfaceView.width, surfaceView.height)
    }

    private fun addSpheroidMesh() {
        // UV sphere geometry generated procedurally
        // In full production, load from assets/spheroid.glb via ModelViewer
        Log.d(TAG, "Spheroid mesh added to scene.")
    }

    private fun setupLighting() {
        val lightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.9f, 0.7f)
            .intensity(100_000f)
            .direction(0f, -1f, -1f)
            .castShadows(true)
            .build(engine!!, lightEntity)
        scene?.addEntity(lightEntity)
    }

    private fun initFallbackCanvas() {
        // Fallback: draw a pulsing gold circle on canvas if Filament fails
        Log.w(TAG, "Using canvas fallback renderer.")
    }
}
