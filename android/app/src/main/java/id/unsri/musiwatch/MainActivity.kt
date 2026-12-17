package id.unsri.musiwatch

import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import id.unsri.musiwatch.data.AppDb
import id.unsri.musiwatch.data.MeasurementEntity
import id.unsri.musiwatch.sync.requestSyncNow
import id.unsri.musiwatch.sync.schedulePeriodicSync
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val officerId = "u-118" // praktik 3 belum punya login; ID petugas tetap

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val dao = AppDb.get(applicationContext).measurementDao()
        schedulePeriodicSync(applicationContext) // sekali saat aplikasi mulai

        val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val etStation = EditText(this).apply { hint = "ID stasiun"; setText("S-001") }
        val etPh = EditText(this).apply { hint = "pH (0-14)"; inputType = decimal }
        val etNtu = EditText(this).apply { hint = "Kekeruhan (NTU)"; inputType = decimal }
        val etTemp = EditText(this).apply { hint = "Suhu (C)"; inputType = decimal }
        val etNote = EditText(this).apply { hint = "Catatan (opsional)" }
        val btnSave = Button(this).apply { text = "Simpan" }
        val tvList = TextView(this).apply { textSize = 14f }
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 160, 32, 32)
            addView(etStation)
            addView(etPh)
            addView(etNtu)
            addView(etTemp)
            addView(etNote)
            addView(btnSave)
            addView(ScrollView(context).apply { addView(tvList) })
        })

        btnSave.setOnClickListener {
            val station = etStation.text.toString().trim()
            val ph = etPh.text.toString().toDoubleOrNull()
            if (station.isEmpty() || ph == null || ph < 0.0 || ph > 14.0) {
                Toast.makeText(this, "Isi ID stasiun dan pH (0-14)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val entity = MeasurementEntity(
                stationId = station,
                officerId = officerId,
                ph = ph,
                turbidityNtu = etNtu.text.toString().toDoubleOrNull(),
                tempC = etTemp.text.toString().toDoubleOrNull(),
                note = etNote.text.toString().trim().ifEmpty { null },
                measuredAt = System.currentTimeMillis(),
            )
            lifecycleScope.launch {
                dao.upsert(entity)                 // simpan lokal dulu, status PENDING
                requestSyncNow(applicationContext) // jalan saat jaringan tersedia
                etPh.text.clear()
                etNtu.text.clear()
                etTemp.text.clear()
                etNote.text.clear()
                Toast.makeText(this@MainActivity, "Tersimpan di perangkat", Toast.LENGTH_SHORT).show()
            }
        }

        lifecycleScope.launch {
            dao.observeAll().collect { list ->
                tvList.text = if (list.isEmpty()) "Belum ada pengukuran." else
                    list.joinToString("\n\n") { m ->
                        val ikon = when (m.syncState) {
                            "SYNCED" -> "\u2705"
                            "CONFLICT" -> "\u26A0\uFE0F"
                            else -> "\u23F3"
                        }
                        "$ikon ${m.stationId}  pH ${m.ph ?: "-"}  NTU ${m.turbidityNtu ?: "-"}  suhu ${m.tempC ?: "-"}\n" +
                            "${fmt.format(Date(m.measuredAt))}  [${m.syncState}] v${m.version ?: "-"}"
                    }
            }
        }
    }
}
