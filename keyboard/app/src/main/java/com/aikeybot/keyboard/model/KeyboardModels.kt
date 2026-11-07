package com.aikeybot.keyboard.model

/**
 * Типы специальных действий на клавишах
 */
enum class KeyAction {
    NONE,
    SHIFT,
    DELETE,
    SPACE,
    ENTER,
    SWITCH_LANGUAGE,
    SWITCH_TO_SYMBOLS,
    SWITCH_TO_MORE_SYMBOLS,
    SWITCH_TO_LETTERS,
    VOICE_INPUT,
    AI_MENU
}

/**
 * Описание отдельной клавиши на клавиатуре
 */
data class KeyModel(
    val primaryText: String = "",
    val secondaryText: String? = null,
    val action: KeyAction = KeyAction.NONE,
    val weight: Float = 1.0f, // Относительная ширина клавиши (пробел = 4.0, shift = 1.5 и т.д.)
    /** Варианты долгого нажатия (акценты и лигатуры). Пусто — используется [secondaryText]. */
    val longPress: List<String> = emptyList()
)

/**
 * Поддерживаемые языковые раскладки
 */
enum class KeyboardLayoutType(val languageId: String? = null) {
    RU("ru"),
    EN("en"),
    DE("de"),
    FR("fr"),
    ES("es"),
    IT("it"),
    PT("pt"),
    PL("pl"),
    TR("tr"),
    UK("uk"),
    SYMBOLS(null),
    SYMBOLS_2(null);

    /** Это буквенная раскладка (а не страница символов). */
    val isLanguage: Boolean get() = languageId != null
}

/**
 * Состояние регистра клавиатуры
 */
enum class ShiftState {
    OFF,
    ONCE,
    CAPS_LOCK
}
