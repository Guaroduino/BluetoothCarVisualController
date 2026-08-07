package com.visionrc.autonav.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Bluetooth Serial SPP Communication Manager.
 * Communicates with HC-05 / HC-06 / ESP32 microcontrollers over SPP RFCOMM.
 */
class BluetoothSerialManager {

    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null

    private val ioExecutor = Executors.newSingleThreadExecutor()

    var isConnected: Boolean = false
        private set

    companion object {
        private const val TAG = "BluetoothSerial"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDevice> {
        return adapter?.bondedDevices?.toList() ?: emptyList()
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice, onResult: (Boolean, String?) -> Unit) {
        ioExecutor.execute {
            try {
                disconnect()
                val socketConn = device.createRfcommSocketToServiceRecord(SPP_UUID)
                adapter?.cancelDiscovery()
                socketConn.connect()

                socket = socketConn
                outputStream = socketConn.outputStream
                isConnected = true

                Log.i(TAG, "Successfully connected to ${device.name} (${device.address})")
                onResult(true, "Connected to ${device.name}")
            } catch (e: Exception) {
                Log.e(TAG, "Connection error: ${e.message}", e)
                disconnect()
                onResult(false, e.message)
            }
        }
    }

    fun sendCommand(steerAngle: Int, throttleSpeed: Int) {
        val payload = "STEER:$steerAngle,THROTTLE:$throttleSpeed\n"
        sendRaw(payload)
    }

    fun sendRaw(data: String) {
        if (!isConnected || outputStream == null) return
        ioExecutor.execute {
            try {
                outputStream?.write(data.toByteArray())
                outputStream?.flush()
            } catch (e: IOException) {
                Log.e(TAG, "Write error: ${e.message}", e)
                disconnect()
            }
        }
    }

    fun disconnect() {
        try {
            outputStream?.close()
            socket?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            outputStream = null
            socket = null
            isConnected = false
        }
    }
}
