package br.com.pokescan.inventory.feature.capture.saf

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FolderImageScannerTest {
    @Test
    fun `filtra extensoes validas e ignora ocultos`() {
        assertThat(FolderImageScanner.isSupportedImageFile("foto.jpg", false)).isTrue()
        assertThat(FolderImageScanner.isSupportedImageFile("foto.JPEG", false)).isTrue()
        assertThat(FolderImageScanner.isSupportedImageFile("foto.png", false)).isTrue()
        assertThat(FolderImageScanner.isSupportedImageFile("foto.webp", false)).isTrue()
        assertThat(FolderImageScanner.isSupportedImageFile("foto.heic", false)).isTrue()

        assertThat(FolderImageScanner.isSupportedImageFile(".hidden.jpg", true)).isFalse()
        assertThat(FolderImageScanner.isSupportedImageFile("nota.txt", false)).isFalse()
        assertThat(FolderImageScanner.isSupportedImageFile(null, false)).isFalse()
    }

    @Test
    fun `ordena caminhos deterministicamente`() {
        val sorted = FolderImageScanner.sortByRelativePathDeterministic(
            listOf(
                "B/pikachu.jpg",
                "a/charizard.jpg",
                "a/Bulbasaur.jpg",
            ),
        )

        assertThat(sorted).containsExactly(
            "a/Bulbasaur.jpg",
            "a/charizard.jpg",
            "B/pikachu.jpg",
        ).inOrder()
    }
}
