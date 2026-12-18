package com.unciv.ui.screens.online

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureData
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.FileTextureData
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.utils.GdxRuntimeException
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.WorldTerrain
import com.unciv.logic.online.WorldTerrain.Kind
import com.unciv.ui.screens.basescreen.TextureArraySpriteBatch
import com.unciv.utils.Concurrency
import com.unciv.utils.Log
import com.unciv.utils.launchOnGLThread
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Paints the online world's natural terrain ([WorldTerrain]) under the lands (owner 2026-12-11: "background is natural
 * infinite world terrain including ocean, forests, rivers, snowy desert and all"). Codex painted one seamless texture
 * per kind of terrain (tools/ui-skin/skinart/world_terrain.py, android/assets/OnlineTerrain); for the part of the world
 * on screen the recipe's share of each kind is worked out on a coarse grid ([cellsAcross] per screen width) and kept
 * in two small textures, and each kind is painted over the ones before it with a small shader that takes its opacity
 * from there. Only kinds on screen are painted. The grid is worked out again when the view leaves it or zooms far.
 */
class WorldTerrainLayer(private val look: WorldLook = WorldLook.Painted) {
    private var terrain: WorldTerrain? = null
    /** What the opacity textures hold: their area, cell size, the kinds in them */
    private val covered = Rectangle()
    private var cell = 0f
    private val present = BooleanArray(Kind.entries.size)
    private var weightsA: Texture? = null
    private var weightsB: Texture? = null
    /** Light and shade (red, x2) and where each texture shows its turned copy (green) */
    private var shading: Texture? = null
    /** Working out the next ones, off the drawing thread; one at a time */
    private var working: Job? = null
    /** The world changed while they were worked out: work them out again */
    private var stale = false

    init {
        forgetIfNewApp(Gdx.app)
        // one world map at a time: the one before lets its textures go
        current?.release()
        current = this
    }

    /** The world's players changed: its land changes with them */
    fun setPlayers(players: Collection<HexCoord>) {
        terrain = WorldTerrain(players)
        stale = true
    }

    private fun release() {
        working?.cancel()
        working = null
        weightsA?.dispose()
        weightsB?.dispose()
        shading?.dispose()
        weightsA = null
        weightsB = null
        shading = null
    }

    /** Lets this map's grids go; they are worked out again when it is next drawn */
    private fun letGo() {
        release()
        stale = true
    }

    /** Draws the terrain over [view] (map units); the batch draws at map point minus ([offsetX], [offsetY]).
     *  False when it cannot (no textures or no shader): the caller draws something plainer */
    fun draw(batch: Batch, view: Rectangle, offsetX: Float, offsetY: Float, parentAlpha: Float): Boolean {
        if (forgetIfNewApp(Gdx.app)) {
            // this map's own grids went with the old app's graphics too: work them out again
            working?.cancel()
            working = null
            weightsA = null
            weightsB = null
            shading = null
            stale = true
            current = this
        }
        val terrain = terrain ?: return false
        val textures = textures(look) ?: return false
        val shader = shader() ?: return false
        if (view.width <= 0f || view.height <= 0f) return true
        val wantedCell = view.width / cellsAcross
        if (working == null && (stale || needsRefresh(covered, cell, view, wantedCell))) {
            stale = false
            refresh(terrain, Rectangle(view), wantedCell)
        }
        if (weightsA == null || weightsB == null || shading == null) return false   // the first ones are still being worked out

        val width = terrainWidth
        // texture coordinates are map units over the texture's width, less whole repeats so they stay small numbers
        val baseU = floor(view.x / width)
        val baseV = floor(view.y / width)
        val u = view.x / width - baseU
        val v = view.y / width - baseV
        val u2 = u + view.width / width
        val v2 = v + view.height / width

        // the game's batch draws from many textures at once in its own shader format: the terrain gets a plain batch
        // of its own between it ending and beginning again, and the game's batch is told its texture units changed
        val own = plainBatch()
        batch.end()
        own.projectionMatrix = batch.projectionMatrix
        own.transformMatrix = batch.transformMatrix
        own.shader = shader
        own.setColor(1f, 1f, 1f, parentAlpha)
        own.begin()
        for (kind in Kind.entries) {
            if (!present[kind.ordinal]) continue
            val sheet = if (kind.ordinal < 4) weightsA!! else weightsB!!
            sheet.bind(1)
            shading!!.bind(2)
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
            shader.setUniformi("u_weights", 1)
            shader.setUniformi("u_shade", 2)
            val channel = kind.ordinal % 4
            shader.setUniformf("u_mask", if (channel == 0) 1f else 0f, if (channel == 1) 1f else 0f,
                if (channel == 2) 1f else 0f, if (channel == 3) 1f else 0f)
            shader.setUniformf("u_weightsOrigin", covered.x / width - baseU, covered.y / width - baseV)
            shader.setUniformf("u_weightsScale", width / covered.width, width / covered.height)
            own.draw(textures[kind.ordinal], view.x - offsetX, view.y - offsetY, view.width, view.height, u, v, u2, v2)
            own.flush()   // its uniforms are for these vertices only
        }
        own.end()
        TextureArraySpriteBatch.invalidateTextureBindings()
        batch.begin()
        return true
    }

