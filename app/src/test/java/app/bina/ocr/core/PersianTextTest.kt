package app.bina.ocr.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PersianTextTest {
    @Test fun yehAndAlefMaksura() {
        assertEquals("علی", PersianText.normalize("علي"))
        assertEquals("هدی", PersianText.normalize("هدى"))
    }

    @Test fun kaf() {
        assertEquals("کتاب", PersianText.normalize("كتاب"))
    }

    @Test fun arabicIndicDigits() {
        assertEquals("۱۲۳۴۵۶۷۸۹۰", PersianText.normalize("١٢٣٤٥٦٧٨٩٠"))
    }

    @Test fun westernDigits() {
        assertEquals("۰۱۲۳۴۵۶۷۸۹", PersianText.normalize("0123456789"))
    }

    @Test fun mapsAllDigitBoundariesAndPersianLetterVariants() {
        assertEquals("۰۱۲۳۴۵۶۷۸۹۰۱۲۳۴۵۶۷۸۹ییک", PersianText.normalize("٠١٢٣٤٥٦٧٨٩0123456789يىك"))
    }

    @Test fun visualRtlPreservesLatinAndNumbers() {
        assertEquals("کتاب ۱۲۳", PersianText.visualToLogical("123 باتک"))
        assertEquals("کتاب ABC", PersianText.visualToLogical("ABC باتک"))
    }

    @Test fun visualRtlReversesPurePersianRun() {
        assertEquals("کتاب", PersianText.visualToLogical("باتک"))
    }

    @Test fun preservesPersianLatinAndPunctuation() {
        val value = "سلام Tehran ۱۲۳، test!"
        assertEquals(value, PersianText.normalize(value))
    }

    @Test fun normalizationIsIdempotent() {
        val value = PersianText.normalize("علي كتاب ١٢")
        assertEquals(value, PersianText.normalize(value))
    }

    @Test fun handlesEmptyInput() {
        assertEquals("", PersianText.normalize(""))
        assertEquals("", PersianText.visualToLogical(""))
    }
}
