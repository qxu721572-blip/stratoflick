package stratoflick

import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.khronos.webgl.Uint8ClampedArray
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.ImageData
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import kotlin.js.Date
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Browser implementation of [Platform]: WebAudio, localStorage, BroadcastChannel. */
class BrowserPlatform : Platform {
    private var ctx: dynamic = null
    private var master: dynamic = null
    private val sfx = HashMap<Sfx, dynamic>()
    private val music = HashMap<Music, dynamic>()
    private val pcmSfx = HashMap<Sfx, FloatArray>()
    private val pcmMusic = HashMap<Music, FloatArray>()
    private var current: Music? = null
    private var musicSrc: dynamic = null
    private var musicGain: dynamic = null
    private var wanted: Music? = null
    private var muted = false
    private val channel: dynamic = try {
        js("new BroadcastChannel('stratoflick')")
    } catch (e: Throwable) {
        null
    }
    private var seq = 0
    private val dayOverride: Int? = URL(window.location.href).searchParams.get("day")?.toIntOrNull()

    /** Synthesizes all audio up front (pure math, no files). */
    fun prepareAudio() {
        for (s in Sfx.entries) pcmSfx[s] = Audio.renderSfx(s)
        for (m in Music.entries) pcmMusic[m] = Audio.renderMusic(m)
    }

    /** Browsers only allow audio after a user gesture. */
    fun unlockAudio() {
        if (ctx != null) {
            if (ctx.state == "suspended") ctx.resume()
            return
        }
        try {
            val c: dynamic = js("new (window.AudioContext || window.webkitAudioContext)()")
            ctx = c
            master = c.createGain()
            master.gain.value = if (muted) 0.0 else 0.8
            master.connect(c.destination)
            for ((k, v) in pcmSfx) sfx[k] = toBuffer(v)
            for ((k, v) in pcmMusic) music[k] = toBuffer(v)
            wanted?.let { startMusic(it) }
        } catch (e: Throwable) {
            console.warn("Audio unavailable", e)
        }
    }

    private fun toBuffer(pcm: FloatArray): dynamic {
        val buf = ctx.createBuffer(1, pcm.size, SAMPLE_RATE)
        buf.copyToChannel(pcm, 0)
        return buf
    }

    override fun now(): Double = Date.now()

    override fun today(): Int {
        dayOverride?.let { return it }
        val d = Date()
        return d.getFullYear() * 10000 + (d.getMonth() + 1) * 100 + d.getDate()
    }

    override fun load(key: String): String? = try {
        localStorage.getItem(key)
    } catch (e: Throwable) {
        null
    }

    override fun save(key: String, value: String) {
        try {
            localStorage.setItem(key, value)
        } catch (e: Throwable) {
            console.warn("Storage failed", e)
        }
    }

    override fun broadcast(msg: String) {
        try {
            channel?.postMessage(msg)
        } catch (_: Throwable) {
        }
        // storage events reach other windows even where BroadcastChannel is unavailable (e.g. file:// pages)
        save(Keys.LIVE, "${seq++}#$msg")
    }

    override fun play(s: Sfx, vol: Float, rate: Float) {
        val c = ctx ?: return
        val buf = sfx[s] ?: return
        val src = c.createBufferSource()
        src.buffer = buf
        src.playbackRate.value = rate
        val g = c.createGain()
        g.gain.value = vol * 0.9
        src.connect(g); g.connect(master)
        src.start()
    }

    override fun music(m: Music?) {
        wanted = m
        if (ctx == null) return
        if (m == current) return
        stopMusic()
        if (m != null) startMusic(m)
    }

    private fun stopMusic() {
        val src = musicSrc ?: return
        val g = musicGain
        val t = ctx.currentTime as Double
        g.gain.setValueAtTime(g.gain.value, t)
        g.gain.linearRampToValueAtTime(0.0, t + 0.25)
        src.stop(t + 0.3)
        musicSrc = null
        current = null
    }

    private fun startMusic(m: Music) {
        val c = ctx ?: return
        val src = c.createBufferSource()
        src.buffer = music[m]
        src.loop = m != Music.RESULTS
        val g = c.createGain()
        g.gain.value = 0.55
        src.connect(g); g.connect(master)
        src.start()
        musicSrc = src
        musicGain = g
        current = m
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        master?.gain?.value = if (muted) 0.0 else 0.8
    }

    override fun openBoard() {
        val base = window.location.href.substringBefore('#')
        window.open("$base#board", "stratoflick-board", "popup,width=1280,height=720")
    }

    override fun download(name: String, text: String) {
        val blob = Blob(arrayOf(text), BlobPropertyBag(type = "text/csv"))
        val a = document.createElement("a") as HTMLAnchorElement
        a.href = URL.createObjectURL(blob)
        a.download = name
        document.body?.appendChild(a)
        a.click()
        a.remove()
    }

    override fun fullscreen() {
        val d: dynamic = document
        if (d.fullscreenElement == null) d.documentElement.requestFullscreen() else d.exitFullscreen()
    }

    fun listen(onMessage: (String) -> Unit) {
        channel?.onmessage = { e: dynamic -> onMessage(e.data as String) }
        var last = -1
        window.addEventListener(
            "storage",
            { e: Event ->
                val se: dynamic = e
                when (se.key as String?) {
                    Keys.LIVE -> {
                        val v = se.newValue as String? ?: return@addEventListener
                        val n = v.substringBefore('#').toIntOrNull() ?: return@addEventListener
                        if (n != last && channel == null) onMessage(v.substringAfter('#'))
                        last = n
                    }

                    Keys.BOARD -> onMessage("reset")
                }
            }
        )
    }
}

