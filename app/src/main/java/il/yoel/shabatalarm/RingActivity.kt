// Written: 2026-10-29 21:45, updated 2026-12-01 13:50 (Asia/Jerusalem)
package il.yoel.shabatalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Full-screen ringing screen, shown above the lock screen */
class RingActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var clock: TextView
    private lateinit var countdown: TextView

    private val finishedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (AlarmService.current == null) { finish(); return }
            clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val left = ((AlarmService.ringEndsAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            countdown.text = "ייפסק לבד בעוד $left שניות"
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_ring)

        val alarm = AlarmService.current
        if (alarm == null) { finish(); return }

        clock = findViewById(R.id.ringClock)
        countdown = findViewById(R.id.ringCountdown)
        findViewById<TextView>(R.id.ringLabel).text =
            if (alarm.label.isNotBlank()) alarm.label else "שעון מעורר"

        val snooze = findViewById<Button>(R.id.btnSnooze)
        val stop = findViewById<Button>(R.id.btnStop)
        val shabbatNote = findViewById<TextView>(R.id.shabbatNote)

        // Updated 2026-11-14 21:15: "stop" depends on the per-alarm allowDismiss option
        if (alarm.canSnooze()) {
            snooze.text = "נודניק (${alarm.snoozeMinutes} דקות)${alarm.snoozesLeftText()}"
            snooze.setOnClickListener {
                AlarmService.send(this, AlarmService.ACTION_SNOOZE); finish()
            }
        } else {
            snooze.visibility = View.GONE
        }

        if (alarm.canDismiss()) {
            shabbatNote.visibility = View.GONE
            if (alarm.mathDismiss) {
                stop.text = "כיבוי (בפתרון תרגיל)"
                stop.setOnClickListener { showMath() }
                // Back must not get around the math problem
                onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {}
                })
            } else {
                stop.setOnClickListener {
                    AlarmService.send(this, AlarmService.ACTION_STOP); finish()
                }
            }
        } else {
            stop.visibility = View.GONE
            shabbatNote.visibility = View.VISIBLE
            shabbatNote.text = if (alarm.shabbat) "מצב שבת\nהצלצול ייפסק מעצמו"
            else "לא ניתן לכבות\nהצלצול ייפסק מעצמו"
            // Back button does nothing when the alarm can't be turned off
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {}
            })
        }

        ContextCompat.registerReceiver(
            this, finishedReceiver, IntentFilter(AlarmService.ACTION_FINISHED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        handler.post(tick)
    }

    // ---------- math problem (addition / subtraction, numbers up to 30) ----------

    private var mathResult = 0
    private val typed = StringBuilder()

    private fun newProblem() {
        val r = java.util.Random()
        val q: String
        if (r.nextBoolean()) {
            val x = 2 + r.nextInt(27)          // 2..28
            val y = 1 + r.nextInt(30 - x)      // result stays ≤ 30
            mathResult = x + y; q = "$x + $y = ?"
        } else {
            val x = 5 + r.nextInt(26)          // 5..30
            val y = 1 + r.nextInt(x - 1)       // result ≥ 1
            mathResult = x - y; q = "$x − $y = ?"
        }
        findViewById<TextView>(R.id.mathQuestion).text = q
        typed.clear()
        showTyped()
    }

    private fun showTyped() {
        findViewById<TextView>(R.id.mathAnswer).text = typed.toString()
    }

    private fun showMath() {
        val panel = findViewById<View>(R.id.mathPanel)
        if (panel.visibility == View.VISIBLE) return
        panel.visibility = View.VISIBLE
        findViewById<View>(R.id.btnStop).visibility = View.GONE
        findViewById<View>(R.id.btnSnooze).visibility = View.GONE
        findViewById<View>(R.id.ringIcon).visibility = View.GONE
        buildKeypad()
        newProblem()
    }

    private fun buildKeypad() {
        val keys = findViewById<android.widget.LinearLayout>(R.id.mathKeys)
        keys.removeAllViews()
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "✓"))
        val h = (60 * resources.displayMetrics.density).toInt()
        for (row in rows) {
            val line = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
            for (k in row) {
                val b = Button(this).apply {
                    text = k
                    textSize = 24f
                    setTextColor(if (k == "✓") 0xFF10233D.toInt() else 0xFFFFFFFF.toInt())
                    backgroundTintList = android.content.res.ColorStateList.valueOf(
                        if (k == "✓") 0xFFF2B544.toInt() else 0xFF2E4A6E.toInt()
                    )
                    setOnClickListener { onKey(k) }
                }
                line.addView(b, android.widget.LinearLayout.LayoutParams(0, h, 1f).apply { setMargins(6, 4, 6, 4) })
            }
            keys.addView(line)
        }
    }

    private fun onKey(k: String) {
        val err = findViewById<TextView>(R.id.mathError)
        when (k) {
            "⌫" -> if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
            "✓" -> {
                if (typed.isEmpty()) return
                if (typed.toString().toInt() == mathResult) {
                    AlarmService.send(this, AlarmService.ACTION_STOP); finish(); return
                }
                err.text = "לא נכון — הנה תרגיל חדש"
                newProblem(); return
            }
            else -> if (typed.length < 2) typed.append(k)
        }
        err.text = ""
        showTyped()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        try { unregisterReceiver(finishedReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
