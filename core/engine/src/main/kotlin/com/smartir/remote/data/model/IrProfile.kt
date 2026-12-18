package com.smartir.remote.data.model

import com.smartir.remote.ir.IrProtocol
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One button. Normally only [code] is set and the protocol and address come from the profile.
 * Real remotes often mix protocols or addresses, so a button can also carry its own ones.
 */
@Serializable
data class CommandDef(
    val code: Int? = null,
    val frequency: Int? = null,
    val raw: List<Int>? = null,
    @SerialName("p") val protocol: IrProtocol? = null,
    @SerialName("a") val address: Int? = null,
    @SerialName("s") val subAddress: Int? = null,
    @SerialName("b") val bits: Int? = null,
)

@Serializable
data class IrProfile(
    val id: String,
    val brand: String,
    val model: String = "",
    val categories: List<String>,
    val protocol: IrProtocol,
    val address: Int = 0,
    val subAddress: Int = 0,
    val bits: Int = 0,
    val commands: Map<String, CommandDef>,
    val source: String = "",
    val license: String = "",
    val notes: String = "",
) {
    val displayName: String get() = if (model.isBlank()) brand else "$brand $model"
}

@Serializable
data class ProfileFile(
    val schema: Int = 1,
    val source: String = "",
    val license: String = "",
    val profiles: List<IrProfile>,
)
