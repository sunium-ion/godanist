package io.github.suniumion.godanist.extract

/**
 * Extracts standalone URLs, email addresses, and phone numbers embedded inside a longer copied
 * clipboard text so users can paste them directly as separate clipboard cards.
 */
internal object ClipboardEntityExtractor {

    const val MAX_EXTRACTED_PER_COPY = 5

    fun extract(rawText: String, maxEntities: Int = MAX_EXTRACTED_PER_COPY): List<String> {
        if (rawText.isBlank() || maxEntities <= 0) return emptyList()
        val trimmedSource = rawText.trim()
        val result = LinkedHashSet<String>()
        for (entity in TextEntityScanner.scan(rawText)) {
            if (entity.value == trimmedSource) continue
            result.add(entity.value)
            if (result.size >= maxEntities) break
        }
        return result.toList()
    }
}
