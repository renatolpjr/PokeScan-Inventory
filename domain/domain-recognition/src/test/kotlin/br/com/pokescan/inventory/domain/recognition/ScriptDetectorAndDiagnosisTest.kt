package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.RecognitionIssue
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ScriptDetectorAndDiagnosisTest {

    @Test
    fun `ideogramas sem kana sao chines`() {
        assertThat(ScriptDetector.detect("皮卡丘 HP60 036/103")).isEqualTo("zh")
    }

    @Test
    fun `kana indica japones`() {
        assertThat(ScriptDetector.detect("ピカチュウ HP60")).isEqualTo("ja")
    }

    @Test
    fun `poucos kana trocados pelo OCR no meio de muito hanzi continuam chines`() {
        // Texto de ataque chinês com dois ideogramas lidos como kana pelo reconhecedor japonês.
        val texto = "伊布ex 虹色因子 这只宝可梦可以从手牌中使出 石英闪耀 进化 场上 宝可梦 のニ 246/208"
        assertThat(ScriptDetector.detect(texto)).isEqualTo("zh")
        assertThat(ScriptDetector.detect("ピカチュウ 特性 でんきだま ワザ ー・ー")).isEqualTo("ja")
    }

    @Test
    fun `texto latino ou ruido isolado nao define escrita`() {
        assertThat(ScriptDetector.detect("Gourgeist ex 270 CRI EN 041/086")).isNull()
        assertThat(ScriptDetector.detect("Pikachu 丘")).isNull()
    }

    @Test
    fun `diagnostico ida e volta com e sem detalhe`() {
        val withDetail = RecognitionDiagnosis(RecognitionIssue.CATALOGO_IDIOMA_AUSENTE, "zh-tw")
        val plain = RecognitionDiagnosis(RecognitionIssue.TEXTO_ILEGIVEL)

        assertThat(withDetail.encode()).isEqualTo("CATALOGO_IDIOMA_AUSENTE:zh-tw")
        assertThat(RecognitionDiagnosis.decode(withDetail.encode())).isEqualTo(withDetail)
        assertThat(RecognitionDiagnosis.decode(plain.encode())).isEqualTo(plain)
        assertThat(RecognitionDiagnosis.decode("SEM_CANDIDATAS:CRI 041/086"))
            .isEqualTo(RecognitionDiagnosis(RecognitionIssue.SEM_CANDIDATAS, "CRI 041/086"))
    }

    @Test
    fun `codigo desconhecido ou vazio vira null`() {
        assertThat(RecognitionDiagnosis.decode(null)).isNull()
        assertThat(RecognitionDiagnosis.decode("")).isNull()
        assertThat(RecognitionDiagnosis.decode("OUTRO")).isNull()
    }
}
