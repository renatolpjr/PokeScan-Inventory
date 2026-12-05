package br.com.pokescan.inventory.domain.inventory.pricing

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MypPriceResolverTest {

    private class FakeGateway(
        val byCode: Map<String, MypProduct> = emptyMap(),
        val byName: Map<String, List<MypProduct>> = emptyMap(),
    ) : MypCardsGateway {
        val codeCalls = mutableListOf<String>()
        val nameCalls = mutableListOf<String>()

        override suspend fun productByCode(cardCode: String): MypLookup {
            codeCalls += cardCode
            return byCode[cardCode]?.let { MypLookup.Found(it) } ?: MypLookup.NotFound
        }

        override suspend fun productById(internalCode: Long): MypLookup =
            byCode.values.firstOrNull { it.internalCode == internalCode }?.let { MypLookup.Found(it) } ?: MypLookup.NotFound

        override suspend fun searchByName(name: String): List<MypProduct> {
            nameCalls += name
            return byName[name].orEmpty()
        }
    }

    private class MemoryStore : MypSetFormatStore {
        val data = mutableMapOf<String, MypSetKnowledge>()
        override suspend fun get(setId: String) = data[setId]
        override suspend fun recordSuccess(setId: String, editionCode: String?, format: MypCodeFormat) {
            val old = data[setId]
            data[setId] = MypSetKnowledge(setId, editionCode, format, (old?.successes ?: 0) + 1, old?.failures ?: 0)
        }
        override suspend fun recordFailure(setId: String) {
            val old = data[setId] ?: MypSetKnowledge(setId, null, null)
            data[setId] = old.copy(failures = old.failures + 1)
        }
    }

    private fun product(code: String, edition: String) = MypProduct(
        internalCode = code.hashCode().toLong(), cardCode = code, editionCode = edition,
        minPrice = 1.0, avgPrice = 2.0, prices = emptyList(), link = null,
    )

    private fun target(localId: String, names: List<String> = emptyList(), total: Int = 82, code: String? = "RO") =
        PriceTarget("base5-$localId", "base5", localId, total, code, names)

    @Test
    fun `aprende pela busca por nome e depois acerta direto pelo codigo`() = runTest {
        val dark = product("pokemon_tr_028/82", "TR")
        val other = product("pokemon_tr_005/82", "TR")
        val gateway = FakeGateway(
            byCode = mapOf(other.cardCode to other, dark.cardCode to dark),
            byName = mapOf("Dark Magneton" to listOf(dark)),
        )
        val store = MemoryStore()
        val resolver = MypPriceResolver(gateway, store)

        val first = resolver.resolve(target("28", listOf("Dark Magneton")))
        assertThat(first).isInstanceOf(PriceResolution.Found::class.java)
        assertThat(store.data["base5"]?.editionCode).isEqualTo("TR")

        // Segunda carta da coleção: 1 chamada pelo formato aprendido, sem busca por nome.
        gateway.nameCalls.clear(); gateway.codeCalls.clear()
        val second = resolver.resolve(target("5", listOf("Qualquer")))
        assertThat((second as PriceResolution.Found).product.cardCode).isEqualTo("pokemon_tr_005/82")
        assertThat(gateway.codeCalls).containsExactly("pokemon_tr_005/82")
        assertThat(gateway.nameCalls).isEmpty()
    }

    @Test
    fun `tenta as variacoes de zeros e aprende a que funcionou`() = runTest {
        val card = product("pokemon_cri_41/086", "CRI")
        val gateway = FakeGateway(byCode = mapOf(card.cardCode to card))
        val store = MemoryStore()
        val resolver = MypPriceResolver(gateway, store)

        val result = resolver.resolve(target("041", total = 86, code = "CRI").copy(setId = "me04"))
        assertThat(result).isInstanceOf(PriceResolution.Found::class.java)
        assertThat(gateway.codeCalls).containsExactly(
            "pokemon_cri_041/86", "pokemon_cri_041/086", "pokemon_cri_41/86", "pokemon_cri_41/086",
        ).inOrder()
        assertThat(store.data["me04"]?.format).isEqualTo(MypCodeFormat("pokemon_cri_", null, "/086"))
    }

    @Test
    fun `nao encontrado registra falha da colecao`() = runTest {
        val store = MemoryStore()
        val result = MypPriceResolver(FakeGateway(), store).resolve(target("1"))
        assertThat(result).isInstanceOf(PriceResolution.NotFound::class.java)
        assertThat(store.data["base5"]?.failures).isEqualTo(1)
    }

    @Test
    fun `colecao japonesa tenta o codigo com a sigla antes da busca por nome`() = runTest {
        val fezandipiti = product("pokemon_sv6_108/101", "SV6")
        val western = product("pokemon_twm_096/167", "TWM")
        val gateway = FakeGateway(
            byCode = mapOf(fezandipiti.cardCode to fezandipiti),
            byName = mapOf("Fezandipiti" to listOf(western)),
        )
        val resolver = MypPriceResolver(gateway, MemoryStore())

        val result = resolver.resolve(
            PriceTarget("SV6-108", "SV6", "108", 101, "SV6", listOf("Fezandipiti"), codeFirst = true),
        )

        assertThat(result).isInstanceOf(PriceResolution.Found::class.java)
        assertThat((result as PriceResolution.Found).product.cardCode).isEqualTo("pokemon_sv6_108/101")
        assertThat(gateway.codeCalls.first()).isEqualTo("pokemon_sv6_108/101")
        assertThat(gateway.nameCalls).isEmpty()
    }

    @Test
    fun `colecao da PokeWallet tenta o codigo com a sigla sem ponto antes da busca por nome`() = runTest {
        val eevee = product("pokemon_csv95c_246/208", "CSV95C")
        val gateway = FakeGateway(byCode = mapOf(eevee.cardCode to eevee))
        val store = MemoryStore()
        val resolver = MypPriceResolver(gateway, store)

        val result = resolver.resolve(
            PriceTarget("pw-abc", "pw--243", "246", 208, "CSV9.5C", listOf("Eevee ex")),
        )

        assertThat((result as PriceResolution.Found).product.cardCode).isEqualTo("pokemon_csv95c_246/208")
        assertThat(gateway.codeCalls.first()).isEqualTo("pokemon_csv95c_246/208")
        assertThat(gateway.nameCalls).isEmpty()
        assertThat(result.attempts.single()).contains("encontrada")
        assertThat(store.data["pw--243"]?.format?.prefix).isEqualTo("pokemon_csv95c_")
    }
}
