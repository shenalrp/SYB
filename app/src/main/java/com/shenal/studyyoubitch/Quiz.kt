package com.shenal.studyyoubitch

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import java.io.File

/** One multiple-choice question. [correct] is the index of the right answer in [options]. */
data class Question(val topic: String, val text: String, val options: List<String>, val correct: Int)

/**
 * Loads the question bank (questions.txt).
 *
 * The app first looks for an edited copy on the phone at
 *   Android/data/com.shenal.studyyoubitch/files/questions.txt
 * and if there isn't one, uses the copy built into the app.
 * So the questions can change without rebuilding the app: just replace that file.
 */
object QuestionBank {
    const val FILE_NAME = "questions.txt"
    private var lastSet: Set<Question> = emptySet()

    fun load(context: Context): List<Question> {
        val edited = context.getExternalFilesDir(null)?.let { File(it, FILE_NAME) }
        val fromFile = try {
            if (edited != null && edited.isFile) parse(edited.readText()) else emptyList()
        } catch (e: Exception) { emptyList() }
        // If the edited file is broken or too small, fall back to the built-in one.
        if (fromFile.size >= QUIZ_SIZE) return fromFile
        return parse(context.assets.open(FILE_NAME).bufferedReader().use { it.readText() })
    }

    /** Reads the simple text format described at the top of questions.txt. */
    fun parse(text: String): List<Question> {
        val out = mutableListOf<Question>()
        var topic = ""
        var topicOff = false
        var q: String? = null
        val opts = mutableListOf<Pair<String, Boolean>>()
        fun flush() {
            val question = q
            if (question != null && !topicOff && opts.size == 5 && opts.count { it.second } == 1) {
                out += Question(topic, question, opts.map { it.first }, opts.indexOfFirst { it.second })
            }
            q = null
            opts.clear()
        }
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line.startsWith("#") -> {}
                line.startsWith("[") && line.endsWith("]") -> {
                    flush()
                    val name = line.removePrefix("[").removeSuffix("]").trim()
                    topicOff = name.startsWith("OFF ", ignoreCase = false) || name == "OFF"
                    topic = name.removePrefix("OFF").trim()
                }
                line.startsWith("Q:", ignoreCase = true) -> { flush(); q = line.substring(2).trim() }
                line.startsWith("*") -> opts += line.substring(1).trim() to true
                line.startsWith("-") -> opts += line.substring(1).trim() to false
            }
        }
        flush()
        return out
    }

    /** 5 random questions, avoiding the last set where possible. Answers shuffled. */
    fun pickSet(context: Context): List<Question> {
        val all = load(context).shuffled()
        val fresh = all.filter { it !in lastSet }
        val chosen = (fresh + all.filter { it in lastSet }).take(QUIZ_SIZE)
        lastSet = chosen.toSet()
        return chosen.map { q ->
            val order = q.options.indices.shuffled()
            Question(q.topic, q.text, order.map { q.options[it] }, order.indexOf(q.correct))
        }
    }

    const val QUIZ_SIZE = 5
    const val NEEDED = 4
}

/**
 * The emergency unlock quiz, drawn on top of the block screen.
 * 5 questions, A to E. 4 right = unlocked. Fewer = a new set (unlimited tries).
 */
