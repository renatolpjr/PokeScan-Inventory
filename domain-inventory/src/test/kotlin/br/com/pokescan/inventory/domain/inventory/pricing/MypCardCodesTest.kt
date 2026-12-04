package br.com.pokescan.inventory.domain.inventory.pricing

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MypCardCodesTest {

    @Test
    fun `normaliza numero tirando zeros a esquerda`() {
        assertThat(MypCardCodes.normalizeNumber("041")).isEqualTo("41")
        assertThat(MypCardCodes.normalizeNumber("000")).isEqualTo("0")
        assertThat(MypCardCodes.normalizeNumber("tg05")).isEqualTo("TG5")
        assertThat(MypCardCodes.normalizeNumber("SWSH001")).isEqualTo("SWSH1")
        assertThat(MypCardCodes.normalizeNumber("GG01a")).isEqualTo("GG01A")
    }

    @Test
    fun `aprende formatos reais do MYP`() {
        assertThat(MypCardCodes.learn("pokemon_cri_041/086", "041"))
            .isEqualTo(MypCodeFormat("pokemon_cri_", 3, "/086"))
        assertThat(MypCardCodes.learn("pokemon_tr_028/82", "28"))
            .isEqualTo(MypCodeFormat("pokemon_tr_", 3, "/82"))
        assertThat(MypCardCodes.learn("pokemon_n2_026", "26"))
            .isEqualTo(MypCodeFormat("pokemon_n2_", 3, ""))
        // Erro de digitação no prefixo também é aprendido literalmente.
        assertThat(MypCardCodes.learn("pokemomn_sm4s_021/050", "21"))
            .isEqualTo(MypCodeFormat("pokemomn_sm4s_", 3, "/050"))
        // Número sem zero à esquerda: largura desconhecida.
        assertThat(MypCardCodes.learn("pokemon_cri_102/086", "102"))
            .isEqualTo(MypCodeFormat("pokemon_cri_", null, "/086"))
    }

    @Test
    fun `nao aprende com o codigo de outra carta`() {
        assertThat(MypCardCodes.learn("pokemon_cri_042/086", "041")).isNull()
    }

    @Test
    fun `variacoes de zeros na ordem combinada`() {
        val codes = MypCardCodes.candidates("041", 86, "CRI", learned = null)
        assertThat(codes).containsExactly(
            "pokemon_cri_041/86",
            "pokemon_cri_041/086",
            "pokemon_cri_41/86",
            "pokemon_cri_41/086",
            "pokemon_cri_041",
        ).inOrder()
    }

    @Test
    fun `formato aprendido vem primeiro`() {
        val learned = MypCodeFormat("pokemon_tr_", 3, "/82")
        val codes = MypCardCodes.candidates("5", 82, "RO", learned)
        assertThat(codes.first()).isEqualTo("pokemon_tr_005/82")
    }

    @Test
    fun `galeria de treinadores usa a colecao principal e letras minusculas`() {
        val learned = MypCardCodes.learn("pokemon_brs_tg11/172", "TG11")
        assertThat(learned).isEqualTo(MypCodeFormat("pokemon_brs_", null, "/172", lowercaseLetters = true))
        assertThat(MypCardCodes.candidates("TG05", 30, "BRS:TG", learned).first()).isEqualTo("pokemon_brs_tg05/172")
        assertThat(MypCardCodes.defaultPrefix("BRS:TG")).isEqualTo("pokemon_brs_")
    }

    @Test
    fun `merge mantem largura conhecida`() {
        val old = MypCodeFormat("pokemon_cri_", 3, "/086")
        val new = MypCodeFormat("pokemon_cri_", null, "/086")
        assertThat(MypCardCodes.merge(old, new)).isEqualTo(old)
        val other = MypCodeFormat("pokemon_xyz_", null, "/10")
        assertThat(MypCardCodes.merge(old, other)).isEqualTo(other)
    }

    @Test
    fun `busca por nome escolhe a edicao certa`() {
        val results = listOf(
            product("pokemon_cri_041/086", "CRI"),
            product("pokemon_cri_102/086", "CRI"),
            product("pokemon_m4_041/083", "M4"),
        )
        val pick = MypCardCodes.pickFromSearch(results, "041", 86, listOf("CRI"), null)
        assertThat(pick?.cardCode).isEqualTo("pokemon_cri_041/086")
    }

    @Test
    fun `busca por nome usa o total quando a sigla difere`() {
        // TCGdex diz "RO", o MYP chama Team Rocket de "TR".
        val results = listOf(
            product("pokemon_tr_028/82", "TR"),
            product("pokemon_g1_028/132", "G1"),
        )
        val pick = MypCardCodes.pickFromSearch(results, "28", 82, listOf("RO"), null)
        assertThat(pick?.cardCode).isEqualTo("pokemon_tr_028/82")
    }

    @Test
    fun `busca ambigua nao escolhe`() {
        val results = listOf(
            product("pokemon_aaa_010/100", "AAA"),
            product("pokemon_bbb_010/100", "BBB"),
        )
        assertThat(MypCardCodes.pickFromSearch(results, "10", 100, listOf("ZZZ"), null)).isNull()
    }

    private fun product(code: String, edition: String) = MypProduct(
        internalCode = code.hashCode().toLong(),
        cardCode = code,
        editionCode = edition,
        minPrice = null,
        avgPrice = null,
        prices = emptyList(),
        link = null,
    )

    @Test
    fun `sigla com ponto vira a do MYP sem ponto e o total impresso entra no codigo`() {
        assertThat(MypCardCodes.normalizeEdition("CSV9.5C")).isEqualTo("CSV95C")
        assertThat(MypCardCodes.defaultPrefix("CSV9.5C")).isEqualTo("pokemon_csv95c_")
        val eevee = MypCardCodes.candidates("246", 208, "CSV9.5C", null, maxCandidates = 20)
        assertThat(eevee.first()).isEqualTo("pokemon_csv95c_246/208")
        assertThat(eevee).contains("pokemon_csv9.5c_246/208")
        assertThat(MypCardCodes.candidates("36", 103, "30THC", null, maxCandidates = 20))
            .contains("pokemon_30thc_036/103")
    }

    @Test
    fun `busca por nome reconhece a edicao CSV95C pela sigla impressa com ponto`() {
        val eevee = MypProduct(1, "pokemon_csv95c_246/208", "CSV95C", null, null, emptyList(), null)
        val outra = MypProduct(2, "pokemon_sv8a_246/187", "SV8A", null, null, emptyList(), null)
        val pick = MypCardCodes.pickFromSearch(listOf(outra, eevee), "246", null, listOf("CSV9.5C"), null)
        assertThat(pick).isEqualTo(eevee)
    }
}
