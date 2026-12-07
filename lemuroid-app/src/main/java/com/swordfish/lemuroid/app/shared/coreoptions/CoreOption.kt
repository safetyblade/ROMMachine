package com.swordfish.lemuroid.app.shared.coreoptions

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.libretrodroid.Variable
import java.io.Serializable

data class CoreOption(
    val variable: CoreVariable,
    val name: String,
    val optionValues: List<String>,
) : Serializable {
    companion object {
        fun fromLibretroDroidVariable(variable: Variable): CoreOption {
            val key = requireNotNull(variable.key)
            val description = requireNotNull(variable.description)
            val splitIndex = description.lastIndexOf(';')
            require(splitIndex >= 0) { "Malformed Libretro variable description for $key" }
            val name = description.substring(0, splitIndex).trim()
            val values =
                description.substring(splitIndex + 1)
                    .trim()
                    .split('|')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            val value = variable.value ?: values.firstOrNull().orEmpty()
            val coreVariable = CoreVariable(key, value)
            return CoreOption(coreVariable, name, values)
        }
    }
}
