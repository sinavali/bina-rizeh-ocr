package app.bina.ocr.core

object PersianText {
    private const val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"
    private const val PERSIAN_DIGITS = "۰۱۲۳۴۵۶۷۸۹"

    fun normalize(input: String): String = buildString(input.length) {
        input.forEach { char -> append(when {
            char == 'ي' || char == 'ى' -> 'ی'
            char == 'ك' -> 'ک'
            char in ARABIC_DIGITS -> PERSIAN_DIGITS[ARABIC_DIGITS.indexOf(char)]
            char in '0'..'9' -> PERSIAN_DIGITS[char - '0']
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
                type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK ||
                    type == Character.ENCLOSING_MARK -> previousDirection
                bidi == Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt() ||
                    bidi == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt() -> 1
                bidi == Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt() ||
                    bidi == Character.DIRECTIONALITY_EUROPEAN_NUMBER.toInt() ||
                    bidi == Character.DIRECTIONALITY_ARABIC_NUMBER.toInt() -> 0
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
