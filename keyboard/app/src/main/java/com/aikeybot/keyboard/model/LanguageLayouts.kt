package com.aikeybot.keyboard.model

/**
 * Реестр языковых раскладок.
 *
 * Сейчас поддерживаются: русская (ЙЦУКЕН), английская (QWERTY), немецкая (QWERTZ),
 * французская (AZERTY) и испанская (QWERTY).
 *
 * Как добавить язык:
 *  1. добавить `LanguageLayout` с рядами букв и долгими нажатиями;
 *  2. включить его в [all];
 *  3. добавить значение в [KeyboardLayoutType] и в настройки языков.
 *
 * Тесты [LanguageLayoutsTest] и [KeyboardLayoutProviderTest] проверят, что ряды
 * не пустые, буквы не дублируются, а у клавиш есть общие действия.
 */
object LanguageLayouts {

    val russian = LanguageLayout(
        id = "ru",
        title = "Русский",
        rows = listOf(
            listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х", "ъ"),
            listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
            listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю")
        ),
        // «ъ» почти не нужен отдельной клавишей; «е» -> «ё» обрабатывается отдельно,
        // чтобы Shift давал «Ё».
        longPress = mapOf('ь' to listOf("ъ"))
    )

    val english = LanguageLayout(
        id = "en",
        title = "English",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        )
    )

    /** Немецкая QWERTZ: z сверху, умлауты отдельными клавишами. */
    val german = LanguageLayout(
        id = "de",
        title = "Deutsch",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä"),
            listOf("y", "x", "c", "v", "b", "n", "m", "ß")
        ),
        longPress = mapOf(
            'a' to listOf("à", "á"),
            'e' to listOf("é", "è"),
            'u' to listOf("ù", "û"),
            'o' to listOf("ó", "ô")
        )
    )

    /** Французская AZERTY: буквы-акценты на долгом нажатии. */
    val french = LanguageLayout(
        id = "fr",
        title = "Français",
        rows = listOf(
            listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m"),
            listOf("w", "x", "c", "v", "b", "n")
        ),
        longPress = mapOf(
            'a' to listOf("à", "â", "æ"),
            'c' to listOf("ç"),
            'e' to listOf("é", "è", "ê", "ë"),
            'i' to listOf("î", "ï"),
            'o' to listOf("ô", "œ"),
            'u' to listOf("ù", "û", "ü")
        )
    )

    /** Испанская QWERTY: ñ отдельной клавишей, акценты на долгом нажатии. */
    val spanish = LanguageLayout(
        id = "es",
        title = "Español",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ),
        longPress = mapOf(
            'a' to listOf("á", "à"),
            'e' to listOf("é", "è"),
            'i' to listOf("í", "ì"),
            'n' to listOf("ñ"),
            'o' to listOf("ó", "ò"),
            'u' to listOf("ú", "ü")
        )
    )

    /** Итальянская QWERTY: акценты на гласных. */
    val italian = LanguageLayout(
        id = "it",
        title = "Italiano",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ),
        longPress = mapOf(
            'a' to listOf("à"),
            'e' to listOf("è", "é"),
            'i' to listOf("ì"),
            'o' to listOf("ò"),
            'u' to listOf("ù")
        )
    )

    /** Португальская QWERTY: ã õ ç на долгом нажатии. */
    val portuguese = LanguageLayout(
        id = "pt",
        title = "Português",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ),
        longPress = mapOf(
            'a' to listOf("ã", "á", "â"),
            'c' to listOf("ç"),
            'e' to listOf("é", "ê"),
            'i' to listOf("í"),
            'o' to listOf("õ", "ó", "ô"),
            'u' to listOf("ú")
        )
    )

    /** Польская QWERTY: все девять диакритик — на долгом нажатии базовых букв. */
    val polish = LanguageLayout(
        id = "pl",
        title = "Polski",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m")
        ),
        longPress = mapOf(
            'a' to listOf("ą"),
            'c' to listOf("ć"),
            'e' to listOf("ę"),
            'l' to listOf("ł"),
            'n' to listOf("ń"),
            'o' to listOf("ó"),
            's' to listOf("ś"),
            'z' to listOf("ż", "ź")
        )
    )

    /** Турецкая QWERTY: ı ş ğ ü ö ç отдельными клавишами. */
    val turkish = LanguageLayout(
        id = "tr",
        title = "Türkçe",
        rows = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "ı", "o", "p", "ğ", "ü"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ş", "i"),
            listOf("z", "x", "c", "v", "b", "n", "m", "ö", "ç")
        )
    )

    /** Украинская ЙЦУКЕН: і ї є ґ отдельными клавишами. */
    val ukrainian = LanguageLayout(
        id = "uk",
        title = "Українська",
        rows = listOf(
            listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х", "ї"),
            listOf("ф", "і", "в", "а", "п", "р", "о", "л", "д", "ж", "є"),
            listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ґ")
        )
    )

    /** Все раскладки в порядке показа в настройках и листания глобусом. */
    val all: List<LanguageLayout> = listOf(
        russian, english, german, french, spanish,
        italian, portuguese, polish, turkish, ukrainian
    )

    fun byId(id: String): LanguageLayout? = all.firstOrNull { it.id == id }
}
