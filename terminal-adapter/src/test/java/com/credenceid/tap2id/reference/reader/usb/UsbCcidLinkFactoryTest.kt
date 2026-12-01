package com.credenceid.tap2id.reference.reader.usb

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.usb.DescriptorUsbConnection
import android.hardware.usb.FakeUsbDevice
import android.hardware.usb.FakeUsbEndpoint
import android.hardware.usb.FakeUsbInterface
import android.hardware.usb.FakeUsbManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import com.credenceid.tap2id.reference.reader.ReaderIdentity
import com.credenceid.tap2id.reference.reader.ReaderUnavailableException
import com.credenceid.tap2idSdk.api.reader.ReaderAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Tests [UsbCcidLinkFactory] against hand-written USB fakes: which reader it picks, and why
 * `open` refuses one.
 *
 * `requestPermission` is left out: it registers a receiver and waits up to a minute for the
 * system dialog, so every test here answers `hasPermission` with true.
 */
class UsbCcidLinkFactoryTest {
    private val bulkIn = FakeUsbEndpoint(UsbConstants.USB_ENDPOINT_XFER_BULK, UsbConstants.USB_DIR_IN)
    private val bulkOut = FakeUsbEndpoint(UsbConstants.USB_ENDPOINT_XFER_BULK, UsbConstants.USB_DIR_OUT)

    /** A context whose only job is to hand out [manager] as the USB service. */
    private class FakeContext(private val manager: Any) : ContextWrapper(null) {
        override fun getSystemService(name: String): Any? = if (name == Context.USB_SERVICE) manager else null

        override fun getPackageName(): String = "test.package"
    }

    private fun smartCardInterface(
        id: Int = 0,
        name: String? = null,
        endpoints: List<UsbEndpoint> = listOf(bulkIn, bulkOut),
    ) = FakeUsbInterface(id, name, UsbConstants.USB_CLASS_CSCID, endpoints)

    private fun device(
        vararg interfaces: FakeUsbInterface,
        manufacturer: String? = "Acme",
        product: String? = "Reader 1",
        version: String = "1.02",
    ) = FakeUsbDevice(manufacturer, product, version, 0x1234, 0x00AB, "/dev/usb/1", interfaces.toList())

    /** Raw descriptors holding one interface descriptor then one smart card class descriptor. */
    private fun descriptors(
        interfaceNumber: Int,
        features: Int,
        maxMessageSize: Int = 271,
    ): ByteArray {
        val iface =
            ByteArray(9).also {
                it[0] = 9
                it[1] = 0x04
                it[2] = interfaceNumber.toByte()
            }
        val card =
            ByteArray(0x36).also {
                it[0] = 0x36
                it[1] = 0x21
                for (i in 0 until 4) {
                    it[40 + i] = (features ushr (8 * i)).toByte()
                    it[44 + i] = (maxMessageSize ushr (8 * i)).toByte()
                }
            }
        return iface + card
    }

    private fun factory(
        device: UsbDevice?,
        connection: DescriptorUsbConnection? = null,
        permitted: Boolean = true,
    ): UsbCcidLinkFactory {
        val devices = if (device == null) emptyMap() else mapOf(device.deviceName to device)
        return UsbCcidLinkFactory(FakeContext(FakeUsbManager(devices, permitted, connection)))
    }

    private fun UsbCcidLinkFactory.openFailure(): ReaderUnavailableException {
        try {
            open(Activity())
        } catch (e: ReaderUnavailableException) {
            return e
        }
        fail("expected a ReaderUnavailableException")
        throw AssertionError()
    }

    @Test
    fun `attachedReader is null when no device is plugged in`() {
        val result = factory(device = null).attachedReader()

        assertNull(result)
    }

    @Test
    fun `attachedReader is null when the device has no smart card interface`() {
        val other = FakeUsbInterface(0, null, UsbConstants.USB_CLASS_HID, emptyList())
        val usb = FakeUsbDevice("Acme", "Mouse", "1.0", 1, 2, "/dev/usb/2", listOf(other))

        val result = factory(usb).attachedReader()

        assertNull(result)
    }

    @Test
    fun `attachedReader reports the vendor, model and firmware the device gives`() {
        val result = factory(device(smartCardInterface())).attachedReader()

        assertEquals(ReaderIdentity("Acme", "Reader 1", "1.02"), result)
    }

    @Test
    fun `attachedReader falls back to hex ids and no firmware when the device is anonymous`() {
        val anonymous = device(smartCardInterface(), manufacturer = null, product = null, version = " ")

        val result = factory(anonymous).attachedReader()

        assertEquals(ReaderIdentity("USB vendor 1234", "reader 00AB", null), result)
    }

    @Test
    fun `open fails as disconnected when no reader is plugged in`() {
        val failure = factory(device = null).openFailure()

        assertEquals(ReaderAvailability.DISCONNECTED, failure.availability)
    }

    @Test
    fun `open fails as disconnected when the device cannot be opened`() {
        val failure = factory(device(smartCardInterface()), connection = null).openFailure()

        assertEquals(ReaderAvailability.DISCONNECTED, failure.availability)
        assertEquals("Reader 1 could not be opened", failure.message)
    }

    @Test
    fun `open fails as busy and closes the connection when another app holds the interface`() {
        val connection = DescriptorUsbConnection(descriptors(0, 0x00020000), claims = false)

        val failure = factory(device(smartCardInterface()), connection).openFailure()

        assertEquals(ReaderAvailability.BUSY, failure.availability)
        assertEquals(1, connection.closeCount)
    }

    @Test
    fun `open rejects a reader without a CCID descriptor and lets go of it`() {
        val connection = DescriptorUsbConnection(descriptors = null)

        val failure = factory(device(smartCardInterface()), connection).openFailure()

        assertEquals(ReaderAvailability.DISCONNECTED, failure.availability)
        assertEquals("Reader 1 is not a usable CCID reader", failure.message)
        assertEquals(1, connection.releaseCount)
        assertEquals(1, connection.closeCount)
    }

    @Test
    fun `open rejects a reader that lacks a bulk out endpoint`() {
        val connection = DescriptorUsbConnection(descriptors(0, 0x00020000))

        val failure = factory(device(smartCardInterface(endpoints = listOf(bulkIn))), connection).openFailure()

        assertEquals("Reader 1 is not a usable CCID reader", failure.message)
        assertEquals(1, connection.closeCount)
    }

    @Test
    fun `open rejects a reader that exchanges TPDUs`() {
        val connection = DescriptorUsbConnection(descriptors(0, features = 0))

        val failure = factory(device(smartCardInterface()), connection).openFailure()

        assertTrue(failure.message!!.contains("exchanges TPDUs, not APDUs"))
        assertEquals(1, connection.releaseCount)
        assertEquals(1, connection.closeCount)
    }

    @Test
    fun `open prefers the contactless interface and returns a link that closes the reader`() {
        val contact = smartCardInterface(id = 0, name = "Contact")
        val contactless = smartCardInterface(id = 1, name = "Reader CL")
        val connection = DescriptorUsbConnection(descriptors(interfaceNumber = 1, features = 0x00020000))

        val link = factory(device(contact, contactless), connection).open(Activity())
        link.close()

        assertEquals(ReaderIdentity("Acme", "Reader 1", "1.02"), link.identity)
        assertNotNull(link.slot)
        assertEquals(1, connection.closeCount)
        assertEquals(1, connection.releaseCount)
    }
}
