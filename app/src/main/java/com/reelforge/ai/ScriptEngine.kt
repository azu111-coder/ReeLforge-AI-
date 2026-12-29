package com.reelforge.ai

/** Offline storyboard scaffold. It does not invent verified facts or impersonate an online AI model. */
object ScriptEngine {
    private data class Beat(val title: String, val weight: Int, val visual: String, val caption: String)

    fun create(topic: String, duration: String, style: String): List<ReelScene> {
        val total = when (duration) { "40 сек" -> 40; "2 мин" -> 120; "5 мин" -> 300; else -> 60 }
        val count = when (total) { 40 -> 4; 60 -> 5; 120 -> 7; else -> 10 }
        val beats = beats(style).take(count)
        val weightSum = beats.sumOf { it.weight }
        var cursor = 0
        return beats.mapIndexed { index, beat ->
            val length = if (index == beats.lastIndex) total - cursor else (total * beat.weight / weightSum).coerceAtLeast(3)
            val start = cursor
            cursor += length
            ReelScene(index + 1, "${clock(start)}–${clock(cursor)}", beat.title,
                narration(topic, style, index),
                beat.visual.replace("{topic}", topic), beat.caption)
        }
    }

    private fun narration(topic: String, style: String, index: Int): String {
        val subject = "«$topic»"
        return when (index) {
            0 -> "Сегодня разбираемся в теме $subject. Начнём с главного вопроса: что здесь действительно известно, а что пока остаётся загадкой?"
            1 -> "Для начала нужен контекст. Чтобы понять $subject, посмотрим на исходные условия, ключевые понятия и обстоятельства."
            2 -> "Теперь перейдём к главному. Какие объяснения существуют, какие данные их подтверждают и какие вопросы ещё открыты?"
            3 -> if (style == "Фантастика") "А теперь мысленный эксперимент: представим один из возможных сценариев вокруг темы $subject. Это художественное допущение, а не прогноз." else "Сопоставим версии и посмотрим, какие детали меняют наше понимание темы $subject."
            4 -> "Что из этого следует? Важно отделять подтверждённые сведения от интерпретаций и не делать выводов шире имеющихся данных."
            5 -> "Посмотрим на последствия и на то, почему эта тема может быть важна за пределами одного отдельного события."
            else -> "Подведём итог: мы разобрали основные вопросы вокруг темы $subject. Новые данные могут уточнить эту картину, поэтому проверка источников остаётся обязательной."
        }
    }

    private fun beats(style: String): List<Beat> {
        val historical = style == "История"
        return listOf(
            Beat("Зацепка", 3, "Кинематографичный крупный план по теме «{topic}», выразительный свет и короткая пауза.", "ГЛАВНЫЙ ВОПРОС"),
            Beat("Контекст", 4, if (historical) "Карта, архивные фотографии, временная шкала и проверенные подписи с датами." else "Общий план темы, карта или инфографика с ключевыми понятиями.", "КОНТЕКСТ"),
            Beat("Главный вопрос", 4, "Показать важную деталь крупно, выделить её графикой и сформулировать вопрос.", "ЧТО МЫ ЗНАЕМ?"),
            Beat("Разбор", 5, "Схема, подписи ключевых терминов и наглядное сравнение нескольких объяснений.", "РАЗБИРАЕМ ПО ЧАСТЯМ"),
            Beat("Поворот", 3, "Смена масштаба и ритма. Выделить подтверждённую деталь, не выдавая гипотезу за факт.", "ВАЖНАЯ ДЕТАЛЬ"),
            Beat("Значение", 4, "Показать последствия, взаимосвязи или практическое значение темы.", "ПОЧЕМУ ЭТО ВАЖНО"),
            Beat("Вывод", 3, "Вернуться к начальному образу с новым контекстом. Завершить выводом и вопросом аудитории.", "ЧТО ДУМАЕШЬ ТЫ?")
        )
    }

    private fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
}
