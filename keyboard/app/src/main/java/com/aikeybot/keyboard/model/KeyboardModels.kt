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
    AI_MENU,
    SETTINGS
}

/**
 * Описание отдельной клавиши на клавиатуре
 */
data class KeyModel(
    val primaryText: String = "",
    val secondaryText: String? = null,
    val action: KeyAction = KeyAction.NONE,
    val weight: Float = 1.0f // Относительная ширина клавиши (пробел = 4.0, shift = 1.5 и т.д.)
)

/**
 * Поддерживаемые языковые раскладки
 */
enum class KeyboardLayoutType {
    RU,
    EN,
    SYMBOLS,
    SYMBOLS_2
}

/**
 * Состояние регистра клавиатуры
 */
enum class ShiftState {
    OFF,
    ONCE,
    CAPS_LOCK
}
