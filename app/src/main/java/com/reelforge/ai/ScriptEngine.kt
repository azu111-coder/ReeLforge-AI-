package com.reelforge.ai

/** Builds a narrated storyboard from retrieved source material, with a transparent offline fallback. */
object ScriptEngine {
    private data class Beat(val title: String, val weight: Int, val visual: String, val caption: String)

    fun create(topic: String, duration: String, style: String): List<ReelScene> =
        create(topic, duration, style, emptyList())

    fun create(topic: String, duration: String, style: String, sources: List<ResearchSource>): List<ReelScene> {
        val total = when (duration) { "40 сек" -> 40; "2 мин" -> 120; "5 мин" -> 300; else -> 60 }
        val count = when (total) { 40 -> 4; 60 -> 5; 120 -> 7; else -> 10 }
        val allBeats = beats(style)
        val weightSum = (0 until count).sumOf { allBeats[it % allBeats.size].weight }
        var cursor = 0
        return (0 until count).map { index ->
            val beat = allBeats[index % allBeats.size]
            val length = if (index == count - 1) total - cursor else (total * beat.weight / weightSum).coerceAtLeast(3)
            val start = cursor
            cursor += length
            val source = sources.getOrNull(if (sources.isEmpty()) 0 else index % sources.size)
            val fact = source?.let { extractPassage(it.extract, index, sources.size) }.orEmpty()
            val heading = if (source != null && fact.isNotBlank()) source.title.take(58) else beat.title
            val narration = if (source != null && fact.isNotBlank()) {
                buildString {
                    when (index) {
                        0 -> append("Сегодня разбираемся в теме «$topic». ")
                        1 -> append("Начнём с важного контекста. ")
                        else -> append("Теперь рассмотрим следующий момент. ")
                    }
                    append(fact)
                    if (index == count - 1) append(" Это помогает увидеть общую картину темы «$topic».")
                }
            } else fallbackNarration(topic, style, index)
            val visual = if (source != null) "Иллюстрация по теме «$topic»: \${source.title}. \${fact.take(150)}"
                else beat.visual.replace("{topic}", topic)
            val caption = (source?.title ?: beat.caption).uppercase().take(46)
            ReelScene(index + 1, "\${clock(start)}–\${clock(cursor)}", heading, narration, visual, caption)
        }
    }

    private fun extractPassage(extract: String, index: Int, sourceCount: Int): String {
        val clean = extract.replace(Regex("\\\\s+"), " ").trim()
        if (clean.isBlank()) return ""
        val sentences = clean.split(Regex("(?<=[.!?])\\\\s+")).filter { it.length > 35 }
        if (sentences.isEmpty()) return clean.take(280)
        val start = if (sourceCount <= 1) 0 else (index * sentences.size / maxOf(1, sourceCount)).coerceIn(0, sentences.lastIndex)
        return sentences.drop(start).take(2).joinToString(" ").take(360)
    }

    private fun fallbackNarration(topic: String, style: String, index: Int): String {
        val subject = "«$topic»"
        return when (index) {
            0 -> "Сегодня разбираемся в теме $subject. Начнём с главного вопроса: что здесь действительно известно, а что пока остаётся загадкой?"
            1 -> "Для начала нужен контекст. Чтобы понять $subject, посмотрим на исходные условия и ключевые понятия."
            2 -> "Теперь перейдём к главному. Какие объяснения существуют и какие вопросы ещё открыты?"
            3 -> if (style == "Фантастика") "А теперь мысленный эксперимент вокруг темы $subject. Это художественное допущение, а не прогноз." else "Сопоставим версии и посмотрим, какие детали меняют наше понимание темы $subject."
            4 -> "Важно отделять подтверждённые сведения от интерпретаций и не делать выводов шире имеющихся данных."
            5 -> "Посмотрим на последствия и на то, почему эта тема может быть важна."
            6 -> "Подведём итог: мы разобрали основные вопросы вокруг темы $subject. Новые данные могут уточнить эту картину."
            else -> "Главный вывод: задавать точные вопросы и проверять источники."
        }
    }

    private fun beats(style: String): List<Beat> {
        val historical = style == "История"
        val fantasy = style == "Фантастика"
        val contextVisual = when {
            historical -> "Карта эпохи, архивные фотографии, временная шкала."
            fantasy -> "Атмосферный общий план вымышленного мира."
            else -> "Общий план темы, карта или нейтральная инфографика."
        }
        val analysisVisual = when {
            historical -> "Хронология событий, карта изменений и сопоставление свидетельств."
            fantasy -> "Пошаговая визуализация вымышленного механизма."
            else -> "Схема, подписи ключевых терминов и наглядное сравнение."
        }
        return listOf(
            Beat("Зацепка", 3, "Кинематографичный крупный план по теме «{topic}».", "ГЛАВНЫЙ ВОПРОС"),
            Beat("Контекст", 4, contextVisual, "КОНТЕКСТ"),
            Beat("Главный вопрос", 4, "Показать важную деталь крупно и сформулировать вопрос.", "ЧТО МЫ ЗНАЕМ?"),
            Beat("Разбор", 5, analysisVisual, "РАЗБИРАЕМ ПО ЧАСТЯМ"),
            Beat("Поворот", 3, "Показать важную деталь и её значение.", "ВАЖНАЯ ДЕТАЛЬ"),
            Beat("Значение", 4, "Показать последствия и взаимосвязи темы.", "ПОЧЕМУ ЭТО ВАЖНО"),
            Beat("Вывод", 3, "Вернуться к начальному образу и завершить выводом.", "ГЛАВНЫЙ ВЫВОД"),
            Beat("Пример", 4, "Показать конкретный пример, иллюстрацию или сравнение.", "ПРИМЕР"),
            Beat("Что ещё неизвестно", 3, "Показать открытые вопросы и границы известных данных.", "ЧТО ЕЩЁ НЕИЗВЕСТНО"),
            Beat("Последняя мысль", 2, "Собрать ключевые визуальные образы в короткий финальный монтаж.", "ГЛАВНОЕ")
        )
    }

    private fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
}
