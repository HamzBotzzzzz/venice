package com.venice.examhelper

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var info: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        info = findViewById(R.id.tvInfo)

        val etBase = findViewById<EditText>(R.id.etBase)
        val etKey = findViewById<EditText>(R.id.etKey)
        val etModel = findViewById<EditText>(R.id.etModel)
        val etPkg = findViewById<EditText>(R.id.etPkg)

        etBase.setText(baseUrl)
        etKey.setText(apiKey)
        etModel.setText(model)
        etPkg.setText(Prefs.watchPackages(this).joinToString(", "))

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }

        findViewById<Button>(R.id.btnA11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnNotif).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            baseUrl = etBase.text.toString()
            apiKey = etKey.text.toString()
            model = etModel.text.toString()
            Prefs.setWatchPackages(this, etPkg.text.toString())
            refresh()
        }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                toastInfo("Izin overlay belum aktif")
                return@setOnClickListener
            }
            PointerService.start(this)
            toastInfo("Pointer dipasang")
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            PointerService.stop(this)
            toastInfo("Pointer dihapus")
        }

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            Prefs.clearCheckpoints(this)
            toastInfo("Checkpoint dihapus")
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val overlay = if (Settings.canDrawOverlays(this)) "OK" else "BELUM"
        val a11y = if (ExamA11yService.instance != null) "OK" else "BELUM"
        val key = if (apiKey.isNotEmpty()) "OK" else "BELUM"
        info.text = "Overlay: $overlay · Accessibility: $a11y · API key: $key"
    }

    private fun toastInfo(s: String) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()
    }
}