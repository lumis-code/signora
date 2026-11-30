package com.signora.recognition.mediapipe

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Kotlin считает признаки так же, как Python, на котором обучалась модель.
 * Эталон: src/test/resources/parity_v1.json (ml/landmarks/make_parity_fixture.py):
 * настоящие кадры Bukva и трудные искусственные случаи.
 */
class ParityTest {
    private val fixture: JsonObject by lazy {
        val text = javaClass.classLoader!!.getResource("parity_v1.json")!!.readText(Charsets.UTF_8)
        Json.parseToJsonElement(text).jsonObject
    }

    private fun floats(a: JsonArray) = FloatArray(a.size) { a[it].jsonPrimitive.float }

    private fun frame(o: JsonObject): RawFrame {
        val hands = o["hands"]!!.jsonArray.map { h ->
            val hj = h.jsonObject
            val pts = hj["points"]!!.jsonArray.flatMap { p -> p.jsonArray.map { it.jsonPrimitive.float } }.toFloatArray()
            RawHand(pts, hj["label"]!!.jsonPrimitive.content, hj["score"]!!.jsonPrimitive.float)
        }
        val pose = o["pose"].takeUnless { it == null || it is JsonNull }
            ?.jsonArray?.flatMap { p -> p.jsonArray.map { it.jsonPrimitive.float } }?.toFloatArray()
        return RawFrame(hands, pose)
    }

    @Test
    fun formatVersionMatches() {
        assertEquals(FeatureFormat.VERSION, fixture["format_version"]!!.jsonPrimitive.int)
    }

    @Test
    fun featuresMatchPython() {
        val cases = fixture["cases"]!!.jsonArray
        assertTrue("в эталоне нет случаев", cases.size >= 5)
        var worst = 0.0
        for (c in cases) {
            val case = c.jsonObject
            val name = case["name"]!!.jsonPrimitive.content
            val aspect = case["aspect"]!!.jsonPrimitive.double
            val frames = case["frames"]!!.jsonArray.map { frame(it.jsonObject) }
            val hands = frames.map { HandAssigner.assign(it, aspect) }
            val got = FeatureNormalizer.normalize(hands.map { it.first }, hands.map { it.second }, frames.map { it.pose }, aspect)
            val expected = case["expected"]!!.jsonArray.map { floats(it.jsonArray) }
            assertEquals("$name: число кадров", expected.size, got.size)
            for (t in expected.indices) {
                for (k in 0 until FeatureFormat.DIM) {
                    val d = abs(expected[t][k] - got[t][k]).toDouble()
                    worst = maxOf(worst, d)
                    assertTrue("$name, кадр $t, признак $k: Python ${expected[t][k]}, Kotlin ${got[t][k]}", d < 1e-4)
                }
            }
        }
        println("Наибольшее расхождение с Python: $worst")
    }

    @Test
    fun resampleMatchesNumpy() {
        for (r in fixture["resample"]!!.jsonArray) {
            val o = r.jsonObject
            val n = o["n"]!!.jsonPrimitive.int
            val expected = o["index"]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
            assertArrayEquals("n = $n", expected, Sequences.nearestIndex(n, o["frames"]!!.jsonPrimitive.int))
        }
    }
}
