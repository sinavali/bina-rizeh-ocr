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
}
