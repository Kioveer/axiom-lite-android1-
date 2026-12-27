package com.kioveer.axiomlite

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.webkit.WebView

class PassThroughWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : WebView(context, attrs, defStyleAttr) {

    @Volatile
    var modalOpen: Boolean = true

    @Volatile
    private var interactiveRects: List<RectF> = emptyList()

    private var handlingGesture: Boolean = false

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
    }

    fun updateInteractiveRects(rectsDp: List<RectF>) {
        val density = resources.displayMetrics.density
        interactiveRects = rectsDp.map { r ->
            RectF(
                r.left * density,
                r.top * density,
                r.right * density,
                r.bottom * density
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (modalOpen) {
            handlingGesture = true
            return super.onTouchEvent(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val y = event.y
                val hit = interactiveRects.any { it.contains(x, y) }
                handlingGesture = hit
                return if (hit) super.onTouchEvent(event) else false
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                return if (handlingGesture) super.onTouchEvent(event) else false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasHandling = handlingGesture
                handlingGesture = false
                return if (wasHandling) super.onTouchEvent(event) else false
            }
        }
        return if (handlingGesture) super.onTouchEvent(event) else false
    }
}
