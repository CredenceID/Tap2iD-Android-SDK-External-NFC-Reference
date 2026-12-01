package android.hardware.usb

/**
 * Test doubles for finding and opening a reader, the counterpart of `UsbTestFakes.kt` for
 * `UsbCcidLinkFactory`.
 *
 * Lives in the `android.hardware.usb` package for the same reason: the stubs' constructors are
 * package-private, so only a same-package subclass can be built on the JVM.
 */

/**
 * An endpoint that reports a fixed transfer type and direction, which is all
 * `UsbCcidLinkFactory` reads when it looks for the bulk endpoints.
 *
 * @param endpointType one of the `UsbConstants.USB_ENDPOINT_XFER_*` values
 * @param endpointDirection `UsbConstants.USB_DIR_IN` or `UsbConstants.USB_DIR_OUT`
 */
internal class FakeUsbEndpoint(
    private val endpointType: Int,
    private val endpointDirection: Int,
) : UsbEndpoint() {
    override fun getType(): Int = endpointType

    override fun getDirection(): Int = endpointDirection
}

/**
 * An interface with a fixed class, number, name and endpoint list.
 *
 * @param interfaceId the interface number the CCID descriptor is matched against
 * @param interfaceName the interface string, or null when the device gives none
 * @param klass the interface class; `UsbConstants.USB_CLASS_CSCID` for a smart card reader
 * @param endpoints the endpoints, in the order the device lists them
 */
internal class FakeUsbInterface(
    private val interfaceId: Int,
    private val interfaceName: String?,
    private val klass: Int,
    private val endpoints: List<UsbEndpoint>,
) : UsbInterface() {
    override fun getId(): Int = interfaceId

    override fun getName(): String? = interfaceName

    override fun getInterfaceClass(): Int = klass

    override fun getEndpointCount(): Int = endpoints.size

    override fun getEndpoint(index: Int): UsbEndpoint = endpoints[index]
}

/**
 * A device with fixed identity strings and interfaces.
 *
 * @param manufacturer the manufacturer string, or null
 * @param product the product string, or null
 * @param deviceVersion the `bcdDevice` release string
 * @param vendor the USB vendor id
 * @param productCode the USB product id
 * @param node the device name, the key `UsbManager.getDeviceList` uses
 * @param interfaces the interfaces, in the order the device lists them
 */
internal class FakeUsbDevice(
    private val manufacturer: String?,
    private val product: String?,
    private val deviceVersion: String,
    private val vendor: Int,
    private val productCode: Int,
    private val node: String,
    private val interfaces: List<UsbInterface>,
) : UsbDevice() {
    override fun getManufacturerName(): String? = manufacturer

    override fun getProductName(): String? = product

    override fun getVersion(): String = deviceVersion

    override fun getVendorId(): Int = vendor

    override fun getProductId(): Int = productCode

    override fun getDeviceName(): String = node

    override fun getInterfaceCount(): Int = interfaces.size

    override fun getInterface(index: Int): UsbInterface = interfaces[index]
}

/**
 * A manager over a fixed device list whose permission and open answers a test sets.
 *
 * @param devices the attached devices, keyed by device name
 * @param permitted what `hasPermission` answers
 * @param connection what `openDevice` answers, null to simulate a device that cannot be opened
 */
internal class FakeUsbManager(
    private val devices: Map<String, UsbDevice>,
    private val permitted: Boolean = true,
    private val connection: UsbDeviceConnection? = null,
) : UsbManager() {
    override fun getDeviceList(): HashMap<String, UsbDevice> = HashMap(devices)

    override fun hasPermission(device: UsbDevice?): Boolean = permitted

    override fun openDevice(device: UsbDevice?): UsbDeviceConnection? = connection
}

/**
 * A connection that serves fixed raw descriptors and a scripted answer to `claimInterface`,
 * recording what the factory does with the interface afterwards.
 *
 * @param descriptors what `getRawDescriptors` returns, null for a device that gives none
 * @param claims what `claimInterface` answers
 */
internal class DescriptorUsbConnection(
    private val descriptors: ByteArray?,
    private val claims: Boolean = true,
) : UsbDeviceConnection() {
    /** How many times `releaseInterface` was called. */
    var releaseCount = 0
        private set

    /** How many times `close` was called. */
    var closeCount = 0
        private set

    override fun getRawDescriptors(): ByteArray? = descriptors

    override fun claimInterface(
        intf: UsbInterface?,
        force: Boolean,
    ): Boolean = claims

    override fun releaseInterface(intf: UsbInterface?): Boolean {
        releaseCount++
        return true
    }

    override fun close() {
        closeCount++
    }
}
