package br.com.pokescan.inventory.data.inventory.photos

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Organização por arquivos (Android 8/9): mover, renomear, copiar e colisões. */
class FilePhotoMoverTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val appDir by lazy { tmp.newFolder("files") }
    private val pictures by lazy { File(appDir, "Pictures/PokeScan") }
    private val mover by lazy { FilePhotoMover(targetRoot = pictures, appDirs = listOf(appDir)) }

    private fun cameraPhoto(name: String = "8f1c.jpg", content: String = "foto"): File =
        File(appDir, "scans/lote1/$name").apply {
            parentFile!!.mkdirs()
            writeText(content)
        }

    @Test
    fun `foto da camera e movida para a pasta do lote com o SKU`() {
        val original = cameraPhoto()

        val placed = mover.place(original, null, "Lote câmera-1", "SV01-001-PT-NRM-NM") { null }

        assertThat(placed).isEqualTo(File(pictures, "Lote câmera-1/SV01-001-PT-NRM-NM.jpg"))
        assertThat(placed!!.readText()).isEqualTo("foto")
        assertThat(original.exists()).isFalse()
    }

    @Test
    fun `segunda foto do mesmo SKU recebe sufixo`() {
        mover.place(cameraPhoto("a.jpg", "1"), null, "L", "ABC") { null }

        val second = mover.place(cameraPhoto("b.jpg", "2"), null, "L", "ABC") { null }

        assertThat(second!!.name).isEqualTo("ABC_2.jpg")
        assertThat(File(pictures, "L/ABC.jpg").readText()).isEqualTo("1")
    }

    @Test
    fun `foto ja organizada com o mesmo SKU fica como esta`() {
        val placed = mover.place(cameraPhoto(), null, "L", "ABC") { null }!!

        val again = mover.place(placed, null, "L", "ABC") { null }

        assertThat(again).isEqualTo(placed)
        assertThat(File(pictures, "L").list()!!.toList()).containsExactly("ABC.jpg")
    }

    @Test
    fun `SKU novo renomeia a foto organizada`() {
        val placed = mover.place(cameraPhoto(), null, "L", "ABC-NM") { null }!!

        val renamed = mover.place(placed, null, "L", "ABC-EX") { null }

        assertThat(renamed!!.name).isEqualTo("ABC-EX.jpg")
        assertThat(placed.exists()).isFalse()
    }

    @Test
    fun `foto importada e copiada e o original do usuario fica`() {
        val userPhoto = tmp.newFile("DCIM_0001.PNG").apply { writeText("galeria") }

        val placed = mover.place(
            sourceFile = null,
            sourceDisplayName = "DCIM_0001.PNG",
            folderName = "Lote galeria-2",
            baseName = "ABC",
        ) { userPhoto.inputStream() }

        assertThat(placed!!.name).isEqualTo("ABC.png")
        assertThat(placed.readText()).isEqualTo("galeria")
        assertThat(userPhoto.exists()).isTrue()
    }

    @Test
    fun `arquivo fora das pastas do app nunca e apagado`() {
        val outside = tmp.newFile("fora.jpg").apply { writeText("x") }

        val placed = mover.place(outside, null, "L", "ABC") { outside.inputStream() }

        assertThat(placed!!.readText()).isEqualTo("x")
        assertThat(outside.exists()).isTrue()
    }

    @Test
    fun `sem conteudo para copiar devolve null e nao deixa arquivo vazio`() {
        val placed = mover.place(null, "x.jpg", "L", "ABC") { null }

        assertThat(placed).isNull()
        // Link sem permissão (importação antiga): não deixa pasta vazia do lote.
        assertThat(File(pictures, "L").exists()).isFalse()
    }
}