class QuizUi(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val font = ResourcesCompat.getFont(context, R.font.poppins_semibold)
    private val bodyFont = ResourcesCompat.getFont(context, R.font.poppins_regular)
    private val dp = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private var root: ScrollView? = null
    private var body: LinearLayout? = null
    private var questions = emptyList<Question>()
    private var index = 0
    private var right = 0
    private var onPass: () -> Unit = {}
    private var onCancel: () -> Unit = {}

    val isShowing get() = root != null

    fun show(onPass: () -> Unit, onCancel: () -> Unit) {
        this.onPass = onPass
        this.onCancel = onCancel
        if (root == null) create()
        newSet()
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        root?.let { wm.removeView(it) }
        root = null
        body = null
    }

    private fun create() {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val side = (24 * dp).toInt()
            setPadding(side, (64 * dp).toInt(), side, (48 * dp).toInt())
        }
        val scroll = ScrollView(context).apply {
            setBackgroundColor(Color.BLACK)
            isFillViewport = true
            isClickable = true // swallow taps so nothing reaches the app underneath
            addView(content)
        }
        wm.addView(scroll, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ))
        scroll.fadeIn()
        root = scroll
        body = content
    }

    private fun newSet() {
        questions = QuestionBank.pickSet(context)
        index = 0
        right = 0
        showQuestion()
    }

    private fun showQuestion() {
        val b = body ?: return
        b.removeAllViews()
        root?.scrollTo(0, 0)
        val q = questions[index]

        b.addView(fancy("Emergency unlock", 28f))
        b.addView(plain("Question ${index + 1} of ${questions.size}   ·   need ${QuestionBank.NEEDED} right", 15f, Color.GRAY))
        b.addView(plain(q.topic, 15f, Color.GRAY))
        b.addView(spacer(20))
        b.addView(plain(q.text, 22f, Color.WHITE).apply { gravity = Gravity.START }, fullWidth())
        b.addView(spacer(20))

        val buttons = q.options.mapIndexed { i, option ->
            plain("${'A' + i}     $option", 19f, Color.WHITE).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                background = box(filled = false)
                setPadding((18 * dp).toInt(), (14 * dp).toInt(), (18 * dp).toInt(), (14 * dp).toInt())
            }
        }
        buttons.forEachIndexed { i, button ->
            button.setOnClickListener { answer(i, buttons) }
            button.shrinkWhenPressed()
            b.addView(button, fullWidth().apply { bottomMargin = (10 * dp).toInt() })
        }

        b.addView(spacer(16))
        b.addView(fancy("Cancel", 20f).apply { setOnClickListener { onCancel() } })
        b.fadeIn(120) // each new question fades in
    }

    /** Shows the right answer (white box) and, if wrong, crosses out the pick. Then moves on. */
    private fun answer(picked: Int, buttons: List<TextView>) {
        buttons.forEach { it.isClickable = false }
        val q = questions[index]
        val correct = picked == q.correct
        if (correct) right++
        buttons[q.correct].apply { background = box(filled = true); setTextColor(Color.BLACK) }
        if (!correct) buttons[picked].apply {
            text = "$text     ✗"
            setTextColor(Color.GRAY)
        }
        handler.postDelayed({
            index++
            if (index < questions.size) showQuestion() else showResult()
        }, if (correct) 700 else 2000) // a wrong answer stays up longer so you can read the right one
    }

    private fun showResult() {
        val b = body ?: return
        b.removeAllViews()
        root?.scrollTo(0, 0)
        b.addView(spacer(120))
        b.fadeIn(120)
        b.addView(fancy("$right of ${questions.size} right", 34f))
        if (right >= QuestionBank.NEEDED) {
            b.addView(plain("Unlocked for 5 minutes", 20f, Color.WHITE))
            handler.postDelayed({ onPass() }, 1200)
        } else {
            b.addView(plain("You need ${QuestionBank.NEEDED}. Here's a new set.", 20f, Color.WHITE))
            b.addView(spacer(32))
            b.addView(fancy("Try again", 26f).apply {
                background = box(filled = false, round = true)
                setPadding((32 * dp).toInt(), (12 * dp).toInt(), (32 * dp).toInt(), (12 * dp).toInt())
                setOnClickListener { newSet() }
                shrinkWhenPressed()
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            b.addView(spacer(16))
            b.addView(fancy("Cancel", 20f).apply { setOnClickListener { onCancel() } })
        }
    }

    // ---------------- helpers ----------------

    /** Poppins SemiBold, for titles and buttons. */
    private fun fancy(s: String, size: Float) = TextView(context).apply {
        text = s
        typeface = font
        setTextColor(Color.WHITE)
        textSize = size
        gravity = Gravity.CENTER
        setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
    }

    /** Poppins Regular for the questions (symbols it lacks, like ∫, fall back automatically). */
    private fun plain(s: String, size: Float, color: Int) = TextView(context).apply {
        text = s
        typeface = bodyFont
        setTextColor(color)
        textSize = size
        gravity = Gravity.CENTER
    }

    private fun box(filled: Boolean, round: Boolean = false) = GradientDrawable().apply {
        setColor(if (filled) Color.WHITE else Color.BLACK)
        setStroke((1.5f * dp).toInt(), Color.WHITE)
        cornerRadius = (if (round) 100 else 16) * dp
    }

    private fun fullWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    )

    private fun spacer(heightDp: Int) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, (heightDp * dp).toInt())
    }
}
