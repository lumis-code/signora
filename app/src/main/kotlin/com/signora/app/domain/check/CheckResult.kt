package com.signora.app.domain.check

/**
 * Результат проверки жеста камерой, как его видит логика обучения.
 *
 * Распознавание и оценка качества — разные задачи:
 * - [recognized] / [confidence]: тот ли это жест (сегодняшний SignRecognizer умеет только это);
 * - [criteria]: насколько хорошо показан, по параметрам жеста (будущая оценка качества, Phase 4).
 * Любой параметр может отсутствовать: модель заполняет только то, что умеет.
 */
data class CheckResult(
    val recognized: Boolean,
    val confidence: Float,
    val criteria: Map<SignCriterion, Float> = emptyMap(),
    /** Подсказки ученику на русском, самая важная первой. */
    val hints: List<String> = emptyList(),
) {
    /** Самый слабый параметр (для подсказки «обрати внимание на …»). */
    val weakest: SignCriterion? get() = criteria.minByOrNull { it.value }?.key
}

/** Параметры жеста, которые может оценивать модель. */
enum class SignCriterion(val title: String) {
    HANDSHAPE("Форма кисти"),
    LOCATION("Место"),
    MOVEMENT("Движение"),
    ORIENTATION("Ориентация ладони"),
    NON_MANUAL("Мимика и корпус"),
}
