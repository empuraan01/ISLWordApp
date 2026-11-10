package com.example.islwordapp.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.example.islwordapp.R
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.sign

/**
 * Draws a rectangular letter grid, centred in the view, and lets the user
 * drag across a straight line of cells to select a word. Reports the path
 * on release; the caller decides whether it matches a placed word and calls
 * [markFound], [markDecoy] or [flashWrong].
 */
class WordSearchGridView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    constructor(context: Context) : this(context, null)

    var onSelectionFinished: ((List<Pair<Int, Int>>) -> Unit)? = null

    private var grid: WordSearchGrid? = null
    private val foundCells = mutableSetOf<Pair<Int, Int>>()
    private val decoyCells = mutableSetOf<Pair<Int, Int>>()
    private var wrongCells: Set<Pair<Int, Int>> = emptySet()

    private var startCell: Pair<Int, Int>? = null
    private var currentPath: List<Pair<Int, Int>> = emptyList()

    private val clearWrong = Runnable {
        wrongCells = emptySet()
        invalidate()
    }

    private fun fill(colorRes: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, colorRes)
    }

    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val cellPaint = fill(R.color.grid_cell)
    private val pathPaint = fill(R.color.grid_path)
    private val foundPaint = fill(R.color.grid_found)
    private val decoyPaint = fill(R.color.grid_decoy)
    private val wrongPaint = fill(R.color.grid_wrong)

    private val gap = 2f * resources.displayMetrics.density
    private val corner = 6f * resources.displayMetrics.density

    fun setGrid(newGrid: WordSearchGrid) {
        grid = newGrid
        foundCells.clear()
        decoyCells.clear()
        wrongCells = emptySet()
        startCell = null
        currentPath = emptyList()
        invalidate()
    }

    fun markFound(cells: List<Pair<Int, Int>>) {
        foundCells.addAll(cells)
        invalidate()
    }

    fun markDecoy(cells: List<Pair<Int, Int>>) {
        decoyCells.addAll(cells)
        invalidate()
    }

    /** Briefly tints [cells] red to show a wrong selection. */
    fun flashWrong(cells: List<Pair<Int, Int>>) {
        removeCallbacks(clearWrong)
        wrongCells = cells.toSet()
        invalidate()
        postDelayed(clearWrong, 700)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clearWrong)
        super.onDetachedFromWindow()
    }

    private fun cellSize(): Float {
        val g = grid ?: return 0f
        return minOf(width.toFloat() / g.cols, height.toFloat() / g.rows)
    }

    private fun originX(): Float = grid?.let { (width - cellSize() * it.cols) / 2f } ?: 0f
    private fun originY(): Float = grid?.let { (height - cellSize() * it.rows) / 2f } ?: 0f

    private fun cellAt(x: Float, y: Float): Pair<Int, Int>? {
        val g = grid ?: return null
        val size = cellSize()
        if (size <= 0f) return null
        val col = ((x - originX()) / size).toInt()
        val row = ((y - originY()) / size).toInt()
        if (x < originX() || y < originY()) return null
        if (row !in 0 until g.rows || col !in 0 until g.cols) return null
        return row to col
    }

    /** Straight line from [start] to [end] (horizontal/vertical/diagonal only), inclusive. */
    private fun lineBetween(start: Pair<Int, Int>, end: Pair<Int, Int>): List<Pair<Int, Int>>? {
        val dr = end.first - start.first
        val dc = end.second - start.second
        if (dr == 0 && dc == 0) return listOf(start)
        if (dr != 0 && dc != 0 && abs(dr) != abs(dc)) return null // not a straight line

        val steps = maxOf(abs(dr), abs(dc))
        val stepR = sign(dr.toFloat()).toInt()
        val stepC = sign(dc.toFloat()).toInt()

        return (0..steps).map { i -> start.first + stepR * i to start.second + stepC * i }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (grid == null || !isEnabled) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val cell = cellAt(event.x, event.y) ?: return false
                parent?.requestDisallowInterceptTouchEvent(true)
                startCell = cell
                currentPath = listOf(cell)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val start = startCell ?: return false
                val cell = cellAt(event.x, event.y) ?: return true
                val line = lineBetween(start, cell)
                if (line != null) {
                    currentPath = line
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val finished = currentPath
                startCell = null
                currentPath = emptyList()
                invalidate()
                if (event.actionMasked == MotionEvent.ACTION_UP && finished.size > 1) {
                    performClick()
                    onSelectionFinished?.invoke(finished)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = grid ?: return
        val size = cellSize()
        val ox = originX()
        val oy = originY()
        letterPaint.textSize = size * 0.5f

        val pathSet = currentPath.toSet()

        for (row in 0 until g.rows) {
            for (col in 0 until g.cols) {
                val left = ox + col * size
                val top = oy + row * size
                val cell = row to col

                val paint = when (cell) {
                    in pathSet -> pathPaint
                    in wrongCells -> wrongPaint
                    in foundCells -> foundPaint
                    in decoyCells -> decoyPaint
                    else -> cellPaint
                }
                canvas.drawRoundRect(left + gap, top + gap, left + size - gap, top + size - gap, corner, corner, paint)

                canvas.drawText(
                    g.letters[row][col].toString(),
                    left + size / 2f,
                    top + size / 2f - (letterPaint.ascent() + letterPaint.descent()) / 2f,
                    letterPaint
                )
            }
        }
    }
}
