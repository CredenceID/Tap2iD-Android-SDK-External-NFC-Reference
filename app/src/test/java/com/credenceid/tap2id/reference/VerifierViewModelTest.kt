package com.credenceid.tap2id.reference

import android.app.Activity
import android.app.Application
import android.content.Context
import android.hardware.usb.UsbManager
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the part of [VerifierViewModel] that runs on the JVM without the Tap2iD SDK: reader
 * choice, the on-screen log, and the guards of `verify` and `cancel`.
 *
 * @implNote `initialize` and the SDK listener need the static `Tap2iDSdk` and `Dispatchers.Main`,
 * so they are left out. States the SDK would produce (`Ready`, `Initializing`) are set by writing
 * the view model's private state flow, which is the only way to reach them here.
 */
class VerifierViewModelTest {
    /**
     * An [Application] that is its own application context and hands out a [UsbManager], as the
     * adapter's constructor expects. `UsbManager` has no public constructor; like `Bitmap` in
     * `ResultSummaryTest`, the android.jar that unit tests run against allows building one by reflection.
     */
    private class TestApplication : Application() {
        private val usbManager: UsbManager =
            UsbManager::class.java.declaredConstructors.first().let { constructor ->
                constructor.isAccessible = true
                constructor.newInstance(*arrayOfNulls<Any>(constructor.parameterCount)) as UsbManager
            }

        override fun getApplicationContext() = this

        override fun getSystemService(name: String): Any? = if (name == Context.USB_SERVICE) usbManager else null
    }

    private val viewModel = VerifierViewModel(TestApplication())

    @Suppress("UNCHECKED_CAST")
    private fun forceState(state: UiState) {
        val field = VerifierViewModel::class.java.getDeclaredField("mutableState")
        field.isAccessible = true
        (field.get(viewModel) as MutableStateFlow<UiState>).value = state
    }

    @Test
    fun `a new view model starts with the default state`() {
        // Arrange / Act
        val state = viewModel.state.value

        // Assert
        assertEquals(UiState(), state)
        assertEquals(ReaderChoice.USB_READER, state.readerChoice)
    }

    @Test
    fun `chooseReader switches the reader before the SDK is initialized`() {
        // Act
        viewModel.chooseReader(ReaderChoice.ANDROID_NFC)

        // Assert
        assertEquals(ReaderChoice.ANDROID_NFC, viewModel.state.value.readerChoice)
    }

    @Test
    fun `chooseReader still works after a failed initialization`() {
        // Arrange
        forceState(UiState(sdk = SdkState.Failed("boom")))

        // Act
        viewModel.chooseReader(ReaderChoice.ANDROID_NFC)

        // Assert
        assertEquals(ReaderChoice.ANDROID_NFC, viewModel.state.value.readerChoice)
    }

    @Test
    fun `chooseReader is ignored once the SDK is ready`() {
        // Arrange
        forceState(UiState(sdk = SdkState.Ready("profile")))

        // Act
        viewModel.chooseReader(ReaderChoice.ANDROID_NFC)

        // Assert
        assertEquals(ReaderChoice.USB_READER, viewModel.state.value.readerChoice)
    }

    @Test
    fun `chooseReader is ignored while the SDK is initializing`() {
        // Arrange
        forceState(UiState(sdk = SdkState.Initializing))

        // Act
        viewModel.chooseReader(ReaderChoice.ANDROID_NFC)

        // Assert
        assertEquals(ReaderChoice.USB_READER, viewModel.state.value.readerChoice)
    }

    @Test
    fun `verify does nothing while the SDK is not ready`() {
        // Arrange
        val before = viewModel.state.value

        // Act
        viewModel.verify(Activity())

        // Assert
        assertFalse(viewModel.state.value.verifying)
        assertEquals(before, viewModel.state.value)
    }

    @Test
    fun `cancel without a running verification changes nothing`() {
        // Arrange
        val before = viewModel.state.value

        // Act
        viewModel.cancel()

        // Assert
        assertEquals(before, viewModel.state.value)
    }

    @Test
    fun `log appends a timestamped line`() {
        // Act
        viewModel.log("hello")

        // Assert
        val lines = viewModel.state.value.log
        assertEquals(1, lines.size)
        assertTrue(lines.single().matches(Regex("""\d{2}:\d{2}:\d{2}\.\d{3} {2}hello""")))
    }

    @Test
    fun `log keeps only the last 200 lines`() {
        // Act
        repeat(250) { viewModel.log("line $it") }

        // Assert
        val lines = viewModel.state.value.log
        assertEquals(200, lines.size)
        assertTrue(lines.first().endsWith("line 50"))
        assertTrue(lines.last().endsWith("line 249"))
    }
}
