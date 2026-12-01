package com.credenceid.tap2id.reference.reader.usb

import android.hardware.usb.ScriptedUsbConnection
import android.hardware.usb.newUsbEndpoint
import android.hardware.usb.newUsbInterface
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Tests the failure and lifecycle paths of [UsbCcidTransport] that can run on the JVM.
 *
 * The success paths of `send` and `receive` are out of reach here: the Android stubs report a
 * packet size of 0 and never queue a read request. Each test scripts only the connection.
 */
class UsbCcidTransportTest {
    private val payload = byteArrayOf(1, 2, 3, 4)

    private fun transport(
        connection: ScriptedUsbConnection,
        attached: Boolean = true,
    ) = UsbCcidTransport(
        connection = connection,
        usbInterface = newUsbInterface(),
        input = newUsbEndpoint(),
        output = newUsbEndpoint(),
        maxMessageSize = 64,
        isAttached = { attached },
    )

    private fun IOException.assertMessage(expected: String) = assertEquals(expected, message)

    private inline fun failure(block: () -> Unit): IOException {
        try {
            block()
        } catch (e: IOException) {
            return e
        }
        fail("expected an IOException")
        throw AssertionError()
    }

    @Test
    fun `close releases the interface and the connection exactly once`() {
        val connection = ScriptedUsbConnection()
        val transport = transport(connection)

        transport.close()
        transport.close()

        assertEquals(1, connection.releaseCount)
        assertEquals(1, connection.closeCount)
    }

    @Test
    fun `send after close fails as closed without touching the connection`() {
        val connection = ScriptedUsbConnection(listOf(4))
        val transport = transport(connection)
        transport.close()

        val error = failure { transport.send(payload) }

        error.assertMessage("The USB reader is closed")
        assertTrue(connection.transfers.isEmpty())
    }

    @Test
    fun `send reports a write failure while the reader is attached`() {
        val transport = transport(ScriptedUsbConnection(listOf(0)), attached = true)

        val error = failure { transport.send(payload) }

        error.assertMessage("Writing to the USB reader failed")
    }

    @Test
    fun `send reports a negative transfer as unplugged when the reader is gone`() {
        val transport = transport(ScriptedUsbConnection(listOf(-1)), attached = false)

        val error = failure { transport.send(payload) }

        error.assertMessage("The USB reader was unplugged")
    }

    @Test
    fun `send continues a partial write from where it stopped`() {
        val connection = ScriptedUsbConnection(listOf(2, 0))
        val transport = transport(connection)

        failure { transport.send(payload) }

        assertEquals(listOf(0 to 4, 2 to 2), connection.transfers)
    }

    @Test
    fun `receive after close fails as closed`() {
        val transport = transport(ScriptedUsbConnection())
        transport.close()

        val error = failure { transport.receive(10) }

        error.assertMessage("The USB reader is closed")
    }

    @Test
    fun `receive reports a read failure while the reader is attached`() {
        val transport = transport(ScriptedUsbConnection(), attached = true)

        val error = failure { transport.receive(10) }

        error.assertMessage("Reading from the USB reader failed")
    }

    @Test
    fun `receive reports unplugged when the read cannot be queued and the reader is gone`() {
        val transport = transport(ScriptedUsbConnection(), attached = false)

        val error = failure { transport.receive(10) }

        error.assertMessage("The USB reader was unplugged")
    }
}
