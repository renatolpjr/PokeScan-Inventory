package br.com.pokescan.inventory.core.common

import javax.inject.Qualifier

/** Dispatchers injetáveis: nos testes, troque por um `TestDispatcher`. */
enum class PokeScanDispatchers { Default, IO }

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class Dispatcher(val dispatcher: PokeScanDispatchers)

/**
 * Escopo que vive enquanto o app vive (singleton do Hilt). Use para trabalho que não pertence a
 * uma tela nem a um Worker, como gravar um registro depois de uma chamada HTTP.
 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
