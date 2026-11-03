# Правила минификации/обфускации кода (ProGuard/R8).
#
# Сейчас isMinifyEnabled = false, поэтому этот файл фактически не используется,
# но он должен существовать, т.к. путь указан в `release { proguardFiles(...) }`
# в app/build.gradle.kts. Если в будущем включите минификацию, добавьте сюда
# keep-правила (например, для Gson DTO: -keep class com.aikeybot.keyboard.network.** { *; }).