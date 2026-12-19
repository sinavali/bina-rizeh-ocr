package app.bina.ocr.core

object PersianText {
    private const val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"
    private const val PERSIAN_DIGITS = "۰۱۲۳۴۵۶۷۸۹"
    private const val WESTERN_DIGITS = "0123456789"

    fun normalize(input: String): String = buildString(input.length) {
        input.forEach { char -> append(when {
            char == 'ي' || char == 'ى' -> 'ی'
            char == 'ك' -> 'ک'
            char in ARABIC_DIGITS -> PERSIAN_DIGITS[ARABIC_DIGITS.indexOf(char)]
            char in WESTERN_DIGITS -> PERSIAN_DIGITS[WESTERN_DIGITS.indexOf(char)]
            else -> char
        }) }
    }

    /** Converts a visual left-to-right OCR sequence into logical RTL text, preserving LTR runs. */
    fun visualToLogical(input: String): String {
        data class Run(val direction: Int, val text: StringBuilder)
        val runs = mutableListOf<Run>()
        var previousDirection = 2
        input.codePoints().toArray().forEach { codePoint ->
            val type = Character.getType(codePoint)
            val bidi = Character.getDirectionality(codePoint)
            val direction = when {
                type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt() -> previousDirection
                bidi == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                    bidi == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> 1
                bidi == Character.DIRECTIONALITY_LEFT_TO_RIGHT ||
                    bidi == Character.DIRECTIONALITY_EUROPEAN_NUMBER ||
                    bidi == Character.DIRECTIONALITY_ARABIC_NUMBER -> 0
                else -> 2
            }
            if (runs.lastOrNull()?.direction != direction) runs += Run(direction, StringBuilder())
            runs.last().text.appendCodePoint(codePoint)
            previousDirection = direction
        }
        val logical = runs.asReversed().joinToString("") { run ->
            if (run.direction == 1) {
                run.text.toString().codePoints().toArray().reversed()
                    .joinToString("") { String(Character.toChars(it)) }
            } else run.text.toString()
        }
        return normalize(logical)
    }
}
