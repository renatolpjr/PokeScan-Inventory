package br.com.pokescan.inventory.data.inventory.csv

import br.com.pokescan.inventory.core.model.CsvEncoding
import br.com.pokescan.inventory.core.model.CsvMode
import br.com.pokescan.inventory.core.model.CsvSeparator
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.core.model.PriceFormat
import com.google.common.truth.Truth.assertThat
import java.nio.charset.StandardCharsets
import org.junit.Test

class CsvExporterTest {
    private val exporter = CsvExporter()

    @Test
    fun `cabecalho tem 37 colunas na ordem exata`() {
        assertThat(CsvExporter.HEADERS).hasSize(37)
        assertThat(CsvExporter.HEADERS.first()).isEqualTo("id")
        assertThat(CsvExporter.HEADERS[35]).isEqualTo("tcgdex_id")
        assertThat(CsvExporter.HEADERS.last()).isEqualTo("original_name")
    }

    @Test
    fun `carta japonesa sai com nome latino e o impresso na ultima coluna`() {
        val row = sampleRow(name = "Charizard ex").copy(originalName = "リザードンex")
        val completo = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.COMPLETO, csvIncludeBom = false)))
        val enxuto = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.ENXUTO, csvIncludeBom = false)))
        val cols = parseCsvLine(completo.lines()[1])
        assertThat(cols).hasSize(37)
        assertThat(cols[3]).isEqualTo("Charizard ex")
        assertThat(cols[36]).isEqualTo("リザードンex")
        assertThat(parseCsvLine(enxuto.lines()[1])[36]).isEmpty()
    }

    @Test
    fun `modo enxuto e completo preenchem campos corretos`() {
        val row = sampleRow(name = "Pikachu", expansion = "Scarlet", cardNumber = "001", rarity = "Rare")

        val enxuto = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.ENXUTO, csvIncludeBom = false)))
        val completo = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.COMPLETO, csvIncludeBom = false)))

        val enxutoCols = enxuto.lines()[1].let(::parseCsvLine)
        val completoCols = completo.lines()[1].let(::parseCsvLine)

        assertThat(enxutoCols[3]).isEmpty()
        assertThat(enxutoCols[15]).isEmpty()
        assertThat(completoCols[3]).isEqualTo("Pikachu (001)")
        assertThat(completoCols[15]).isEqualTo("Scarlet")
        assertThat(completoCols[18]).isEqualTo("001")
        assertThat(completoCols[16]).isEqualTo("Rare")
    }

    @Test
    fun `neutraliza formula injetada em campos de texto`() {
        val row = sampleRow(name = "=HYPERLINK(\"http://x\")", expansion = "@SUM(A1)", cardNumber = "-12")
        val csv = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.COMPLETO, csvIncludeBom = false)))
        assertThat(csv).contains("\"'=HYPERLINK(\"\"http://x\"\") (-12)\"")
        assertThat(csv).contains("'@SUM(A1)")
        assertThat(csv).contains(",-12,")
    }

    @Test
    fun `escapa aspas virgula e quebra de linha`() {
        val row = sampleRow(name = "Nome \"Raro\", edição\nLinha")
        val csv = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.COMPLETO, csvIncludeBom = false)))
        assertThat(csv).contains("\"Nome \"\"Raro\"\", edição\nLinha\"")
    }

    @Test
    fun `inclui ou remove BOM conforme configuracao`() {
        val withBom = exporter.export(listOf(sampleRow()), ExportSettings(csvIncludeBom = true))
        val withoutBom = exporter.export(listOf(sampleRow()), ExportSettings(csvIncludeBom = false))

        assertThat(withBom[0]).isEqualTo(0xEF.toByte())
        assertThat(withBom[1]).isEqualTo(0xBB.toByte())
        assertThat(withBom[2]).isEqualTo(0xBF.toByte())
        assertThat(withoutBom[0]).isNotEqualTo(0xEF.toByte())
    }

    @Test
    fun `formata preco em BR e US e mantem nulos vazios`() {
        val row = sampleRow(price = 12.5, comparePrice = null, costPrice = 7.0)
        val br = decode(exporter.export(listOf(row), ExportSettings(priceFormat = PriceFormat.BR, csvIncludeBom = false)))
        val us = decode(exporter.export(listOf(row), ExportSettings(priceFormat = PriceFormat.US, csvIncludeBom = false)))

        val brCols = br.lines()[1].let(::parseCsvLine)
        val usCols = us.lines()[1].let(::parseCsvLine)

        assertThat(brCols[8]).isEqualTo("12,50")
        assertThat(usCols[8]).isEqualTo("12.50")
        assertThat(brCols[9]).isEmpty()
        assertThat(brCols[10]).isEqualTo("7,00")
    }

    @Test
    fun `preserva utf8 e linha completa campo a campo`() {
        val row = sampleRow(
            sku = "sv01-001",
            tcgdexId = "sv01-001",
            name = "Pokémon Açúcar",
            expansion = "Escarlate & Violeta",
            cardNumber = "001",
            rarity = "Comum",
            language = "Português",
        )
        val csv = decode(exporter.export(listOf(row), ExportSettings(csvMode = CsvMode.COMPLETO, csvIncludeBom = false)))
        val cols = csv.lines()[1].let(::parseCsvLine)

        assertThat(cols).hasSize(37)
        assertThat(cols[1]).isEqualTo("SV01-001")
        assertThat(cols[3]).isEqualTo("Pokémon Açúcar (001)")
        assertThat(cols[13]).isEqualTo("Português")
        assertThat(cols[15]).isEqualTo("Escarlate & Violeta")
        assertThat(cols[35]).isEqualTo("SV01-001")
        assertThat(csv).contains("\r\n")
    }

    @Test
    fun `ponto e virgula e windows-1252 para o Excel em portugues`() {
        val row = sampleRow(name = "Pokémon; Ação", price = 1.5)
        val settings = ExportSettings(
            csvEncoding = CsvEncoding.WINDOWS_1252,
            csvSeparator = CsvSeparator.SEMICOLON,
        )
        val bytes = exporter.export(listOf(row), settings)
        val csv = bytes.toString(charset("windows-1252"))

        assertThat(bytes[0]).isNotEqualTo(0xEF.toByte())
        assertThat(csv.lines()[0]).startsWith("id;sku;slug;name;")
        assertThat(csv).contains("\"Pokémon; Ação\"")
        assertThat(csv).contains(";1,50;")
    }

    @Test
    fun `sigla da colecao vai na coluna edition`() {
        val row = sampleRow(expansion = "Caos Ascendente", cardNumber = "041/086").copy(edition = "CRI")
        val cols = parseCsvLine(decode(exporter.export(listOf(row), ExportSettings(csvIncludeBom = false))).lines()[1])
        assertThat(cols[15]).isEqualTo("Caos Ascendente")
        assertThat(cols[17]).isEqualTo("CRI")
        assertThat(cols[18]).isEqualTo("041/086")
    }

    @Test
    fun `nome leva a numeracao completa entre parenteses`() {
        val row = sampleRow(name = "Medicham", cardNumber = "207/193")
        val cols = parseCsvLine(decode(exporter.export(listOf(row), ExportSettings(csvIncludeBom = false))).lines()[1])
        assertThat(cols[3]).isEqualTo("Medicham (207/193)")
        assertThat(cols[18]).isEqualTo("207/193")
        // Sem número fica só o nome; com o número já no nome, não repete.
        assertThat(exporter.nameWithNumber(sampleRow(name = "Medicham"))).isEqualTo("Medicham")
        assertThat(exporter.nameWithNumber(sampleRow(name = "Medicham (207/193)", cardNumber = "207/193"))).isEqualTo("Medicham (207/193)")
    }

    private fun sampleRow(
        sku: String = "SVP-051",
        tcgdexId: String = "SVP-051",
        name: String? = "Carta",
        expansion: String? = null,
        cardNumber: String? = null,
        rarity: String? = null,
        language: String = "Português",
        price: Double? = null,
        comparePrice: Double? = null,
        costPrice: Double? = null,
    ) = CsvCardRowInput(
        sku = sku,
        tcgdexId = tcgdexId,
        stock = 2,
        language = language,
        condition = "NM",
        cardVersion = "NORMAL",
        name = name,
        expansion = expansion,
        cardNumber = cardNumber,
        rarity = rarity,
        price = price,
        comparePrice = comparePrice,
        costPrice = costPrice,
    )

    private fun decode(bytes: ByteArray): String = bytes.toString(StandardCharsets.UTF_8)

    private fun parseCsvLine(line: String): List<String> {
        val values = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    values += current.toString()
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        values += current.toString()
        return values
    }

}
