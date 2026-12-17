package id.unsri.musiwatch

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import id.unsri.musiwatch.net.CallResult
import id.unsri.musiwatch.net.buildClient
import id.unsri.musiwatch.net.loadStations
import id.unsri.musiwatch.net.runFlakyTest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val out = TextView(this).apply { textSize = 14f }
        val b1 = Button(this).apply { text = "Muat 50 stasiun" }
        val b2 = Button(this).apply { text = "Uji /v1/flaky 20x" }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 160, 32, 32)
            addView(b1)
            addView(b2)
            addView(ScrollView(context).apply { addView(out) })
        })

        b1.setOnClickListener {
            lifecycleScope.launch {
                out.text = "Memuat..."
                try {
                    val (ms, _) = loadStations(buildClient(false))
                    out.text = "50 stasiun: $ms ms"
                } catch (e: Exception) {
                    out.text = "Gagal: ${e.message}"
                }
            }
        }

        b2.setOnClickListener {
            lifecycleScope.launch {
                out.text = "Menguji tanpa retry..."
                val a = runFlakyTest(buildClient(false))
                out.text = "Menguji dengan retry (tunggu)..."
                val b = runFlakyTest(buildClient(true))
                fun ring(l: List<CallResult>) =
                    "sukses ${l.count { it.ok }}/20, gagal ${l.count { !it.ok }}\n" +
                            "durasi (ms): ${l.map { it.durationMs }}"
                out.text = "TANPA retry:\n${ring(a)}\n\nDENGAN retry:\n${ring(b)}"
            }
        }
    }
}