    /** Works out the opacities for the area around [view], half a view more on each side, off the drawing thread
     *  ([terrain] is used there only: the map asks its own copy about taps); the textures follow on the drawing thread */
    private fun refresh(terrain: WorldTerrain, view: Rectangle, wantedCell: Float) {
        val cols = min(maxCells, ceil(view.width * 2 / wantedCell).toInt() + 1)
        val rows = min(maxCells, ceil(view.height * 2 / wantedCell).toInt() + 1)
        val newCell = max(view.width * 2 / (cols - 1), view.height * 2 / (rows - 1))
        val area = Rectangle(view.x + view.width / 2 - cols * newCell / 2, view.y + view.height / 2 - rows * newCell / 2,
            cols * newCell, rows * newCell)
        working = Concurrency.run("WorldTerrain") {
            val started = System.nanoTime()
            val a = ByteArray(cols * rows * 4)
            val b = ByteArray(cols * rows * 4)
            val c = ByteArray(cols * rows * 4)
            val heights = FloatArray(cols * rows)
            val kinds = BooleanArray(Kind.entries.size)
            val shares = FloatArray(Kind.entries.size)
            val alphas = FloatArray(Kind.entries.size)
            val r = KingdomLayout.hexRadius
            for (row in 0 until rows) {
                if (!isActive) return@run
                for (col in 0 until cols) {
                    heights[row * cols + col] = terrain.sample((area.x + (col + 0.5f) * newCell) / r,
                        (area.y + (row + 0.5f) * newCell) / r, shares)
                    passAlphas(shares, alphas)
                    val i = (row * cols + col) * 4
                    for (k in 0 until 4) {
                        a[i + k] = (alphas[k] * 255 + 0.5f).toInt().toByte()
                        b[i + k] = (alphas[k + 4] * 255 + 0.5f).toInt().toByte()
                    }
                    for (k in alphas.indices) if (alphas[k] > 0f) kinds[k] = true
                }
            }
            shade(heights, cols, rows, area, newCell, c)
            Log.debug("World terrain worked out for %dx%d cells in %d ms", cols, rows, (System.nanoTime() - started) / 1_000_000)
            launchOnGLThread {
                if (current !== this@WorldTerrainLayer) return@launchOnGLThread
                weightsA = upload(weightsA, cols, rows, a)
                weightsB = upload(weightsB, cols, rows, b)
                shading = upload(shading, cols, rows, c)
                covered.set(area)
                cell = newCell
                kinds.copyInto(present)
                working = null
                Gdx.graphics.requestRendering()
            }
        }
    }

    /** Into [out]: each cell's light and shade from the slope of [heights] (and broad lighter and darker patches on
     *  land, deeper sea darker), and where the textures show their turned copies */
    private fun shade(heights: FloatArray, cols: Int, rows: Int, area: Rectangle, cell: Float, out: ByteArray) {
        val r = KingdomLayout.hexRadius
        val step = 2 * cell / r
        for (row in 0 until rows) for (col in 0 until cols) {
            val i = row * cols + col
            val h = heights[i]
            val dhdx = (heights[row * cols + min(col + 1, cols - 1)] - heights[row * cols + max(col - 1, 0)]) / step
            val dhdy = (heights[min(row + 1, rows - 1) * cols + col] - heights[max(row - 1, 0) * cols + col]) / step
            val x = (area.x + (col + 0.5f) * cell) / r
            val y = (area.y + (row + 0.5f) * cell) / r
            var light = look.tone * lightOn(dhdx * reliefStrength, dhdy * reliefStrength)
            light *= if (h >= 0f) 1f + patchStrength * WorldTerrain.fractal(x / 7f, y / 7f, 31)
                     else 1f - 0.3f * WorldTerrain.smooth(-h, 0.1f, 0.5f)
            val turned = WorldTerrain.smooth(0.5f + 0.5f * WorldTerrain.fractal(x / 2.2f, y / 2.2f, 41), 0.35f, 0.65f)
            out[i * 4] = (light.coerceIn(0f, 2f) / 2 * 255 + 0.5f).toInt().toByte()
            out[i * 4 + 1] = (turned * 255 + 0.5f).toInt().toByte()
            out[i * 4 + 3] = -1
        }
    }

