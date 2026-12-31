package com.atria.board.ime

data class ImeEvent(
    val timestamp: Long,
    val editorPackage: String?,
    val inputType: Int,
    val imeOptions: Int,
    val predictionAllowed: Boolean,
    val reason: String,
    val learningAllowed: Boolean,
    val prefix: String,
    val suggestions: List<String>
) {
    fun format(): String = buildString {
        append("t=$timestamp")
        append(" pkg=${editorPackage ?: "unknown"}")
        append(" inputType=0x${inputType.toString(16)}")
        append(" imeOptions=0x${imeOptions.toString(16)}")
        append(" allowed=$predictionAllowed")
        append(" learning=$learningAllowed")
        append(" reason=$reason")
        append(" prefix=$prefix")
        append(" suggestions=[${suggestions.joinToString(", ")}]")
    }
}
