package br.com.pokescan.inventory.core.common

fun interface ClockProvider {
    fun now(): Long
}

object SystemClockProvider : ClockProvider {
    override fun now(): Long = System.currentTimeMillis()
}