    private fun upload(old: Texture?, cols: Int, rows: Int, bytes: ByteArray): Texture {
        old?.dispose()
        val texture = Texture(GridData(cols, rows, bytes))
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        texture.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge)
        return texture
    }

    /** A grid of RGBA bytes as texture data the game makes again from its own bytes when a phone drops the app's
     *  graphics (owner 2026-12-14: a texture made from a plain Pixmap was lost and the terrain went see-through) */
    class GridData(private val cols: Int, private val rows: Int, private val bytes: ByteArray) : TextureData {
        private var prepared = false
        override fun getType() = TextureData.TextureDataType.Pixmap
        override fun isPrepared() = prepared
        override fun prepare() { prepared = true }
        override fun consumePixmap(): Pixmap = Pixmap(cols, rows, Pixmap.Format.RGBA8888).apply { pixels.put(bytes).position(0) }
        override fun disposePixmap() = true
        override fun consumeCustomData(target: Int) = throw GdxRuntimeException("GridData is pixmap data")
        override fun getWidth() = cols
        override fun getHeight() = rows
        override fun getFormat() = Pixmap.Format.RGBA8888
        override fun useMipMaps() = false
        override fun isManaged() = true
    }

    companion object {
        /** Map units one repeat of a terrain texture covers: three hexes, so its trees sit small beside the towns */
        const val terrainWidth = 450f
        /** Grid cells across one screen width */
        const val cellsAcross = 144f
        private const val maxCells = 400
        /** How strongly slopes catch light or shadow, and how much broad patches of land differ */
        private const val reliefStrength = 0.8f
        private const val patchStrength = 0.1f

        /** The file of each [Kind]'s texture in [look], as the skin build writes it */
        fun file(kind: Kind, look: WorldLook = WorldLook.Painted): String = "${look.terrainFolder}/" + kind.name.replace(Regex("(?<=[a-z])(?=[A-Z])"), "_").lowercase() + ".jpg"

        /** Each pass's opacity so that painting the kinds in order, each over the result so far, leaves each kind at its
         *  share of [shares]: a kind's share over the shares painted so far, itself included */
        fun passAlphas(shares: FloatArray, out: FloatArray) {
            var sum = 0f
            for (i in shares.indices) {
                sum += shares[i]
                out[i] = if (sum > 0f) (shares[i] / sum).coerceIn(0f, 1f) else 0f
            }
        }

        // the light comes from the top left and a little above (map y is up)
        private val light = floatArrayOf(-1f, 1f, 1.4f).let { v -> val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); FloatArray(3) { v[it] / n } }

        /** How bright ground sloping by ([dhdx], [dhdy]) (height per hex radius) is lit, flat ground 1: slopes facing
         *  the light brighter, their backs darker (owner 2026-12-11 "(in dark light)") */
        fun lightOn(dhdx: Float, dhdy: Float): Float {
            val length = sqrt(dhdx * dhdx + dhdy * dhdy + 1f)
            val lit = (-dhdx * light[0] - dhdy * light[1] + light[2]) / length
            return (1f + 1.2f * (lit - light[2])).coerceIn(0.7f, 1.3f)
        }

        /** The worked-out grid no longer serves: the view left it, or zoomed so far its cells are much too big or small */
        fun needsRefresh(covered: Rectangle, cell: Float, view: Rectangle, wantedCell: Float): Boolean {
            if (cell <= 0f) return true
            if (view.x < covered.x || view.y < covered.y || view.x + view.width > covered.x + covered.width ||
                view.y + view.height > covered.y + covered.height) return true
            val ratio = wantedCell / cell
            return ratio > 1.8f || ratio < 1 / 1.8f
        }

        private var current: WorldTerrainLayer? = null
        /** The app the shared textures, shader and batch below were made for */
        private var madeFor: Any? = null
        private var loaded: Array<Texture>? = null
        /** The look [loaded] (or [loading]) is for: another one lets them go */
        private var loadedLook = WorldLook.Painted
        /** Reading the paintings, off the drawing thread */
        private var loading: Job? = null
        /** Goes up each time the textures are let go: paintings read for an earlier one are dropped */
        private var generation = 0
        private var failed = false
        private var program: ShaderProgram? = null
        private var batch: SpriteBatch? = null
        private fun plainBatch(): SpriteBatch = batch ?: SpriteBatch(8).also { batch = it }

        /** Android can start the game again in the same process, with new graphics: what was made for the [app]
         *  before is dropped unused (disposing it could free the new app's objects with the same numbers) and made
         *  again when next drawn. True when it was dropped */
        fun forgetIfNewApp(app: Any): Boolean {
            val before = madeFor
            madeFor = app
            if (before == null || before === app) return false
            loaded = null
            loading = null
            generation++
            program = null
            batch = null
            failed = false
            current = null
            return true
        }

        fun loadGeneration() = generation
        fun hasTextures() = loaded != null

        /** Lets the terrain paintings (about 43 MB of graphics memory), the shader and the batch go, and the current
         *  map's grids: the world screen was left (owner 2026-12-14, "reduce CPU or RAM on legacy phones"). They load
         *  again when the terrain is next drawn, the plain meadow showing meanwhile */
        fun releaseShared() {
            if (forgetIfNewApp(Gdx.app)) return   // they were the old app's, gone with it
            generation++
            loading?.cancel()
            loading = null
            loaded?.forEach { it.dispose() }
            loaded = null
            program?.dispose()
            program = null
            batch?.dispose()
            batch = null
            failed = false
            current?.letGo()
        }

        /** On the drawing thread: makes the paintings [pixmaps] (one per [Kind], in order) into textures, unless they
         *  were let go since they were asked for in generation [asked]. The textures read their files again if the
         *  phone drops the app's graphics */
        fun installTextures(pixmaps: List<Pixmap>, asked: Int, look: WorldLook = WorldLook.Painted): Boolean {
            if (asked != generation) {
                pixmaps.forEach { it.dispose() }
                return false
            }
            loaded = Kind.entries.mapIndexed { i, kind ->
                Texture(FileTextureData(Gdx.files.internal(file(kind, look)), pixmaps[i], null, true)).apply {
                    setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
                    setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat)
                }
            }.toTypedArray()
            loading = null
            return true
        }

        /** The paintings, or null while they are read off the drawing thread (a few hundred ms on an old phone) */
        private fun textures(look: WorldLook): Array<Texture>? {
            if (look != loadedLook) {
                // the tileset changed: the other look's paintings go, this one's are read
                generation++
                loading?.cancel()
                loading = null
                loaded?.forEach { it.dispose() }
                loaded = null
                failed = false
                loadedLook = look
            }
            if (loaded != null || failed || loading != null) return loaded
            val asked = generation
            loading = Concurrency.run("WorldTerrainTextures") {
                val pixmaps = ArrayList<Pixmap>()
                try {
                    for (kind in Kind.entries) {
                        if (!isActive) break
                        pixmaps += Pixmap(Gdx.files.internal(file(kind, look)))
                    }
                } catch (e: Exception) {
                    Log.error("World terrain textures missing", e)
                    pixmaps.forEach { it.dispose() }
                    Gdx.app.postRunnable { if (asked == generation) { failed = true; loading = null } }
                    return@run
                }
                if (!isActive) {
                    pixmaps.forEach { it.dispose() }
                    return@run
                }
                // not tied to this job, so the pixmaps are let go even if it is cancelled meanwhile
                Gdx.app.postRunnable { if (installTextures(pixmaps, asked, look)) Gdx.graphics.requestRendering() }
            }
            return null
        }

        private fun shader(): ShaderProgram? {
            if (program != null || failed) return program
            val compiled = ShaderProgram(vertexShader, fragmentShader)
            if (!compiled.isCompiled) {
                Log.error("World terrain shader: ${compiled.log}")
                failed = true
                compiled.dispose()
                return null
            }
            program = compiled
            return program
        }

        private val vertexShader = """
            attribute vec4 ${ShaderProgram.POSITION_ATTRIBUTE};
            attribute vec4 ${ShaderProgram.COLOR_ATTRIBUTE};
            attribute vec2 ${ShaderProgram.TEXCOORD_ATTRIBUTE}0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_texCoords;
            void main() {
                v_color = ${ShaderProgram.COLOR_ATTRIBUTE};
                v_color.a = v_color.a * (255.0/254.0);
                v_texCoords = ${ShaderProgram.TEXCOORD_ATTRIBUTE}0;
                gl_Position = u_projTrans * ${ShaderProgram.POSITION_ATTRIBUTE};
            }
        """.trimIndent()

        private val fragmentShader = """
            #ifdef GL_ES
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            #endif
            varying vec4 v_color;
            varying vec2 v_texCoords;
            uniform sampler2D u_texture;
            uniform sampler2D u_weights;
            uniform sampler2D u_shade;
            uniform vec4 u_mask;
            uniform vec2 u_weightsOrigin;
            uniform vec2 u_weightsScale;
            void main() {
                vec2 at = (v_texCoords - u_weightsOrigin) * u_weightsScale;
                float alpha = dot(texture2D(u_weights, at), u_mask);
                vec4 shade = texture2D(u_shade, at);
                // the texture mixed with a turned, larger copy of itself where the noise says, so its repeats do not show
                vec2 turned = mat2(0.8, -0.6, 0.6, 0.8) * v_texCoords * 0.71 + vec2(0.37, 0.11);
                vec3 colour = mix(texture2D(u_texture, v_texCoords).rgb, texture2D(u_texture, turned).rgb, shade.g);
                gl_FragColor = vec4(colour * shade.r * 2.0, alpha * v_color.a);
            }
        """.trimIndent()
    }
}
