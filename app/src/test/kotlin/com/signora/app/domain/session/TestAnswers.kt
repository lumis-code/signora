package com.signora.app.domain.session

import com.signora.app.domain.model.Exercise

/** Ответы для тестов уроков: верный и неверный на любое задание (камеру отвечает сам тест). */
object TestAnswers {
    fun right(e: Exercise): Answer = when (e) {
        is Exercise.Recognize -> Answer.Option(e.answer)
        is Exercise.ChooseSign -> Answer.Sign(e.answerSignId)
        is Exercise.MatchPairs -> Answer.Items(emptyList())
        is Exercise.QuickRound -> Answer.Items(emptyList())
        is Exercise.TrueFalse -> Answer.YesNo(e.isMatch)
        is Exercise.Practice -> Answer.Practiced
        else -> Answer.Acknowledge
    }

    fun wrong(e: Exercise): Answer = when (e) {
        is Exercise.Recognize -> Answer.Option(e.options.first { it != e.answer })
        is Exercise.ChooseSign -> Answer.Sign(e.options.first { it.signId != e.answerSignId }.signId)
        is Exercise.MatchPairs -> Answer.Items(listOf(e.pairs.first().itemId))
        is Exercise.QuickRound -> Answer.Items(listOf(e.items.first().itemId))
        is Exercise.TrueFalse -> Answer.YesNo(!e.isMatch)
        else -> right(e)
    }
}
