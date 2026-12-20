package com.signora.recognition.mediapipe

/**
 * Распознаватель, который умеет сказать, что модель для текущего жеста есть, но не загрузилась
 * (не часть контракта SignRecognizer). Тогда он не засчитывает жест сам (result() остаётся null),
 * а приложение переводит задание в тренировку без проверки ИИ.
 * «Модель не знает жест» — другое: такой жест и так идёт тренировкой (FallbackSession).
 * Так же на iOS (RecognitionCore, ModelAvailabilityReporting).
 */
interface ModelAvailabilityReporting {
    /** true — проверка начата, модель для цели есть, но MediaPipe или TFLite не загрузились. */
    fun modelUnavailable(): Boolean
}
