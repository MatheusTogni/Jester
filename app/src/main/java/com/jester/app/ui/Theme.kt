package com.jester.app.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.jester.app.R

/** Cores do ícone: verdes do fundo, rosa do chapéu, dourado dos guizos e o contorno escuro. */
object Palette {
    val NIGHT = 0xFF04352F.toInt()
    val SURFACE = 0xFF07463E.toInt()
    val GREEN_DEEP = 0xFF045D52.toInt()
    val GREEN = 0xFF0B7A66.toInt()
    val MINT = 0xFF73BDB0.toInt()
    val PINK = 0xFFD81467.toInt()
    val PINK_LIGHT = 0xFFFF5B9C.toInt()
    val GOLD = 0xFFFFB944.toInt()
    val INK = 0xFF020814.toInt()
    val WHITE = 0xFFFFFFFF.toInt()
    val MUTED = 0xFFA5D3C8.toInt()
}

/** Pesos da Nunito, a fonte do app (arquivos em res/font). */
enum class Weight(val res: Int) {
    MEDIUM(R.font.nunito_medium),
    SEMIBOLD(R.font.nunito_semibold),
    BOLD(R.font.nunito_bold),
    EXTRABOLD(R.font.nunito_extrabold),
    BLACK(R.font.nunito_black)
}

private val fonts = HashMap<Weight, Typeface>()

fun Context.font(weight: Weight): Typeface = fonts.getOrPut(weight) { resources.getFont(weight.res) }

const val CARD_RADIUS = 20f
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
const val INPUT_TEXT = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun rounded(color: Int, radius: Float, strokeColor: Int? = null, strokeWidth: Int = 0) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (strokeColor != null) setStroke(strokeWidth, strokeColor)
    }

fun ripple(base: Drawable, rippleColor: Int = 0x33FFFFFF) =
    RippleDrawable(ColorStateList.valueOf(rippleColor), base, null)

fun gradient(radius: Float, vararg colors: Int) =
    GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = radius }

/** Encolhe um pouco a view enquanto ela está pressionada. */
fun pressScale(): StateListAnimator {
    fun scaleTo(v: Float) = AnimatorSet().apply {
        playTogether(
            ObjectAnimator.ofFloat<View>(null, View.SCALE_X, v),
            ObjectAnimator.ofFloat<View>(null, View.SCALE_Y, v)
        )
        duration = 90
    }
    return StateListAnimator().apply {
        addState(intArrayOf(android.R.attr.state_pressed), scaleTo(0.94f))
        addState(intArrayOf(), scaleTo(1f))
    }
}

fun lp(
    width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
    height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
    weight: Float = 0f
) = LinearLayout.LayoutParams(width, height, weight)

fun LinearLayout.LayoutParams.margins(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
    apply { setMargins(l, t, r, b) }

fun Context.text(value: String, size: Float = 15f, color: Int = Palette.WHITE, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = font(if (bold) Weight.EXTRABOLD else Weight.MEDIUM)
    }

fun Context.vertical(padding: Int = 0) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(padding, padding, padding, padding)
}

fun Context.horizontal() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.card(): LinearLayout = vertical(dp(16)).apply {
    background = rounded(Palette.SURFACE, dpf(CARD_RADIUS))
}

enum class BtnStyle { PRIMARY, SECONDARY, GHOST }

fun Context.button(label: String, style: BtnStyle = BtnStyle.PRIMARY, onClick: () -> Unit): TextView =
    TextView(this).apply {
        text = label
        textSize = 15f
        typeface = font(Weight.EXTRABOLD)
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(11), dp(16), dp(11))
        val radius = dpf(24f)
        background = ripple(
            when (style) {
                BtnStyle.PRIMARY -> gradient(radius, Palette.PINK, 0xFFE8327D.toInt())
                BtnStyle.SECONDARY -> rounded(Palette.GREEN, radius)
                BtnStyle.GHOST -> rounded(0, radius)
            }
        )
        setTextColor(if (style == BtnStyle.GHOST) Palette.MUTED else Palette.WHITE)
        stateListAnimator = pressScale()
        setOnClickListener { onClick() }
    }

