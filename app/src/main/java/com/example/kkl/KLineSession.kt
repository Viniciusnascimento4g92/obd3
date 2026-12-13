package com.example.kkl

import com.hoho.android.usbserial.driver.FtdiSerialPort
import com.hoho.android.usbserial.driver.UsbSerialPort

/**
 * Sessão K-Line para cabo KKL (FT232RL + LM393).
 *  - init5Baud(): ISO 9141-2 (endereço 0x33 a 5 baud, o mais comum em carros OBD2 antigos)
 *  - initFast():  ISO 14230 / KWP2000 fast init (pulso de 25 ms + StartCommunication)
 */
class KLineSession(private val port: UsbSerialPort) {

    var log: (String) -> Unit = {}
    private var fastMode = false
    private var framesLogged = 0

    // ---------- inicialização ----------

    fun init5Baud(ecuAddr: Int = 0x33): IntArray? {
        prepare()
        fastMode = false
        sendFiveBaud(ecuAddr)
        // Durante o break o cabo ecoa lixo (00 00 ...) no RX: descarta antes do sync.
        port.purgeHwBuffers(true, true)

        val sync = readByte(500) ?: run { log("sem sync (0x55)"); return null }
        log("sync = %02X".format(sync))
        if (sync != 0x55) return null
        val kb1 = readByte(100) ?: run { log("sem KB1"); return null }
        val kb2 = readByte(100) ?: run { log("sem KB2"); return null }
        log("KB1=%02X KB2=%02X".format(kb1, kb2))

        Thread.sleep(30)
        writeWithEcho(byteArrayOf((kb2.inv() and 0xFF).toByte()))
        val inv = readByte(300) ?: run { log("sem ~endereço"); return null }
        log("~addr = %02X".format(inv))
        return if (inv == (ecuAddr.inv() and 0xFF)) intArrayOf(kb1, kb2) else null
    }

    fun initFast(): IntArray? {
        prepare()
        fastMode = true
        port.purgeHwBuffers(true, true)
        port.setBreak(true);  sleepNs(25_000_000L)   // TiniL = 25 ms
        port.setBreak(false); sleepNs(25_000_000L)   // TWuP  = 25 ms
        port.purgeHwBuffers(true, true)

        // StartCommunication: C1 33 F1 81 + checksum
        writeWithEcho(withChecksum(byteArrayOf(0xC1.toByte(), 0x33, 0xF1.toByte(), 0x81.toByte())))
        val resp = readFrame(400) ?: run { log("sem resposta ao StartCommunication"); return null }
        log("RX " + resp.joinToString(" ") { "%02X".format(it) })
        // esperado: 83 F1 ECU C1 KB1 KB2 CS
        if (resp.size < 6 || resp[3] != 0xC1) return null
        return intArrayOf(resp[4], resp[5])
    }

    // ---------- leitura de PIDs ----------

    /** Modo 01. Retorna os bytes de dados (A, B, ...) ou null. */
    fun readPid(pid: Int): IntArray? {
        val frame = if (fastMode)
            withChecksum(byteArrayOf(0xC2.toByte(), 0x33, 0xF1.toByte(), 0x01, pid.toByte()))
        else
            withChecksum(byteArrayOf(0x68, 0x6A, 0xF1.toByte(), 0x01, pid.toByte()))
        writeWithEcho(frame)
        val resp = readFrame(250) ?: return null
        if (framesLogged < 6) {
            framesLogged++
            log("PID %02X RX ".format(pid) + resp.joinToString(" ") { "%02X".format(it) })
        }
        // ... 41 PID A B ... CS
        for (i in 3 until resp.size - 2) {
            if (resp[i] == 0x41 && resp[i + 1] == pid) {
                return resp.copyOfRange(i + 2, resp.size - 1)
            }
        }
        return null
    }

    // ---------- baixo nível ----------

    private fun prepare() {
        port.setParameters(10400, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        try { (port as? FtdiSerialPort)?.setLatencyTimer(1) } catch (_: Exception) {}
        framesLogged = 0
    }

    private fun sendFiveBaud(addr: Int) {
        val bits = ArrayList<Int>()
        bits.add(0)                                   // start
        for (i in 0..7) bits.add((addr shr i) and 1)  // dados, LSB primeiro
        bits.add(1)                                   // stop
        val t0 = System.nanoTime()
        for ((i, b) in bits.withIndex()) {
            sleepNs(t0 + i * 200_000_000L, absolute = true)
            port.setBreak(b == 0)                     // break = linha K em nível baixo
        }
        sleepNs(t0 + 10 * 200_000_000L, absolute = true)
        port.setBreak(false)
    }

    private fun sleepNs(ns: Long, absolute: Boolean = false) {
        val target = if (absolute) ns else System.nanoTime() + ns
        val d = target - System.nanoTime()
        if (d > 3_000_000) Thread.sleep(d / 1_000_000 - 2)
        while (System.nanoTime() < target) { /* espera ativa curta */ }
    }

    private fun readByte(timeoutMs: Int): Int? {
        val b = ByteArray(1)
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = (end - System.currentTimeMillis()).toInt()
            if (left <= 0) return null
            if (port.read(b, left) > 0) return b[0].toInt() and 0xFF
        }
    }

    /** Escreve byte a byte (~5 ms entre eles) e consome o eco do cabo. */
    private fun writeWithEcho(data: ByteArray) {
        port.purgeHwBuffers(true, true)
        for (x in data) {
            port.write(byteArrayOf(x), 100)
            readByte(50)
            Thread.sleep(5)
        }
    }

    /** Lê bytes até ficar 60 ms sem receber nada. */
    private fun readFrame(firstTimeoutMs: Int): IntArray? {
        val out = ArrayList<Int>()
        var t = firstTimeoutMs
        while (out.size < 20) {
            val b = readByte(t) ?: break
            out.add(b); t = 60
        }
        return if (out.isEmpty()) null else out.toIntArray()
    }

    private fun withChecksum(d: ByteArray): ByteArray {
        var s = 0
        for (b in d) s += b.toInt() and 0xFF
        return d + (s and 0xFF).toByte()
    }
}

/** Decodificação dos PIDs mais comuns (modo 01). */
object Pids {
    fun rpm(d: IntArray) = ((d[0] * 256) + d[1]) / 4
    fun speedKmh(d: IntArray) = d[0]
    fun coolantC(d: IntArray) = d[0] - 40
    fun throttlePct(d: IntArray) = d[0] * 100 / 255
}
