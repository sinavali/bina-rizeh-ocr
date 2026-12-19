package app.bina.ocr.core
import org.junit.Assert.assertEquals
import org.junit.Test
class PersianTextTest {
 @Test fun yehAndAlefMaksura() { assertEquals("علی", PersianText.normalize("علي")); assertEquals("هدی", PersianText.normalize("هدى")) }
 @Test fun kaf() { assertEquals("کتاب", PersianText.normalize("كتاب")) }
 @Test fun digits() { assertEquals("۱۲۳۴۵۶۷۸۹۰", PersianText.normalize("١٢٣٤٥٦٧٨٩٠")) }
 @Test fun convertsWesternDigitsToPersianDigits() { assertEquals("۰۱۲۳۴۵۶۷۸۹", PersianText.normalize("0123456789")) }
 @Test fun mapsAllDigitBoundariesAndPersianLetterVariants() { assertEquals("۰۱۲۳۴۵۶۷۸۹۰۱۲۳۴۵۶۷۸۹یک", PersianText.normalize("٠١٢٣٤٥٦٧٨٩0123456789يىك")) }
 @Test fun preservesPersianLatinAndPunctuation() { val v="سلام Tehran ۱۲۳، test!"; assertEquals(v, PersianText.normalize(v)) }
 @Test fun idempotent() { val v=PersianText.normalize("علي كتاب ١٢"); assertEquals(v, PersianText.normalize(v)) }
 @Test fun empty() { assertEquals("", PersianText.normalize("")) }
}
