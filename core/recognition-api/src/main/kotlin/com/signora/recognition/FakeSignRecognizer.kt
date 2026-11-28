package com.signora.recognition

// Заглушка: засчитывает любой жест после 30 кадров.
// На ней приложение работает, пока нет настоящего распознавателя.
class FakeSignRecognizer(private val framesToPass: Int = 30) : SignRecognizer {
    private var frames = 0
    private var active = false

    override fun start(targetSignId: String) {
        frames = 0
        active = true
    }

    override fun submit(frame: FrameInput) {
        if (active) frames++
    }

    override fun result(): SignResult? =
        if (active && frames >= framesToPass) SignResult(score = 1f, passed = true) else null

    override fun stop() {
        active = false
    }
}
