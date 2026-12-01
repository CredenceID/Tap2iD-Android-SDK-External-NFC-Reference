package android.hardware.usb

/**
 * Test doubles for the Android USB classes whose constructors are package-private.
 *
 * Lives in the `android.hardware.usb` package on purpose: it is the only way to call those
 * constructors from a plain JVM unit test without adding a mocking library to the build.
 *
 * @implNote the stubs on the unit-test classpath return defaults (`returnDefaultValues`), so a
 * [UsbRequest] never queues successfully and a [UsbEndpoint] reports a packet size of 0. Only the
 * connection can be scripted, which is what [ScriptedUsbConnection] does.
 */
internal fun newUsbEndpoint(): UsbEndpoint = UsbEndpoint()

/** @return an interface the transport only hands back to [ScriptedUsbConnection.releaseInterface]. */
internal fun newUsbInterface(): UsbInterface = UsbInterface()

/**
 * A [UsbDeviceConnection] that answers `bulkTransfer` from a script and records the calls the
 * transport makes, so a test can assert on them.
 *
 * @param transferResults the value each successive `bulkTransfer` returns; 0 once exhausted
 */
internal class ScriptedUsbConnection(
    transferResults: List<Int> = emptyList(),
) : UsbDeviceConnection() {
    private val results = ArrayDeque(transferResults)

    /** Offset and length of every `bulkTransfer` call, in order. */
    val transfers = mutableListOf<Pair<Int, Int>>()

    /** How many times `releaseInterface` was called. */
    var releaseCount = 0
        private set

    /** How many times `close` was called. */
    var closeCount = 0
        private set

    override fun bulkTransfer(
        endpoint: UsbEndpoint?,
        buffer: ByteArray?,
        offset: Int,
        length: Int,
        timeout: Int,
    ): Int {
        transfers += offset to length
        return results.removeFirstOrNull() ?: 0
    }

    override fun releaseInterface(intf: UsbInterface?): Boolean {
        releaseCount++
        return true
    }

    override fun close() {
        closeCount++
    }
}
