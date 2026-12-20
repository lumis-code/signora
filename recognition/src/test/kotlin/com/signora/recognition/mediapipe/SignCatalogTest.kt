package com.signora.recognition.mediapipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SignCatalogTest {
    private val labels = ModelLabels.parse(
        """{"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest",
           "classes":["А","Б","no_event"],"no_event":"no_event","threshold":0.3,"extra":1}""",
    )

    @Test
    fun mapsSignIdToClassByGloss() {
        val catalog = SignCatalog.parseCsv(
            "signId,language,gloss_ru,gloss_kz,category,difficulty,video,verified_by\n" +
                "letter_a,rsl,А,,alphabet,1,placeholder,\n" +
                "letter_b,rsl,Б,,alphabet,1,placeholder,\r\n" +
                "kz_a,kzsl,А,А,alphabet,1,placeholder,\n" +
                "hello,rsl,\"Привет, друг\",,words,1,placeholder,\n",
        )
        assertEquals(0, catalog.classIndex("letter_a", labels))
        assertEquals(1, catalog.classIndex("letter_b", labels))
        assertNull("другой язык", catalog.classIndex("kz_a", labels))
        assertNull("модель не знает", catalog.classIndex("hello", labels))
        assertNull("нет в таблице", catalog.classIndex("unknown", labels))
    }

    @Test
    fun realSignsCsvAndModelLabelsWork() {
        // Настоящие файлы репозитория: content/signs.csv и labels.json модели в assets.
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "content/signs.csv").exists() }
        val catalog = SignCatalog.parseCsv(File(root, "content/signs.csv").readText())
        val real = ModelLabels.parse(File(root, "recognition/src/main/assets/models/alphabet_v2.labels.json").readText())
        assertEquals(34, real.classes.size)
        assertEquals(true, real.pose_optional)
        assertEquals("старые labels.json без поля читаются как false", false, labels.pose_optional)
        assertEquals(real.classes.indexOf("А"), catalog.classIndex("letter_a", real))
        // Щ модель часто принимает за Ш (данные Bukva), поэтому порог для неё ниже.
        assertEquals(0.3f, real.thresholdFor(real.classes.indexOf("Щ")))
        assertEquals(real.threshold, real.thresholdFor(real.classes.indexOf("Ш")))
    }

    @Test
    fun perClassThresholdOverridesCommonOne() {
        val withOverride = ModelLabels.parse(
            """{"format_version":1,"feature_dim":204,"frames":32,"resample":"nearest",
               "classes":["А","Б"],"threshold":0.5,"class_thresholds":{"Б":0.3,"нет такого":0.1}}""",
        )
        assertEquals(0.5f, withOverride.thresholdFor(0))
        assertEquals(0.3f, withOverride.thresholdFor(1))
        assertEquals("старые labels.json без поля: общий порог", 0.3f, labels.thresholdFor(1))
    }

    @Test
    fun letterAndWordGoToDifferentModels() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "content/signs.csv").exists() }
        fun labels(name: String) = ModelLabels.parse(File(root, "recognition/src/main/assets/models/$name.labels.json").readText())
        val alphabet = labels("alphabet_v2")
        val words = labels("words_v3")
        // 13 слов главы 2 + no_event: «нет» и «спасибо» в Slovo нет (Б8, Б10).
        assertEquals(14, words.classes.size)
        assertFalse("нет" in words.classes || "спасибо" in words.classes)
        assertEquals("no_event", words.no_event)
        val catalog = SignCatalog.parseCsv(
            "signId,language,gloss_ru,gloss_kz,category,difficulty,video,verified_by\n" +
                "letter_ya,rsl,Я,,alphabet,1,placeholder,\n" +
                "pron_ya,rsl,я,,words,1,placeholder,\n" +
                "greet_privet,rsl,привет,,words,1,placeholder,\n",
        )
        assertEquals(alphabet.classes.indexOf("Я"), catalog.classIndex("letter_ya", alphabet))
        assertNull("буква «Я» не слово", catalog.classIndex("letter_ya", words))
        assertNull("слово «я» не буква", catalog.classIndex("pron_ya", alphabet))
        assertEquals(words.classes.indexOf("я"), catalog.classIndex("pron_ya", words))
        assertEquals(words.classes.indexOf("привет"), catalog.classIndex("greet_privet", words))
    }
}
