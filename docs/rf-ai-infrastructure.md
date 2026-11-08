# ИИ и распознавание речи в России: варианты для AiKeyBot

Документ отвечает на два вопроса перед публикацией в RuStore:

1. какие LLM и STT можно подключить так, чтобы запросы **не уходили за границу**;
2. что из этого совместимо с текущим кодом без переписывания.

> Статус: исследование на ноябрь 2026. Тарифы и точные имена моделей меняются —
> перед покупкой сверяйтесь с личным кабинетом провайдера. Юридические выводы —
> не юридическая консультация, см. `legal/README.md`.

---

## 1. Что требует RuStore и закон

* **Политика конфиденциальности** обязательна, если приложение собирает
  персональные данные; она должна быть в карточке и внутри приложения, на русском
  языке, с категориями данных, целями, сроками хранения, порядком удаления и
  контактом ответственного ([правила модерации RuStore, п. 5.1](https://www.rustore.ru/help/developers/publishing-and-verifying-apps/requirement-apps)).
* **Согласие на обработку** — в случаях, предусмотренных законом, включая отдельное
  согласие; локализация первичного сбора и хранения данных граждан РФ — по
  152-ФЗ (п. 5.2 тех же правил).
* **UGC**: если пользователь создаёт контент (у нас — свои шаблоны и тексты),
  нужны правила допустимого контента (Terms of Use), механизм жалоб и контакт
  модерации (п. 3.5).
* **Платежи** декларируются в консоли RuStore; для подписки до оплаты показываются
  цена, период, дата первого списания, условия автопродления и способ отмены
  (п. 9.1–9.2).

Если LLM/STT находятся за рубежом, их использование — это передача данных
иностранному получателю (ст. 12 152-ФЗ), требующая отдельного основания и
уведомления. Для RuStore проще и безопаснее **вся цепочка в РФ**: сервер, LLM, STT.

---

## 2. LLM в России

Наш код (`backend/app/core/ai.py`) использует `openai.AsyncOpenAI` и стандартный
`POST /chat/completions`. Значит, подходит любой провайдер с **OpenAI-совместимым**
chat API; иначе нужен адаптер.

| Провайдер | Base URL | Авторизация | Модели (пример) | Совместимость с нашим кодом |
|---|---|---|---|---|
| **Yandex AI Studio** (YandexGPT, Qwen, DeepSeek) | `https://llm.api.cloud.yandex.net/v1` (или `https://ai.api.cloud.yandex.net/v1`) | `Authorization: Api-Key <ключ>` (или IAM-токен через Bearer) | `gpt://<folder_id>/yandexgpt/latest`, `gpt://<folder_id>/yandexgpt-lite/latest`, Qwen/DeepSeek в каталоге | Chat — да. Нужен заголовок `Api-Key`: либо IAM-токен (живёт 12 ч), либо небольшая правка клиента (`default_headers`) |
| **GigaChat** (Сбер) | `https://gigachat.devices.sberbank.ru/api/v1` | OAuth: токен из `https://ngw.devices.sberbank.ru:9443/api/v2/oauth`, затем `Authorization: Bearer <access_token>` | `GigaChat`, `GigaChat-Pro`, `GigaChat-Max` | Chat — да, но токен живёт ~30 минут: нужен фоновой refresh |
| **T-Bank T-Pro / T-Lite** | `https://api.tinkoff.ai/v1` (уточнить в ЛК) | `Authorization: Bearer <API-ключ>` | `t-pro`, `t-lite` | Chat — да, если endpoint и модели совпадают |
| **Cloud.ru Foundation Models** | `https://foundation-models.api.cloud.ru/v1` | `Authorization: Bearer <ключ>` | Qwen, DeepSeek, GigaChat и др. | Chat — да |
| **Свой сервер** (vLLM / Ollama) | `http://llm:8000/v1` внутри сети Docker | без внешнего ключа | Qwen2.5, DeepSeek, GigaChat-совместимые веса | Chat — да; нужен GPU и DevOps |

Практический вывод:

* **Yandex AI Studio** — самый простой вход: российское облако, есть и YandexGPT,
  и открытые модели, оплата в рублях, документация по OpenAI-совместимости
  ([каталог моделей](https://cloud.ru/products/evolution-ai-factory/catalog-foundation-models),
  [справка по API](https://aistudio.yandex.ru/)).
* **GigaChat** — сильный русский язык, но OAuth-токен нужно обновлять; добавляется
  маленький сервис refresh.
* **Cloud.ru** — удобно, если хочется Qwen/DeepSeek «как есть» в РФ.
* **Свой GPU-сервер** — максимум контроля и ноль внешних передач, но дороже и
  требует администрирования.

### Конфигурация в нашем `.env`

Для любого OpenAI-совместимого провайдера достаточно переменных:

```dotenv
AI_BASE_URL=https://llm.api.cloud.yandex.net/v1
AI_API_KEY=<ключ провайдера>
AI_DEFAULT_MODEL=gpt://<folder_id>/yandexgpt/latest
AI_FAST_MODEL=gpt://<folder_id>/yandexgpt-lite/latest
AI_FALLBACK_BASE_URL=
AI_FALLBACK_API_KEY=
AI_FALLBACK_MODEL=
```

Если у провайдера нестандартный заголовок авторизации (Yandex `Api-Key`),
нужна правка `ai.py`: передать `default_headers={"Api-Key": key}` в `AsyncOpenAI`
(заголовок задаётся конфигом, ключ остаётся в `.env`). GigaChat требует внешнего
refresh-сервиса OAuth-токена — это отдельная небольшая задача.

---

## 3. Распознавание речи (замена Whisper)

Наш STT (`/keyboard/stt`) отправляет WAV в `audio.transcriptions` OpenAI-совместимого
клиента. Отсюда два пути.

### 3.1. Локальный Whisper — рекомендуется

Поставить рядом с бэкендом контейнер, который отдаёт **OpenAI-совместимый**
`POST /v1/audio/transcriptions`:

* [speaches](https://github.com/speaches-ai/speaches) (бывший faster-whisper-server) —
  модели Whisper любого размера, русский язык, GPU/CPU, совместим с OpenAI SDK;
* альтернативы: `whisper.cpp` server, `faster-whisper` + свой FastAPI-адаптер.

Плюсы: запросы **не покидают наш сервер**, нет оплаты за минуты, нет лимитов
провайдера. Минусы: нужен CPU/GPU и место под модель (small ~500 МБ, medium ~1.5 ГБ).

Конфигурация:

```dotenv
WHISPER_BASE_URL=http://whisper:8000/v1
WHISPER_API_KEY=local
WHISPER_MODEL=Systran/faster-whisper-small
```

Код менять не нужно — `openai` SDK обратится по указанному адресу.

### 3.2. Российские облачные STT

| Сервис | API | Ограничения | Совместимость |
|---|---|---|---|
| **Yandex SpeechKit** | `POST https://stt.api.cloud.yandex.net/speech/v1/stt:recognize` (синхронный) | файл ≤ **1 МБ**, ≤ **30 секунд**, моно, `oggopus` или `lpcm` ([документация](https://docs.yandex.cloud/kz/ru/speechkit/stt/api/request-api.md)) | Не OpenAI-совместим: нужен адаптер; длинные записи — через асинхронное распознавание и Object Storage |
| **SaluteSpeech** (Сбер) | REST/async, OAuth | свои лимиты по длительности и форматам ([документация](https://developers.sber.ru/docs/ru/salutespeech/rest/salutespeech-rest-api)) | Нужен адаптер |
| **T-Bank VoiceKit** | REST/async | свои лимиты | Нужен адаптер |

Наши записи — 16 кГц моно WAV; синхронный SpeechKit принимает `lpcm` (сырые
сэмплы без WAV-заголовка) с `sampleRateHertz=16000`, но упирается в 30 секунд.
Для длинных фраз понадобится асинхронный режим или локальный Whisper.

**Рекомендация:** локальный Whisper (3.1) — быстрее всего закрывает требование
«данные не уходят за границу» и не требует адаптера. Облачный SpeechKit — как
резерв, если нет ресурсов под модель.

---

## 4. План переезда (без простоя)

1. Выбрать LLM (например, Yandex AI Studio) и локальный Whisper.
2. Поднять Whisper-контейнер рядом с бэкендом (в той же Docker-сети).
3. Прописать в `.env` новые `AI_*` и `WHISPER_*`.
4. Прогнать проверки: `/health`, «Проверить AI» в клавиатуре, `/keyboard/stt`,
   `/keyboard/template`, `/keyboard/stylize`.
5. Убедиться, что исходящих запросов к зарубежным доменам больше нет:
   ```bash
   docker compose logs --tail=200 backend | grep -Ei 'api\.openai|deepseek|anthropic'
   ```
   (после переезда — пусто).
6. Обновить раздел «Передача третьим лицам» в политике конфиденциальности:
   указать фактических получателей и их страну.
7. Если до переезда данные уходили за рубеж — оформить согласие на трансграничную
   передачу и уведомить Роскомнадзор (см. `legal/README.md`).

---

## 5. Источники

* RuStore, правила модерации: [требования к приложениям](https://www.rustore.ru/help/developers/publishing-and-verifying-apps/requirement-apps).
* GigaChat, совместимость с OpenAI: [developers.sber.ru](https://developers.sber.ru/docs/ru/gigachat/guides/compatible-openai).
* Cloud.ru Foundation Models: [каталог](https://cloud.ru/products/evolution-ai-factory/catalog-foundation-models), [запросы к LLM](https://cloud.ru/docs/foundation-models/ug/topics/guides__llm-prompt-request).
* Yandex SpeechKit, синхронный API: [docs.yandex.cloud](https://docs.yandex.cloud/kz/ru/speechkit/stt/api/request-api.md).
* SaluteSpeech REST: [developers.sber.ru](https://developers.sber.ru/docs/ru/salutespeech/rest/salutespeech-rest-api).
* speaches (локальный Whisper с OpenAI API): [github.com/speaches-ai/speaches](https://github.com/speaches-ai/speaches).
