package com.astraobd

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Tela com o tráfego RX/TX da conexão, em tempo real. */
class LogActivity : AppCompatActivity() {

    private val bg = Color.parseColor("#17181d")
    private val dim = Color.parseColor("#9aa0a6")
    private val cyan = Color.parseColor("#22d3ee")
    private val green = Color.parseColor("#4ade80")
    private val amber = Color.parseColor("#fbbf24")

    private lateinit var view: TextView
    private lateinit var scroll: ScrollView
    private lateinit var btnPause: Button
    private var paused = false
    private var shownVersion = -1
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            if (!paused) refresh()
            handler.postDelayed(this, 300)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Voltar") { finish() })
        btnPause = button("Pausar") { togglePause() }
        row.addView(btnPause)
        row.addView(button("Copiar") { copyAll() })
        row.addView(button("Enviar") { shareAll() })
        row.addView(button("Limpar") { TrafficLog.clear(); refresh() })
        root.addView(row)

        root.addView(TextView(this).apply {
            text = "TX = enviado à ECU   RX = recebido (inclui o eco do cabo)"
            textSize = 12f
            setTextColor(dim)
            setPadding(0, dp(6), 0, dp(6))
        })

        view = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(dim)
            setTextIsSelectable(true)
        }
        scroll = ScrollView(this).apply {
            addView(view)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(scroll)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        shownVersion = -1
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun togglePause() {
        paused = !paused
        btnPause.text = if (paused) "Continuar" else "Pausar"
        if (!paused) refresh()
    }

    private fun refresh() {
        val v = TrafficLog.version
        if (v == shownVersion) return
        shownVersion = v
        val all = TrafficLog.snapshot()
        val lines = if (all.size > 500) all.subList(all.size - 500, all.size) else all
        val sb = SpannableStringBuilder()
        for (l in lines) {
            val start = sb.length
            sb.append(l).append('\n')
            val color = when {
                l.contains("  TX ") -> cyan
                l.contains("  RX ") -> green
                l.contains("===") || l.contains("Erro") -> amber
                else -> dim
            }
            sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        view.text = sb
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun copyAll() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("log RX/TX", TrafficLog.text()))
        Toast.makeText(this, "Registro copiado", Toast.LENGTH_SHORT).show()
    }

    private fun shareAll() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, TrafficLog.text())
        }
        startActivity(Intent.createChooser(intent, "Enviar registro"))
    }
}
