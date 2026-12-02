package pl.hejtownik.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ErrorBodyParserTest {

    @Test
    fun rfc7807BodyIsParsed() {

        val body = """{"type":"https:\/\/tools.ietf.org\/html\/rfc2616#section-10","title":"An error occurred","status":400,"detail":"Bad Request"}"""
        assertEquals(ErrorBody(title = "An error occurred", detail = "Bad Request", status = 400), ErrorBodyParser.parse(body))
    }

    @Test
    fun messageOnlyBodyBecomesDetail() {

        assertEquals(ErrorBody(title = null, detail = "Nie znaleziono", status = null), ErrorBodyParser.parse("""{"message":"Nie znaleziono"}"""))
    }

    @Test
    fun emptyBodyIsNull() {

        assertNull(ErrorBodyParser.parse(""))
        assertNull(ErrorBodyParser.parse("   \n"))
    }

    @Test
    fun plainTextBodyBecomesDetail() {

        assertEquals(
            ErrorBody(title = null, detail = "The resource server rejected the request.", status = null),
            ErrorBodyParser.parse("The resource server rejected the request."),
        )
    }

    @Test
    fun htmlBodyIsIgnored() {
        assertNull(ErrorBodyParser.parse("<!DOCTYPE html><html><body>502 Bad Gateway</body></html>"))
        assertNull(ErrorBodyParser.parse("<html>Just a moment...</html>"))
    }

    @Test
    fun jsonWithoutKnownFieldsIsNullAndMalformedJsonNeverThrows() {
        assertNull(ErrorBodyParser.parse("""{"unrelated":true}"""))
        assertNull(ErrorBodyParser.parse("""["array"]"""))

        assertEquals(ErrorBody(null, """{"message":""", null), ErrorBodyParser.parse("""{"message": """))
        assertEquals(ErrorBody(null, "{not json but text}", null), ErrorBodyParser.parse("{not json but text}"))
    }

    @Test
    fun longPlainTextIsTruncated() {
        val long = "x".repeat(1000)
        assertEquals(200, ErrorBodyParser.parse(long)?.detail?.length)
    }

    @Test
    fun oversizedJsonStringsAreTruncatedToo() {

        val long = "d".repeat(5000)
        assertEquals("d".repeat(200), ErrorBodyParser.parse("""{"detail":"$long"}""")?.detail)
        assertEquals("d".repeat(200), ErrorBodyParser.parse("""{"message":"$long"}""")?.detail)
        assertEquals("d".repeat(200), ErrorBodyParser.parse("""{"title":"$long"}""")?.title)
    }

    @Test
    fun theFieldErrorsOfARefusedFormAreRead() {

        val body = """{"message":"Validation Failed","errors":{"Community":["Wybierz społeczność."],"title":"Za krótki","images":{"0":{"uuid":["Zły"]}},"empty":[]}}"""
        val parsed = ErrorBodyParser.parse(body)!!
        assertEquals("Validation Failed", parsed.detail)
        assertEquals(
            mapOf("community" to listOf("Wybierz społeczność."), "title" to listOf("Za krótki"), "images" to listOf("Zły")),
            parsed.fields,
        )
    }

    @Test
    fun aBodyWithOnlyFieldErrorsIsStillABody() {
        assertEquals(mapOf("link" to listOf("Zły adres")), ErrorBodyParser.parse("""{"errors":{"link":["Zły adres"]}}""")!!.fields)
    }

    @Test
    fun errorsAsAListAreAboutTheWholeFormAndViolationsAreRead() {
        assertEquals(mapOf("" to listOf("Coś")), ErrorBodyParser.parse("""{"errors":["Coś"]}""")!!.fields)
        val violations = ErrorBodyParser.parse("""{"violations":[{"propertyPath":"Content","message":"Pusta"},{"propertyPath":"content","message":"Za długa"}]}""")!!
        assertEquals(mapOf("content" to listOf("Pusta", "Za długa")), violations.fields)
    }

    @Test
    fun fieldErrorsAreBounded() {
        val many = (1..40).joinToString(",") { "\"f$it\":[\"m\"]" }
        assertEquals(20, ErrorBodyParser.parse("""{"errors":{$many}}""")!!.fields.size)
        val long = "y".repeat(1000)
        val messages = ErrorBodyParser.parse("""{"errors":{"a":["$long","b","c","d","e","f","g"]}}""")!!.fields.getValue("a")
        assertEquals(5, messages.size)
        assertEquals(200, messages.first().length)
    }

    @Test
    fun truncationNeverSplitsASurrogatePair() {
        val grin = "😀"
        val body = "a".repeat(199) + grin + "tail"
        assertEquals("a".repeat(199), ErrorBodyParser.parse("""{"detail":"$body"}""")?.detail, "the half pair at the cut is dropped")
        assertEquals("a".repeat(199), ErrorBodyParser.parse(body)?.detail)
    }
}