/** Scales the 384x216 framebuffer to the window with crisp pixels. */
class Screen(private val canvas: HTMLCanvasElement) {
    private val ctx = canvas.getContext("2d") as CanvasRenderingContext2D
    private val back = document.createElement("canvas") as HTMLCanvasElement
    private val backCtx: CanvasRenderingContext2D
    var scale = 1.0
        private set
    var offX = 0.0
        private set
    var offY = 0.0
        private set

    init {
        back.width = W; back.height = H
        backCtx = back.getContext("2d") as CanvasRenderingContext2D
        resize()
        window.addEventListener("resize", { resize() })
    }

    fun resize() {
        val dpr = window.devicePixelRatio
        val cw = window.innerWidth
        val ch = window.innerHeight
        canvas.width = (cw * dpr).toInt()
        canvas.height = (ch * dpr).toInt()
        canvas.style.width = "${cw}px"
        canvas.style.height = "${ch}px"
        val fit = min(canvas.width.toDouble() / W, canvas.height.toDouble() / H)
        scale = if (fit >= 1) max(1.0, floor(fit)).let { if (fit - it < 0.35) it else fit } else fit
        offX = floor((canvas.width - W * scale) / 2)
        offY = floor((canvas.height - H * scale) / 2)
    }

    fun present(b: Bitmap) {
        val bytes = Uint8ClampedArray(b.px.asDynamic().buffer, 0, W * H * 4)
        backCtx.putImageData(ImageData(bytes, W, H), 0.0, 0.0)
        ctx.asDynamic().imageSmoothingEnabled = false
        ctx.fillStyle = "#06050f"
        ctx.fillRect(0.0, 0.0, canvas.width.toDouble(), canvas.height.toDouble())
        ctx.drawImage(back, offX, offY, W * scale, H * scale)
    }

    /** Window coordinates to internal pixels (sub-pixel precision kept for fair hit tests). */
    fun toGame(e: MouseEvent): Pair<Float, Float> {
        val r = canvas.getBoundingClientRect()
        val dpr = window.devicePixelRatio
        val x = ((e.clientX - r.left) * dpr - offX) / scale
        val y = ((e.clientY - r.top) * dpr - offY) / scale
        return x.toFloat() to y.toFloat()
    }
}

fun main() {
    window.onload = { boot() }
}

private fun boot() {
    val canvas = document.getElementById("game") as HTMLCanvasElement
    val screen = Screen(canvas)
    val platform = BrowserPlatform()
    val loading = document.getElementById("loading")
    val boardMode = window.location.hash == "#board"
    val hook: dynamic = js("({})")
    window.asDynamic().__stratoflick = hook

    if (boardMode) {
        document.title = "STRATOFLICK - Booth Board"
        val app = BoardApp(platform)
        platform.listen { app.message(it) }
        loading?.remove()
        var last = platform.now()
        fun loop(t: Double) {
            val now = platform.now()
            app.frame(now - last)
            last = now
            screen.present(app.screen)
            window.requestAnimationFrame(::loop)
        }
        window.requestAnimationFrame(::loop)
        hook.mode = "board"
        return
    }

    // Let the "loading" text paint before synthesizing the soundtrack.
    window.setTimeout(
        {
            platform.prepareAudio()
            loading?.remove()
            val app = App(platform)
            hook.mode = "game"
            hook.state = { app.state.name }
            hook.meters = { app.run?.meters ?: -1 }
            hook.phase = { app.run?.phase?.name ?: "" }
            hook.entries = { app.board.entries.size }
            hook.target = {
                val r = app.run
                val t = r?.targets?.firstOrNull()
                if (r != null && r.phase == Phase.TRACK && r.inPlay) arrayOf(r.cometX, r.cometY)
                else if (t != null && t.kind != Kind.STORM) arrayOf(t.x, t.y) else null
            }
            hook.toScreen = { x: Double, y: Double ->
                arrayOf(
                    screen.offX / window.devicePixelRatio + x * screen.scale / window.devicePixelRatio,
                    screen.offY / window.devicePixelRatio + y * screen.scale / window.devicePixelRatio
                )
            }

            canvas.addEventListener(
                "pointermove",
                { e: Event ->
                    val (x, y) = screen.toGame(e as MouseEvent); app.pointerMove(x, y)
                }
            )
            canvas.addEventListener(
                "pointerdown",
                { e: Event ->
                    val me = e as MouseEvent
                    if (me.button.toInt() != 0) return@addEventListener
                    platform.unlockAudio()
                    val (x, y) = screen.toGame(me)
                    app.pointerDown(x, y)
                    e.preventDefault()
                }
            )
            canvas.addEventListener("contextmenu", { e: Event -> e.preventDefault() })
            window.addEventListener(
                "keydown",
                { e: Event ->
                    val ke = e as KeyboardEvent
                    platform.unlockAudio()
                    val k = if (ke.ctrlKey && ke.shiftKey && ke.key.lowercase() == "o") "O+" else ke.key
                    if (k == "F2" || k == " " || k == "Backspace" || k == "O+") e.preventDefault()
                    app.key(k)
                }
            )
            // Keep the booth display awake.
            try {
                window.navigator.asDynamic().wakeLock?.request("screen")
            } catch (_: Throwable) {
            }

            var last = platform.now()
            fun loop(t: Double) {
                val now = platform.now()
                app.frame(now - last)
                last = now
                screen.present(app.screen)
                window.requestAnimationFrame(::loop)
            }
            window.requestAnimationFrame(::loop)
        },
        30
    )
}