fun Context.iconButton(res: Int, description: String, padding: Int = 12, tint: Int = Palette.WHITE, onClick: () -> Unit) =
    ImageView(this).apply {
        setImageResource(res)
        contentDescription = description
        imageTintList = ColorStateList.valueOf(tint)
        val p = dp(padding)
        setPadding(p, p, p, p)
        background = ripple(rounded(0, dpf(40f)))
        stateListAnimator = pressScale()
        setOnClickListener { onClick() }
    }

fun Context.input(hint: String, value: String = ""): EditText = EditText(this).apply {
    this.hint = hint
    setText(value)
    setSelection(value.length)
    inputType = INPUT_TEXT
    isSingleLine = true
    textSize = 16f
    typeface = font(Weight.SEMIBOLD)
    setTextColor(Palette.WHITE)
    setHintTextColor(Palette.MINT)
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), rounded(Palette.NIGHT, dpf(16f), Palette.GOLD, dp(2)))
        addState(intArrayOf(), rounded(Palette.NIGHT, dpf(16f), Palette.GREEN, dp(2)))
    }
    setPadding(dp(14), dp(11), dp(14), dp(11))
}

fun Context.dialogBuilder(): AlertDialog.Builder = AlertDialog.Builder(this, R.style.AppDialog)

fun Context.confirm(title: String, message: String, okLabel: String, onOk: () -> Unit) {
    dialogBuilder()
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton(okLabel) { _, _ -> onOk() }
        .setNegativeButton("Cancelar", null)
        .show()
}

/** Pede um nome (playlist nova ou renomeada). */
fun Context.promptName(title: String, okLabel: String, value: String = "", onOk: (String) -> Unit) {
    val field = input("Nome da playlist", value)
    val box = vertical().apply {
        setPadding(dp(24), dp(12), dp(24), 0)
        addView(field, lp())
    }
    val dialog = dialogBuilder().setTitle(title).setView(box)
        .setPositiveButton(okLabel, null)
        .setNegativeButton("Cancelar", null)
        .create()
    dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = field.text.toString().trim()
            if (name.isEmpty()) {
                field.error = "Informe um nome"
            } else {
                dialog.dismiss()
                onOk(name)
            }
        }
    }
    dialog.show()
}

fun duration(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun songCount(n: Int) = if (n == 1) "1 música" else "$n músicas"

/** Botão redondo com o andamento da música desenhado em volta. */
class RingButton(context: Context) : ImageView(context) {
    private val stroke = context.dpf(2.5f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }

    /** De 0 a 1. */
    var progress = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = minOf(width, height) / 2f - stroke
        val cx = width / 2f
        val cy = height / 2f
        paint.color = Palette.GREEN
        canvas.drawCircle(cx, cy, r, paint)
        paint.color = Palette.GOLD
        canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * progress.coerceIn(0f, 1f), false, paint)
    }
}

/** Losangos de arlequim, como no fundo do ícone. */
class HarlequinDrawable(private val base: Int, private val diamond: Int, private val tile: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.save()
        canvas.clipRect(b)
        canvas.drawColor(base)
        paint.color = diamond
        val halfW = tile / 2
        val halfH = tile * 0.7f
        path.reset()
        var y = b.top.toFloat()
        while (y < b.bottom + halfH) {
            var x = b.left.toFloat()
            while (x < b.right + halfW) {
                path.moveTo(x, y - halfH)
                path.lineTo(x + halfW, y)
                path.lineTo(x, y + halfH)
                path.lineTo(x - halfW, y)
                path.close()
                x += tile
            }
            y += halfH * 2
        }
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit

    @Deprecated("Exigido por Drawable")
    override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}
