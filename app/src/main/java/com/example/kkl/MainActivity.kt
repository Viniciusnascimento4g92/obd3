package com.example.kkl

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

class MainActivity : AppCompatActivity() {

    private val actionPerm = "com.example.kkl.USB_PERMISSION"
    private lateinit var usb: UsbManager
    private lateinit var status: TextView
    private lateinit var logView: TextView
    @Volatile private var running = false
    private var worker: Thread? = null
    private var pendingFast = false

    private val permReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val drv = findDriver() ?: return
            if (usb.hasPermission(drv.device)) start(drv, pendingFast) else log("Permissão USB negada")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        usb = getSystemService(Context.USB_SERVICE) as UsbManager

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        val btn5 = Button(this).apply { text = "Conectar (5-baud, ISO 9141)" }
        val btnFast = Button(this).apply { text = "Conectar (fast init, KWP2000)" }
        val btnStop = Button(this).apply { text = "Parar" }
        status = TextView(this).apply { textSize = 22f; text = "---" }
        logView = TextView(this).apply { textSize = 12f; setTextIsSelectable(true) }
        root.addView(btn5); root.addView(btnFast); root.addView(btnStop); root.addView(status)
        root.addView(ScrollView(this).apply { addView(logView) })
        setContentView(root)

        val f = IntentFilter(actionPerm)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(permReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(permReceiver, f)

        btn5.setOnClickListener { connect(false) }
        btnFast.setOnClickListener { connect(true) }
        btnStop.setOnClickListener { running = false; log("Parado") }
    }

    private fun connect(fast: Boolean) {
        running = false
        worker?.join(1500)
        pendingFast = fast
        val drv = findDriver() ?: return log("Cabo USB não encontrado (precisa de cabo OTG)")
        if (usb.hasPermission(drv.device)) {
            start(drv, fast)
        } else {
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 0, Intent(actionPerm).setPackage(packageName), flags)
            usb.requestPermission(drv.device, pi)
        }
    }

    private fun findDriver(): UsbSerialDriver? =
        UsbSerialProber.getDefaultProber().findAllDrivers(usb).firstOrNull()

    private fun start(drv: UsbSerialDriver, fast: Boolean) {
        running = true
        worker = Thread {
            var port: UsbSerialPort? = null
            try {
                val conn = usb.openDevice(drv.device) ?: return@Thread log("Falha ao abrir USB")
                port = drv.ports[0].also { it.open(conn) }
                val s = KLineSession(port).also { it.log = ::log }

                log(if (fast) "Fast init (KWP2000)..." else "5-baud init (≈2 s)...")
                val kw: IntArray? = if (fast) s.initFast() else s.init5Baud()
                if (kw == null) return@Thread log("ECU não respondeu ao init")
                log("Conectado. KB1=%02X KB2=%02X".format(kw[0], kw[1]))

                while (running) {
                    val rpm = s.readPid(0x0C)?.let { Pids.rpm(it) }
                    val temp = s.readPid(0x05)?.let { Pids.coolantC(it) }
                    val vel = s.readPid(0x0D)?.let { Pids.speedKmh(it) }
                    val tps = s.readPid(0x11)?.let { Pids.throttlePct(it) }
                    runOnUiThread {
                        status.text = "RPM: ${rpm ?: "-"}\nTemp: ${temp ?: "-"} °C\n" +
                            "Vel: ${vel ?: "-"} km/h\nTPS: ${tps ?: "-"} %"
                    }
                    Thread.sleep(100)   // mantém a sessão viva (limite ~5 s)
                }
            } catch (e: Exception) {
                log("Erro: ${e.message}")
            } finally {
                try { port?.close() } catch (_: Exception) {}
            }
        }.also { it.start() }
    }

    private fun log(msg: String) = runOnUiThread { logView.append(msg + "\n") }

    override fun onDestroy() {
        running = false
        unregisterReceiver(permReceiver)
        super.onDestroy()
    }
}
