package br.com.pokescan.inventory.domain.inventory.photos

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhotoNamingTest {

    @Test
    fun `SKU vira nome de arquivo sem caracteres invalidos`() {
        assertThat(PhotoNaming.baseName("SV01-001-PT-NRM-NM")).isEqualTo("SV01-001-PT-NRM-NM")
        assertThat(PhotoNaming.baseName("SV01/001:PT*NRM?NM")).isEqualTo("SV01_001_PT_NRM_NM")
    }

    @Test
    fun `remove separadores nas pontas e usa CARTA quando nao sobra nada`() {
        assertThat(PhotoNaming.baseName("  PW-12 ÇÃ  ")).isEqualTo("PW-12")
        assertThat(PhotoNaming.baseName("..//..")).isEqualTo("CARTA")
        assertThat(PhotoNaming.baseName("")).isEqualTo("CARTA")
    }

    @Test
    fun `nome do arquivo e limitado a 100 caracteres`() {
        assertThat(PhotoNaming.baseName("A".repeat(300))).hasLength(100)
    }

    @Test
    fun `pasta do lote mantem acentos e espacos e troca o que o Windows proibe`() {
        assertThat(PhotoNaming.folderName("Lote câmera-1a2b3c4d", "id")).isEqualTo("Lote câmera-1a2b3c4d")
        assertThat(PhotoNaming.folderName("Feira 05/12: mesa *1*", "id")).isEqualTo("Feira 05_12_ mesa _1_")
        assertThat(PhotoNaming.folderName("   ", "abcdef1234")).isEqualTo("Lote abcdef12")
        assertThat(PhotoNaming.folderName(null, "abcdef1234")).isEqualTo("Lote abcdef12")
    }

    @Test
    fun `extensao vem do arquivo atual ou jpg`() {
        assertThat(PhotoNaming.extension("IMG_001.PNG")).isEqualTo("png")
        assertThat(PhotoNaming.extension("8f1c.jpeg")).isEqualTo("jpeg")
        assertThat(PhotoNaming.extension("sem-extensao")).isEqualTo("jpg")
        assertThat(PhotoNaming.extension("arquivo.exe")).isEqualTo("jpg")
        assertThat(PhotoNaming.extension(null)).isEqualTo("jpg")
    }

    @Test
    fun `colisao recebe sufixo numerico sem diferenciar maiusculas`() {
        val nome = PhotoNaming.chooseFileName(
            base = "SV01-001-PT-NRM-NM",
            extension = "jpg",
            existingNames = listOf("sv01-001-pt-nrm-nm.jpg", "SV01-001-PT-NRM-NM_2.jpg"),
        )
        assertThat(nome).isEqualTo("SV01-001-PT-NRM-NM_3.jpg")
    }

    @Test
    fun `primeira foto do SKU fica sem sufixo`() {
        assertThat(PhotoNaming.chooseFileName("ABC", "jpg", listOf("OUTRA.jpg"))).isEqualTo("ABC.jpg")
    }

    @Test
    fun `foto que ja tem o nome do SKU na pasta nao e renomeada`() {
        assertThat(PhotoNaming.chooseFileName("ABC", "jpg", listOf("ABC.jpg"), currentName = "ABC_2.jpg"))
            .isEqualTo("ABC_2.jpg")
        // Sobrou so a foto com sufixo (a outra foi apagada): volta para o nome limpo.
        assertThat(PhotoNaming.chooseFileName("ABC", "jpg", emptyList(), currentName = "ABC_2.jpg"))
            .isEqualTo("ABC.jpg")
        assertThat(PhotoNaming.chooseFileName("ABC", "jpg", emptyList(), currentName = "ABC.jpg"))
            .isEqualTo("ABC.jpg")
    }

    @Test
    fun `foto com nome de outro SKU e renomeada`() {
        assertThat(PhotoNaming.chooseFileName("ABC-NM", "jpg", emptyList(), currentName = "ABC-LP.jpg"))
            .isEqualTo("ABC-NM.jpg")
        assertThat(PhotoNaming.isNamedFor("ABC-NM_x.jpg", "ABC-NM")).isFalse()
        assertThat(PhotoNaming.isNamedFor("ABC-NM_12.jpg", "ABC-NM")).isTrue()
    }
}
