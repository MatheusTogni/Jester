package com.jester.app.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/** Arrastar para baixo encolhe a tela; passando do ponto, ela desce e [onClosed] é chamado. */
@SuppressLint("ViewConstructor")
class DragDownLayout(context: Context, private val onClosed: () -> Unit) : FrameLayout(context) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocity: VelocityTracker? = null
    private var animator: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var closing = false
    private var offset = 0f

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (closing) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(event)
            MotionEvent.ACTION_MOVE -> return track(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> recycle()
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (closing) return true
        when (event.actionMasked) {
            // Aqui só chega o toque que nenhum botão ou capa quis.
            MotionEvent.ACTION_DOWN -> Unit
            MotionEvent.ACTION_MOVE -> if (track(event)) move((event.y - downY - slop).coerceAtLeast(0f))
            MotionEvent.ACTION_UP -> {
                if (dragging) release(event)
                recycle()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) slideTo(0f)
                recycle()
            }
        }
        return true
    }

    private fun begin(event: MotionEvent) {
        recycle()
        dragging = false
        downX = event.x
        downY = event.y
        velocity = VelocityTracker.obtain().apply { addMovement(event) }
    }

    /** Só vale o gesto claramente para baixo; para o lado, quem responde é a troca de música. */
    private fun track(event: MotionEvent): Boolean {
        velocity?.addMovement(event)
        if (!dragging) {
            val dy = event.y - downY
            dragging = dy > slop && dy > abs(event.x - downX) * 1.5f
            if (dragging) animator?.cancel()
        }
        return dragging
    }

    private fun release(event: MotionEvent) {
        val speed = velocity?.run {
            addMovement(event)
            computeCurrentVelocity(1000)
            yVelocity
        } ?: 0f
        val fling = context.dpf(900f)
        val close = speed > fling || (offset > height * 0.22f && speed > -fling)
        slideTo(if (close) height.toFloat() else 0f)
    }

    private fun recycle() {
        velocity?.recycle()
        velocity = null
    }

    private fun move(value: Float) {
        offset = value
        val page = getChildAt(0) ?: return
        val part = if (height > 0) (value / height).coerceIn(0f, 1f) else 0f
        page.pivotX = page.width / 2f
        page.pivotY = 0f
        page.translationY = value
        page.scaleX = 1f - 0.15f * part
        page.scaleY = page.scaleX
        (page.background as? GradientDrawable)?.cornerRadius = context.dpf(32f) * (part * 8).coerceAtMost(1f)
        // Escurece a lista atrás, clareando conforme o player desce.
        setBackgroundColor(if (value == 0f) Color.TRANSPARENT else Color.argb((150 * (1 - part)).toInt(), 0, 0, 0))
    }

    private fun slideTo(target: Float) {
        closing = target > 0f
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { move(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (closing) onClosed()
                }
            })
            start()
        }
    }
}
