package com.darwishtech.caller

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.media.AudioManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The small card over the phone's own call screen. Built from plain views, because it lives in a
 * window of its own with no activity behind it. Use from the main thread only.
 */
class CallerCard(private val app: CallerApp) {
    private val windows = app.getSystemService(WindowManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    private var window: FrameLayout? = null
    private var number = ""
    private var watcher: Job? = null

    fun show(number: String, preview: Boolean = false) {
        close()
        if (!Settings.canDrawOverlays(app)) return
        this.number = number
        val frame = FrameLayout(app).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        frame.addView(build(Look.LOADING, null))
        @Suppress("DEPRECATION") // The only way for an overlay to stay visible when the phone rings while locked.
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        val params = WindowManager.LayoutParams(MATCH_PARENT, WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.CENTER
        try {
            windows.addView(frame, params)
        } catch (_: WindowManager.BadTokenException) {
            return // The permission was withdrawn a moment ago.
        }
        window = frame
        watcher = app.scope.launch {
            if (preview) delay(PREVIEW_MS) else waitForRingingToEnd()
            close()
        }
    }

    fun isShowing(number: String) = window != null && number == this.number

    fun update(number: String, caller: Caller) = replace(number, Look.of(caller), caller)

    fun fail(number: String, failure: Failure) = replace(number, Look.of(failure), null)

    private fun replace(number: String, look: Look, caller: Caller?) {
        val frame = window ?: return
        if (number != this.number) return // A newer call has taken the card over.
        frame.removeAllViews()
        frame.addView(build(look, caller))
    }

    fun close() {
        watcher?.cancel()
        watcher = null
        window?.let(windows::removeViewImmediate)
        window = null
    }

    /**
     * The audio mode shows whether the phone is ringing without asking for the phone permission.
     * On a silent phone it may never change, so the wait also has an upper limit.
     */
    private suspend fun waitForRingingToEnd() {
        var rang = false
        repeat(MAX_RING_SECONDS * 2) {
            val ringing = audio.mode == AudioManager.MODE_RINGTONE
            if (rang && !ringing) return
            rang = rang || ringing
            delay(500)
        }
    }

    private enum class Look(val badge: String, val background: String, val dark: Boolean) {
        LOADING("ثانية واحدة", "#DCE6E5", false),
        PERSON("شخص متأكد من رقمه", "#6FDACB", false),
        BUSINESS("نشاط موثق", "#1034A6", true),
        SCAM("خطر عالي", "#B42318", true),
        UNKNOWN("مش مسجل عندك", "#DCE6E5", false),
        OFFLINE("مفيش اتصال بالسيرفر", "#DCE6E5", false),
        SERVER("السيرفر فيه مشكلة", "#DCE6E5", false),
        SIGNED_OUT("محتاج تسجّل دخول", "#DCE6E5", false),
        LIMIT("وصلت لحد البحث", "#DCE6E5", false);

        companion object {
            fun of(failure: Failure) = when (failure) {
                Failure.OFFLINE -> OFFLINE
                Failure.SERVER -> SERVER
                Failure.SIGNED_OUT -> SIGNED_OUT
                Failure.LIMIT -> LIMIT
            }

            fun of(caller: Caller) = when (caller.kind) {
                Kind.PERSON -> PERSON
                Kind.BUSINESS -> BUSINESS
                Kind.SCAM -> SCAM
                Kind.UNKNOWN -> UNKNOWN
            }
        }
    }

    private fun build(look: Look, caller: Caller?): View {
        val foreground = if (look.dark) Color.WHITE else INK
        val title = caller?.title ?: if (look == Look.LOADING) "بندوّر على الرقم" else "مقدرناش نعرف مين"
        val note = when (look) {
            Look.PERSON -> if (caller?.card == null) "مش مسجل عندك. هو اللي كاتب اسمه بنفسه." else "مش مسجل عندك. هو اللي كاتب البيانات دي بنفسه."
            Look.BUSINESS -> "راجعنا النشاط ورقمه."
            Look.SCAM -> "عدد اللي بلغوا عنه: ${caller?.reporters}"
            Look.UNKNOWN -> "صاحب الرقم مش على التطبيق."
            Look.OFFLINE, Look.SERVER -> "بنحاول تاني طول ما الموبايل بيرن."
            Look.SIGNED_OUT -> "افتح التطبيق وسجّل دخولك عشان الأسماء تظهر."
            Look.LIMIT -> "جرّب تاني بعد شوية."
            Look.LOADING -> null
        }
        val box = when {
            look == Look.SCAM -> caller?.complaint?.let { "أكتر بلاغ عنه" to it.warning }
            else -> caller?.reason?.let { "سبب المكالمة" to it }
        }

        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor(look.background), 24f)
            elevation = dp(12f).toFloat()
            setPadding(dp(20f), dp(10f), dp(20f), dp(20f))
        }
        val top = LinearLayout(app).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(look.badge, 16f, foreground, semibold), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        top.addView(
            text("✕", 20f, foreground, semibold).apply {
                gravity = Gravity.CENTER
                contentDescription = "اقفل الكارت"
                setOnClickListener { close() }
            },
            LinearLayout.LayoutParams(dp(48f), dp(48f)).apply { marginEnd = -dp(12f) },
        )
        card.addView(top)
        val picture = caller?.card?.photo?.let(::decodePhoto)
        val names = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        val titleSize = if (picture != null) 28f else if (look.dark || look == Look.PERSON) 34f else 26f
        names.addView(text(title, titleSize, foreground, display).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        listOfNotNull(caller?.card?.job, caller?.card?.company).joinToString("، ").takeIf { it.isNotEmpty() }?.let {
            names.addView(text(it, 17f, foreground, semibold).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        }
        val who = LinearLayout(app).apply { gravity = Gravity.CENTER_VERTICAL }
        if (picture != null) {
            val image = ImageView(app).apply {
                setImageDrawable(RoundedBitmapDrawableFactory.create(resources, picture).apply { isCircular = true })
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "صورة المتصل"
            }
            who.addView(image, LinearLayout.LayoutParams(dp(76f), dp(76f)).apply { marginEnd = dp(14f) })
        }
        who.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        card.addView(who)
        card.addView(text(Phones.pretty(number, app.store.country), 17f, foreground, semibold).apply { textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_START })
        note?.let { card.addView(text(it, 15f, foreground, regular)) }
        box?.let { (label, body) ->
            val panel = LinearLayout(app).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(Color.WHITE, 14f)
                setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            }
            panel.addView(text(label, 14f, MUTED, semibold))
            panel.addView(text(body, 18f, INK, semibold).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END })
            card.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14f) })
        }
        if (look == Look.SCAM) {
            val button = text("بلّغ أو احظر الرقم", 17f, foreground, semibold).apply {
                gravity = Gravity.CENTER
                background = rounded(Color.TRANSPARENT, 14f).apply { setStroke(dp(2f), foreground) }
                setOnClickListener {
                    val target = this@CallerCard.number
                    close()
                    app.startActivity(MainActivity.showNumber(app, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            card.addView(button, LinearLayout.LayoutParams(MATCH_PARENT, dp(52f)).apply { topMargin = dp(12f) })
        }
        // The margin leaves room for the shadow.
        return FrameLayout(app).apply {
            clipToPadding = false
            setPadding(dp(12f), dp(12f), dp(12f), dp(24f))
            addView(card, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private val regular by lazy { app.resources.getFont(R.font.plex_regular) }
    private val semibold by lazy { app.resources.getFont(R.font.plex_semibold) }
    private val display by lazy {
        val font = Font.Builder(app.resources, R.font.alexandria).setFontVariationSettings("'wght' 800").build()
        Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build()).build()
    }

    private fun text(value: String, size: Float, color: Int, font: Typeface) = TextView(app).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = font
        textDirection = View.TEXT_DIRECTION_RTL
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Float) = (value * app.resources.displayMetrics.density).toInt()

    private companion object {
        val INK = Color.parseColor("#0B2A2E")
        val MUTED = Color.parseColor("#48626A")
        const val MAX_RING_SECONDS = 60
        const val PREVIEW_MS = 8_000L
    }
}
