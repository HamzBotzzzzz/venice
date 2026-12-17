package com.venice.examhelper

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var info: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        info = findViewById(R.id.tvInfo)
        val etPkg = findViewById<EditText>(R.id.etPkg)
        etPkg.setText(Prefs.watchPackages(this).joinToString(", "))

        findViewById<Button>(R.id.btnA11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnSave).setOnClickListener {
            Prefs.setWatchPackages(this, etPkg.text.toString())
            Toast.makeText(this, "Disimpan", Toast.LENGTH_SHORT).show()
            refresh()
        }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            Prefs.clearCheckpoints(this)
            Toast.makeText(this, "Checkpoint dihapus", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnTest).setOnClickListener {
            Toast.makeText(this, "Ngetes AI…", Toast.LENGTH_SHORT).show()
            AiClient.ask(this, "Soal: Ibu kota Indonesia?\nA. Bandung\nB. Jakarta\nC. Surabaya") { r ->
                runOnUiThread {
                    Toast.makeText(this, r.getOrNull()?.take(120) ?: "gagal: ${r.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        info.text = if (ExamA11yService.instance != null)
            "Accessibility: AKTIF — Vol atas jawab · Vol bawah batal · getar sebagai feedback"
        else "Accessibility: BELUM — aktifkan dulu"
    }
}
