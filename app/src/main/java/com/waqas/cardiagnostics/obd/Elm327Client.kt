package com.waqas.cardiagnostics.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.waqas.cardiagnostics.model.Dtc
import com.waqas.cardiagnostics.model.Measurement
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Bluetooth Classic SPP client for ELM327-compatible OBD-II adapters.
 *
 * All calls are blocking and must run on a background thread.
 * The caller is responsible for holding the Bluetooth runtime permissions.
 */
class Elm327Client(private val device: BluetoothDevice) {

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    val isConnected: Boolean get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    fun connect() {
        close()
        val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
        // Discovery slows connection attempts; caller cancels it beforehand.
        s.connect()
        socket = s
        input = s.inputStream
        output = s.outputStream
        initialize()
    }

    /** Standard ELM327 initialisation sequence. */
    private fun initialize() {
        sendCommand("ATZ", timeoutMs = 3000)   // reset
        sendCommand("ATE0")                    // echo off
        sendCommand("ATL0")                    // linefeeds off
        sendCommand("ATS0")                    // spaces off
        sendCommand("ATH0")                    // headers off
        sendCommand("ATSP0")                   // automatic protocol
    }

    /**
     * Sends one command and reads until the ELM prompt ('>') or timeout.
     * @throws IOException on transport failure or timeout.
     */
    @Synchronized
    fun sendCommand(command: String, timeoutMs: Long = 2500): String {
        val out = output ?: throw IOException("غير متصل بوحدة ELM327")
        val inp = input ?: throw IOException("غير متصل بوحدة ELM327")
        // Drain any stale bytes before sending.
        try {
            while (inp.available() > 0) inp.read()
        } catch (_: IOException) {
        }
        out.write((command + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()

        val deadline = System.currentTimeMillis() + timeoutMs
        val buffer = StringBuilder()
        val chunk = ByteArray(256)
        // BluetoothSocket has no read timeout, so poll available() until the
        // ELM prompt arrives or the overall deadline passes.
        while (System.currentTimeMillis() < deadline) {
            val available = inp.available()
            if (available > 0) {
                val read = inp.read(chunk, 0, minOf(available, chunk.size))
                if (read > 0) {
                    buffer.append(String(chunk, 0, read, Charsets.US_ASCII))
                    if (buffer.contains('>')) break
                }
            } else {
                Thread.sleep(25)
            }
        }
        val response = buffer.toString()
        if (response.isBlank()) {
            throw IOException("لا رد من وحدة ELM327 على الأمر $command (مهلة ${timeoutMs}ms)")
        }
        return response
    }

    /** Reads one Mode 01 live-data PID; null when unsupported by the car. */
    fun readPid(pid: String): Measurement? {
        val raw = try {
            sendCommand("01$pid")
        } catch (_: IOException) {
            return null
        }
        if (raw.contains("NO DATA", ignoreCase = true)) return null
        return ObdParser.parsePid(raw, pid)
    }

    /** Reads all supported live measurements, skipping unsupported PIDs. */
    fun readLiveData(): List<Measurement> =
        ObdParser.PIDS.mapNotNull { readPid(it.pid) }

    /** Stored trouble codes (Mode 03). */
    fun readStoredDtcs(): List<Dtc> =
        ObdParser.parseDtcs(sendCommand("03", timeoutMs = 4000), pending = false)

    /** Pending trouble codes (Mode 07). */
    fun readPendingDtcs(): List<Dtc> = try {
        ObdParser.parseDtcs(sendCommand("07", timeoutMs = 4000), pending = true)
    } catch (_: IOException) {
        emptyList()
    }

    /**
     * Clears trouble codes and freeze-frame data (Mode 04).
     * Only ever called after an explicit user confirmation in the UI.
     * Returns true when the ECU acknowledges with "44".
     */
    fun clearDtcs(): Boolean {
        val raw = sendCommand("04", timeoutMs = 4000)
        return ObdParser.cleanHex(raw).contains("44")
    }

    fun close() {
        try { input?.close() } catch (_: IOException) {}
        try { output?.close() } catch (_: IOException) {}
        try { socket?.close() } catch (_: IOException) {}
        input = null
        output = null
        socket = null
    }

    companion object {
        /** Standard Serial Port Profile UUID used by ELM327 adapters. */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
