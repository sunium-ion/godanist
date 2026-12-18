package io.github.suniumion.godanist.keyboard.qwerty

object QwertyAccentCatalog {

    private val lowerVariants: Map<Char, List<Char>> = mapOf(
        'a' to listOf('à', 'á', 'â', 'ä', 'æ', 'ã', 'å', 'ā'),
        'c' to listOf('ç', 'ć', 'č'),
        'd' to listOf('ď', 'ð'),
        'e' to listOf('è', 'é', 'ê', 'ë', 'ē', 'ė', 'ę'),
        'g' to listOf('ğ', 'ģ'),
        'i' to listOf('î', 'ï', 'í', 'ī', 'į', 'ì'),
        'l' to listOf('ł', 'ľ', 'ĺ'),
        'n' to listOf('ñ', 'ń', 'ň'),
        'o' to listOf('ô', 'ö', 'ò', 'ó', 'œ', 'ø', 'ō', 'õ'),
        'r' to listOf('ř', 'ŕ'),
        's' to listOf('ß', 'ś', 'š', 'ş'),
        't' to listOf('ť', 'þ', 'ţ'),
        'u' to listOf('û', 'ü', 'ù', 'ú', 'ū'),
        'y' to listOf('ÿ', 'ý'),
        'z' to listOf('ž', 'ź', 'ż'),
    )

    private val upperVariants: Map<Char, List<Char>> = mapOf(
        'a' to listOf('À', 'Á', 'Â', 'Ä', 'Æ', 'Ã', 'Å', 'Ā'),
        'c' to listOf('Ç', 'Ć', 'Č'),
        'd' to listOf('Ď', 'Ð'),
        'e' to listOf('È', 'É', 'Ê', 'Ë', 'Ē', 'Ė', 'Ę'),
        'g' to listOf('Ğ', 'Ģ'),
        'i' to listOf('Î', 'Ï', 'Í', 'Ī', 'Į', 'Ì'),
        'l' to listOf('Ł', 'Ľ', 'Ĺ'),
        'n' to listOf('Ñ', 'Ń', 'Ň'),
        'o' to listOf('Ô', 'Ö', 'Ò', 'Ó', 'Œ', 'Ø', 'Ō', 'Õ'),
        'r' to listOf('Ř', 'Ŕ'),
        's' to listOf('ẞ', 'Ś', 'Š', 'Ş'),
        't' to listOf('Ť', 'Þ', 'Ţ'),
        'u' to listOf('Û', 'Ü', 'Ù', 'Ú', 'Ū'),
        'y' to listOf('Ÿ', 'Ý'),
        'z' to listOf('Ž', 'Ź', 'Ż'),
    )

    fun variantsFor(baseLower: Char, uppercase: Boolean): List<Char> {
        val key = baseLower.lowercaseChar()
        return if (uppercase) upperVariants[key].orEmpty() else lowerVariants[key].orEmpty()
    }
}
