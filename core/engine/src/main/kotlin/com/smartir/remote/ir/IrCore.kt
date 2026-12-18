package com.smartir.remote.ir

import kotlinx.serialization.Serializable

@Serializable
enum class IrProtocol {
    NEC, NEC_EXT, NEC42, NEC42_EXT, SAMSUNG, SONY_SIRC, RC5, RC6, PANASONIC, JVC, SHARP, RAW,

    /** NEC frame with a 16-bit address and a free 16-bit command (no inverted check byte) */
    NEC_EXT16,

    /** Samsung frame with two different address bytes (also called NECx) */
    SAMSUNG_EXT,

    /** 48-bit family of Panasonic, Denon and others: address = vendor + 8 bits, 12-bit command */
    KASEIKYO,
    PIONEER, RCA, DENON, MITSUBISHI, AIWA, PROTON,
    ;

    /** Receivers of these protocols ignore a second press unless the toggle bit changes. */
    val hasToggle: Boolean get() = this == RC5 || this == RC6
}

class IrSignal(val frequency: Int, val pattern: IntArray) {
    val durationUs: Long get() = pattern.sumOf { it.toLong() }
    val durationMs: Long get() = durationUs / 1000
}

class IrException(message: String, cause: Throwable? = null) : Exception(message, cause)

interface IrTransmitter {
    val isAvailable: Boolean

    /** carrier frequency ranges (Hz) the phone's IR LED supports; empty when unknown */
    val carrierRanges: List<IntRange> get() = emptyList()

    /** Blocking. Throws [IrException] on failure. */
    fun transmit(signal: IrSignal)
}

/** Android refuses longer patterns ("Max transmission time is 2 sec"). */
const val MAX_PATTERN_US = 2_000_000L
