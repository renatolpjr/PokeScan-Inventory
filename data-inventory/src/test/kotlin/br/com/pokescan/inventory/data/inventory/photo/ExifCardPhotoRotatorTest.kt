package br.com.pokescan.inventory.data.inventory.photo

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import br.com.pokescan.inventory.domain.inventory.photo.PhotoRotationResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Girar grava a orientação EXIF no próprio arquivo; sem escrita, grava uma cópia no app. */
@RunWith(RobolectricTestRunner::class)
class ExifCardPhotoRotatorTest {

    @get:Rule
    val pasta = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var foto: File
    private lateinit var pixelsOriginais: ByteArray

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        foto = pasta.newFile("carta.jpg")
        javaClass.getResourceAsStream("/foto_carta.jpg")!!.use { input -> foto.outputStream().use { input.copyTo(it) } }
        pixelsOriginais = jpegScan(foto.readBytes())
    }

    @After
    fun tearDown() {
        foto.setWritable(true)
        File(context.filesDir, "fotos").deleteRecursively()
    }

    private fun rotator(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        ExifCardPhotoRotator(context, StandardTestDispatcher(scheduler))

    private fun orientacao(file: File): Int =
        ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)

    @Test
    fun `girar soma ao giro que a foto ja tinha e grava no proprio arquivo`() = runTest {
        val girar = rotator(testScheduler)
        val uri = foto.absolutePath

        assertThat(girar.rotate(uri, 90)).isEqualTo(PhotoRotationResult.Saved(uri))
        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_90)

        girar.rotate(uri, 90)
        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_180)

        girar.rotate(uri, -90) // anti-horário desfaz um quarto de volta
        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_90)

        girar.rotate(uri, 270)
        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_NORMAL)
    }

    @Test
    fun `giro pelo EXIF nao recomprime a imagem`() = runTest {
        rotator(testScheduler).rotate(foto.absolutePath, 270)

        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_270)
        assertThat(jpegScan(foto.readBytes())).isEqualTo(pixelsOriginais)
    }

    @Test
    fun `caminho absoluto e zero graus nao mexe no arquivo`() = runTest {
        val girar = rotator(testScheduler)
        val antes = foto.readBytes()

        assertThat(girar.rotate(foto.absolutePath, 360)).isEqualTo(PhotoRotationResult.Saved(foto.absolutePath))
        assertThat(foto.readBytes()).isEqualTo(antes)

        girar.rotate(foto.absolutePath, 180)
        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_180)
    }

    @Test
    fun `sem permissao de escrita grava uma copia girada no app e o original fica intacto`() = runTest {
        val antes = foto.readBytes()
        foto.setWritable(false)

        val resultado = rotator(testScheduler).rotate(foto.absolutePath, 90)

        assertThat(resultado).isInstanceOf(PhotoRotationResult.SavedCopy::class.java)
        val copia = File(context.filesDir, "fotos").listFiles()!!.single()
        assertThat((resultado as PhotoRotationResult.SavedCopy).uri).endsWith(copia.name)
        assertThat(copia.name).startsWith("carta_")
        assertThat(orientacao(copia)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_90)
        assertThat(foto.readBytes()).isEqualTo(antes)
    }

    @Test
    fun `orientacao indefinida (0) conta como normal ao girar`() = runTest {
        ExifInterface(foto).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED.toString())
            saveAttributes()
        }

        rotator(testScheduler).rotate(foto.absolutePath, 90)

        assertThat(orientacao(foto)).isEqualTo(ExifInterface.ORIENTATION_ROTATE_90)
    }

    @Test
    fun `foto que nao existe falha sem criar copia`() = runTest {
        val resultado = rotator(testScheduler).rotate(File(pasta.root, "sumiu.jpg").absolutePath, 90)

        assertThat(resultado).isInstanceOf(PhotoRotationResult.Failed::class.java)
        assertThat(File(context.filesDir, "fotos").listFiles().orEmpty()).isEmpty()
    }

    /** Dados comprimidos da imagem (do marcador SOS até o fim): iguais = sem recompressão. */
    private fun jpegScan(bytes: ByteArray): ByteArray {
        val sos = (0 until bytes.size - 1).first { bytes[it] == 0xFF.toByte() && bytes[it + 1] == 0xDA.toByte() }
        return bytes.copyOfRange(sos, bytes.size)
    }
}
