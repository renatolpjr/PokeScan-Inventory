package br.com.pokescan.inventory.domain.inventory.carddata

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.domain.inventory.logging.NoOpAppLogger
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ResilientCardDataServiceTest {

    private var now = 100L * DAY
    private val clock = ClockProvider { now }

    private val gourgeist = CardData(
        tcgdexId = "me04-041",
        languageCode = "pt",
        name = "Gourgeist ex",
        setName = "Caos Ascendente",
        setCode = "CRI",
        number = "041",
        printedTotal = 86,
        imageUrl = "https://assets.tcgdex.net/pt/me/me04/041/low.webp",
    )
    private val key = CardLookupKey("CRI", "041", 86, "Gourgeist ex")

    private class FakeCache(var cached: CachedCard? = null, val key: CardLookupKey? = null) : CardDataCache {
        val writes = mutableListOf<Pair<CardData, CardDataSource>>()
        override suspend fun read(tcgdexId: String, languageCode: String) = cached
        override suspend fun write(data: CardData, origin: CardDataSource) {
            writes += data to origin
            cached = CachedCard(data, origin)
        }
        override suspend fun lookupKey(tcgdexId: String, languageCode: String) = key
    }

    private class FakePrimary(var result: RemoteResult) : PrimaryCardSource {
        var calls = 0
        override suspend fun fetch(tcgdexId: String, languageCode: String): RemoteResult {
            calls++
            return result
        }
    }

    private class FakeBackup(var result: RemoteResult, override val isConfigured: Boolean = true) : BackupCardSource {
        var calls = 0
        var lastKey: CardLookupKey? = null
        var lastExternalId: String? = null
        override suspend fun fetch(key: CardLookupKey, tcgdexId: String, languageCode: String, knownExternalId: String?): RemoteResult {
            calls++
            lastKey = key
            lastExternalId = knownExternalId
            return result
        }
    }

    private class MemoryStore : QuotaStateStore {
        var state = QuotaState()
        override suspend fun load() = state
        override suspend fun save(state: QuotaState) {
            this.state = state
        }
    }

    private fun service(cache: FakeCache, primary: FakePrimary, backup: FakeBackup, store: MemoryStore = MemoryStore()) =
        ResilientCardDataService(cache, primary, backup, BackupQuotaGuard(store, clock), clock, NoOpAppLogger)

    private val backupCard = gourgeist.copy(
        name = "Gourgeist ex",
        setName = "Chaos Rising",
        rarity = "Double Rare",
        imageUrl = "https://api.pokewallet.io/images/pk_1?size=low",
        externalId = "pk_1",
    )

    @Test
    fun `cache valido responde sem chamar as APIs`() = runTest {
        val cache = FakeCache(CachedCard(gourgeist.copy(fetchedAt = now - DAY), CardDataSource.TCGDEX))
        val primary = FakePrimary(RemoteResult(FetchOutcome.NotFound))
        val backup = FakeBackup(RemoteResult(FetchOutcome.NotFound))

        val result = service(cache, primary, backup).getCard(CardDataRequest("me04-041", "pt"))

        assertThat(result!!.source).isEqualTo(CardDataSource.CACHE)
        assertThat(result.cachedFrom).isEqualTo(CardDataSource.TCGDEX)
        assertThat(primary.calls).isEqualTo(0)
        assertThat(backup.calls).isEqualTo(0)
    }

    @Test
    fun `cache vencido consulta a TCGdex e grava`() = runTest {
        val cache = FakeCache(CachedCard(gourgeist.copy(fetchedAt = now - 31 * DAY), CardDataSource.TCGDEX))
        val fresh = gourgeist.copy(rarity = "Dupla Rara", fetchedAt = now)
        val primary = FakePrimary(RemoteResult(FetchOutcome.Found(fresh)))
        val backup = FakeBackup(RemoteResult(FetchOutcome.NotFound))

        val result = service(cache, primary, backup).getCard(CardDataRequest("me04-041", "pt"))

        assertThat(result!!.source).isEqualTo(CardDataSource.TCGDEX)
        assertThat(cache.writes.single().second).isEqualTo(CardDataSource.TCGDEX)
        assertThat(backup.calls).isEqualTo(0)
    }

    @Test
    fun `timeout da TCGdex cai na PokeWallet pela chave sigla e numero`() = runTest {
        val cache = FakeCache(key = key)
        val primary = FakePrimary(RemoteResult(FetchOutcome.Failed(FailureKind.TIMEOUT, "4 s")))
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard), remainingHour = 99))

        val result = service(cache, primary, backup).getCard(CardDataRequest("me04-041", "pt"))

        assertThat(result!!.source).isEqualTo(CardDataSource.POKEWALLET)
        assertThat(result.data.rarity).isEqualTo("Double Rare")
        assertThat(result.data.tcgdexId).isEqualTo("me04-041")
        assertThat(backup.lastKey!!.normalized).isEqualTo("CRI-41")
        assertThat(cache.writes.single().second).isEqualTo(CardDataSource.POKEWALLET)
    }

    @Test
    fun `429 e 404 da TCGdex tambem acionam o backup`() = runTest {
        for (outcome in listOf(FetchOutcome.Failed(FailureKind.RATE_LIMITED, "429"), FetchOutcome.NotFound)) {
            val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))
            val result = service(FakeCache(key = key), FakePrimary(RemoteResult(outcome)), backup)
                .getCard(CardDataRequest("me04-041", "pt"))
            assertThat(result!!.source).isEqualTo(CardDataSource.POKEWALLET)
        }
    }

    @Test
    fun `raridade que falta na TCGdex e completada pelo backup mantendo o nome do idioma`() = runTest {
        val cache = FakeCache(
            CachedCard(gourgeist.copy(fetchedAt = now - DAY), CardDataSource.TCGDEX),
            key = key,
        )
        val primary = FakePrimary(RemoteResult(FetchOutcome.Found(gourgeist.copy(fetchedAt = now))))
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))

        val result = service(cache, primary, backup).getCard(CardDataRequest("me04-041", "pt", requireRarity = true))

        assertThat(result!!.source).isEqualTo(CardDataSource.TCGDEX)
        assertThat(result.complementedBy).isEqualTo(CardDataSource.POKEWALLET)
        assertThat(result.data.rarity).isEqualTo("Double Rare")
        assertThat(result.data.setName).isEqualTo("Caos Ascendente")
        // A raridade em inglês não vai para o catálogo da TCGdex.
        assertThat(cache.writes.last().second).isEqualTo(CardDataSource.POKEWALLET)
    }

    @Test
    fun `id da PokeWallet ja conhecido e reaproveitado`() = runTest {
        val cache = FakeCache(
            CachedCard(gourgeist.copy(externalId = "pk_1", fetchedAt = now - 40 * DAY), CardDataSource.POKEWALLET),
            key = key,
        )
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))
        service(cache, FakePrimary(RemoteResult(FetchOutcome.Failed(FailureKind.NETWORK, "offline"))), backup)
            .getCard(CardDataRequest("me04-041", "pt"))
        assertThat(backup.lastExternalId).isEqualTo("pk_1")
    }

    @Test
    fun `circuito aberto nao chama o backup e devolve o cache vencido`() = runTest {
        val store = MemoryStore().apply { state = QuotaState(openUntil = now + 10 * 60_000L) }
        val cache = FakeCache(CachedCard(gourgeist.copy(fetchedAt = now - 40 * DAY), CardDataSource.TCGDEX), key = key)
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))

        val result = service(cache, FakePrimary(RemoteResult(FetchOutcome.Failed(FailureKind.SERVER, "503"))), backup, store)
            .getCard(CardDataRequest("me04-041", "pt"))

        assertThat(backup.calls).isEqualTo(0)
        assertThat(result!!.source).isEqualTo(CardDataSource.CACHE)
        assertThat(result.stale).isTrue()
    }

    @Test
    fun `allowBackup falso nao usa a PokeWallet`() = runTest {
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))
        val result = service(FakeCache(key = key), FakePrimary(RemoteResult(FetchOutcome.NotFound)), backup)
            .getCard(CardDataRequest("me04-041", "pt", allowBackup = false))
        assertThat(result).isNull()
        assertThat(backup.calls).isEqualTo(0)
    }

    @Test
    fun `falhas seguidas do backup abrem o circuito`() = runTest {
        val store = MemoryStore()
        val backup = FakeBackup(RemoteResult(FetchOutcome.Failed(FailureKind.TIMEOUT, "6 s")))
        val primary = FakePrimary(RemoteResult(FetchOutcome.Failed(FailureKind.TIMEOUT, "4 s")))
        repeat(4) { service(FakeCache(key = key), primary, backup, store).getCard(CardDataRequest("me04-041", "pt")) }
        // A 4ª consulta já encontra o circuito aberto.
        assertThat(backup.calls).isEqualTo(3)
        assertThat(store.state.openUntil).isGreaterThan(now)
    }

    @Test
    fun `sem chave configurada nao tenta o backup`() = runTest {
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)), isConfigured = false)
        val result = service(FakeCache(key = key), FakePrimary(RemoteResult(FetchOutcome.NotFound)), backup)
            .getCard(CardDataRequest("me04-041", "pt"))
        assertThat(result).isNull()
        assertThat(backup.calls).isEqualTo(0)
    }

    @Test
    fun `chines consulta a PokeWallet antes da TCGdex`() = runTest {
        val primary = FakePrimary(RemoteResult(FetchOutcome.Found(gourgeist.copy(languageCode = "zh-tw", fetchedAt = now))))
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))

        val result = service(FakeCache(key = key), primary, backup).getCard(CardDataRequest("SK-020", "zh-tw"))

        assertThat(result!!.source).isEqualTo(CardDataSource.POKEWALLET)
        assertThat(backup.calls).isEqualTo(1)
        assertThat(primary.calls).isEqualTo(0)
    }

    @Test
    fun `chines sem resposta da PokeWallet ainda usa a TCGdex sem chamar o backup de novo`() = runTest {
        val primary = FakePrimary(RemoteResult(FetchOutcome.Found(gourgeist.copy(languageCode = "zh-tw", fetchedAt = now))))
        val backup = FakeBackup(RemoteResult(FetchOutcome.NotFound))

        val result = service(FakeCache(key = key), primary, backup).getCard(CardDataRequest("SK-020", "zh-tw"))

        assertThat(result!!.source).isEqualTo(CardDataSource.TCGDEX)
        assertThat(backup.calls).isEqualTo(1)
        assertThat(primary.calls).isEqualTo(1)
    }

    @Test
    fun `carta baixada da PokeWallet sem raridade fica no cache sem gastar cota`() = runTest {
        val pikachu = gourgeist.copy(tcgdexId = "pw-a4e3", languageCode = "zh-tw", name = "Pikachu", rarity = null, fetchedAt = now - DAY)
        val primary = FakePrimary(RemoteResult(FetchOutcome.NotFound))
        val backup = FakeBackup(RemoteResult(FetchOutcome.Found(backupCard)))

        val result = service(FakeCache(CachedCard(pikachu, CardDataSource.POKEWALLET), key), primary, backup)
            .getCard(CardDataRequest("pw-a4e3", "zh-tw", requireRarity = true))

        assertThat(result!!.source).isEqualTo(CardDataSource.CACHE)
        assertThat(primary.calls + backup.calls).isEqualTo(0)
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
