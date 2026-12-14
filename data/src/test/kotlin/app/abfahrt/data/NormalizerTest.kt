package app.abfahrt.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizerTest {
    private val vectors = Json.parseToJsonElement(javaClass.getResource("/normalize-vectors.json")!!.readText()).jsonObject

    private fun cases(name: String) = vectors.getValue(name).jsonArray.map { o -> o.jsonObject.mapValues { it.value.jsonPrimitive.content } }

    @Test
    fun `station names match the shared vectors`() {
        val cases = cases("normalize")
        assertTrue(cases.size > 20)
        for (c in cases) {
            assertEquals(c["in"], c["out"], Normalizer.normalize(c.getValue("in")))
            assertEquals(c["in"], c["long"], Normalizer.normalize(c.getValue("in"), longUmlauts = true))
        }
    }

    @Test
    fun `directions match the shared vectors`() {
        for (c in cases("direction")) assertEquals(c["in"], c["out"], Normalizer.normalizeDirection(c.getValue("in")))
    }
}
