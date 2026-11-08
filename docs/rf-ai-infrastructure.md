# ИИ и распознавание речи в России: варианты для AiKeyBot

Документ отвечает на вопросы перед публикацией в RuStore:

1. какие LLM и STT можно подключить так, чтобы запросы **не уходили за границу**;
2. что из этого совместимо с текущим кодом;
3. что реально потянет наш VPS (4 ГБ RAM, 60 ГБ NVMe).

> Статус: ноябрь 2026. Тарифы, имена моделей и условия меняются — сверяйтесь с
> личным кабинетом провайдера. Юридические выводы — не юридическая консультация,
> см. `legal/README.md`.

**Яндекс исключён по требованию владельца** (политика и конкурирующая
ИИ-клавиатура), поэтому в рекомендациях его нет.

---

## 1. Что требует RuStore и закон

* **Политика конфиденциальности** обязательна, если приложение собирает
  персональные данные: категории, цели, сроки, удаление, контакт ответственного
  ([правила модерации RuStore, п. 5.1](https://www.rustore.ru/help/developers/publishing-and-verifying-apps/requirement-apps)).
* **Согласие на обработку** и **локализация** первичного сбора/хранения данных
  граждан РФ по 152-ФЗ (п. 5.2).
* **UGC**: правила контента, жалобы, контакт модерации (п. 3.5).
* **Платежи** декларируются; для подписки до оплаты показываются цена, период,
  дата первого списания, автопродление и способ отмены (п. 9.1–9.2).

Если LLM/STT за рубежом — это трансграничная передача (ст. 12 152-ФЗ), отдельное
согласие и риск вопросов на модерации. Поэтому цепочка «сервер → LLM → STT»
должна быть в РФ.

---

## 2. LLM в России (кроме Яндекса)

Наш код (`backend/app/core/ai.py`) использует `openai.AsyncOpenAI` и
`POST /chat/completions`. Подходит любой **OpenAI-совместимый** провайдер.

| Провайдер | Base URL | Авторизация | Модели | Данные в РФ | Совместимость |
|---|---|---|---|---|---|
| **NeuralDeep** | `https://api.neuraldeep.ru/v1` | Bearer `sk-…` | `qwen3.6-35b-a3b`, `qwen3.8-27b`, `qwen3.8-flash-next-ru` — на своих GPU в РФ; часть каталога — внешние вендоры (помечены) | да, для RF-моделей | без правок |
| **Selectel Token Factory** | `https://api.tf.selcloud.ru/v1` | Bearer API-ключ | Qwen, DeepSeek, GLM в дата-центрах Selectel в РФ | да | без правок |
| **Caila (MTS/Just AI)** | `https://caila.io/api/adapters/openai` | API-ключ Caila | каталог моделей; проверяйте регион обработки у каждой | зависит от модели | без правок |
| **GigaChat (Сбер)** | `https://gigachat.devices.sberbank.ru/api/v1` | OAuth-токен (≈30 мин) | `GigaChat`, `GigaChat-Pro`, `GigaChat-Max` | да | нужен refresh токена |
| **Cloud.ru Foundation Models** | `https://foundation-models.api.cloud.ru/v1` | Bearer | Qwen, DeepSeek, GigaChat и др. | да | без правок |
| **T-Bank T-Pro / T-Lite** | `https://api.tinkoff.ai/v1` (уточнить в ЛК) | Bearer | `t-pro`, `t-lite` | да | без правок |
| **LLMCOD** | уточнить в ЛК | API-ключ | заявляет OpenAI API с обработкой в РФ | да | проверить совместимость |
| **Свой сервер** (vLLM/Ollama) | `http://llm:8000/v1` | без ключа | Qwen2.5-1.5B/3B в квантовании | да | возможен, но см. §5 |

Практический выбор:

* **NeuralDeep** — один провайдер и для LLM, и для Whisper; RF-модели Qwen на
  своих GPU, оплата в рублях, бесплатный тариф для тестов, OpenAI-совместимый
  `/v1/chat/completions` и `/v1/audio/transcriptions`
  ([документация](https://neuraldeep.ru/docs)).
* **Selectel Token Factory** — DeepSeek/Qwen/GLM в дата-центрах Selectel в РФ,
  оплата за токены, ключ и модель из панели
  ([быстрый старт](https://docs.selectel.ru/token-factory/quickstart/)).
* **Caila** — если нужен каталог разных моделей; но регион обработки зависит от
  модели, для RuStore выбирайте только RF-модели.
* **GigaChat** — сильный русский, но OAuth-refresh обязателен.

### Конфигурация в `.env` (NeuralDeep, без правок кода)

```dotenv
AI_BASE_URL=https://api.neuraldeep.ru/v1
AI_API_KEY=sk-...
AI_DEFAULT_MODEL=qwen3.6-35b-a3b
AI_FAST_MODEL=qwen3.6-35b-a3b
AI_FALLBACK_BASE_URL=https://api.tf.selcloud.ru/v1
AI_FALLBACK_API_KEY=<ключ Selectel>
AI_FALLBACK_MODEL=<model_id DeepSeek из панели Selectel>
```

Selectel как резерв даёт независимость от одного провайдера: при 429/5xx
запрос уйдёт в Token Factory, тоже в РФ.

---

## 3. Распознавание речи (замена Whisper)

### 3.1. NeuralDeep Whisper — рекомендуется

`POST /v1/audio/transcriptions`, полностью OpenAI-совместим, модели:

* `whisper-1` — Whisper large-v3-turbo, 100+ языков;
* `whisper-podlodka-turbo` — дообучен под русский;
* `gigaam-v3` — русская GigaAM.

Форматы — всё, что читает ffmpeg; файл до 25 МБ; ответ до 240 секунд; на входе
любая частота, сервер сам приводит к 16 кГц моно
([документация](https://neuraldeep.ru/docs/transcribe.md)). Тела запросов по
умолчанию не сохраняются ([privacy](https://neuraldeep.ru/docs/privacy.md)).

Наш код менять не нужно:

```dotenv
WHISPER_BASE_URL=https://api.neuraldeep.ru/v1
WHISPER_API_KEY=sk-...
WHISPER_MODEL=whisper-podlodka-turbo
```

### 3.2. Другие облачные STT в РФ

| Сервис | API | Форматы/лимиты | Адаптер |
|---|---|---|---|
| **SaluteSpeech** (Сбер) | REST/async, OAuth | свои лимиты | нужен |
| **T-Bank VoiceKit** | REST/async | свои лимиты | нужен |
| **Yandex SpeechKit** | синхронный 1 МБ / 30 с, `oggopus`/`lpcm` | жёсткие лимиты | нужен, **но Яндекс исключён** |

### 3.3. Локальный Whisper

Технически ставится (`speaches`/faster-whisper, OpenAI-совместимый
`/v1/audio/transcriptions`), но на нашем VPS это плохая идея — см. §5.

---

## 4. Рекомендуемая связка для нашего VPS

* **LLM:** NeuralDeep, `qwen3.6-35b-a3b` (RF GPU) + Selectel Token Factory как
  fallback.
* **STT:** NeuralDeep `whisper-podlodka-turbo` (RF GPU).
* **Локально:** ничего тяжёлого — 4 ГБ остаются под бэкенд, Postgres, Redis и ботов.

Итог: данные не покидают РФ, латентность низкая (GPU провайдера), наш VPS не
тратит CPU на инференс.

---

## 5. Потянет ли VPS 4 ГБ / 60 ГБ NVMe

### 5.1. Текущий стек (без Whisper) — да, с запасом

| Компонент | Ожидаемое потребление |
|---|---|
| ОС + Docker | 500–700 МБ |
| PostgreSQL (shared_buffers 256 МБ) | 350–500 МБ |
| Redis (maxmemory 128 МБ) | 100–150 МБ |
| Бэкенд: FastAPI + aiogram + httpx | 250–400 МБ |
| Nginx/прокси (если на этом же VPS) | 50–100 МБ |
| Запас на пики и кэш | 300–500 МБ |
| **Итого** | **~1,6–2,3 ГБ из 4 ГБ** |

Несколько ботов — это ещё по 100–200 МБ на процесс; даже три бота оставляют
запас. Диск: образы Docker ~4–6 ГБ, БД — единицы ГБ, логи — с ротацией;
60 ГБ хватает.

### 5.2. Локальный Whisper — нет, не стоит

* Память: `faster-whisper` **small** int8 ≈ 1–1,2 ГБ с рантаймом, **base** ≈
  0,5–0,7 ГБ, **tiny** ≈ 0,3–0,4 ГБ. По памяти small ещё влезает, но…
* **Скорость на CPU без GPU.** На 2–4 vCPU коэффициент реального времени у
  small — единицы (30-секундная фраза может распознаваться десятки секунд),
  у base — около реального времени, у tiny — быстрее, но качество русского
  заметно хуже. Для клавиатуры, где ответ нужен через 1–2 секунды, это
  неприемлемо.
* Итог: локальный Whisper на этом VPS даст **медленную и менее точную**
  диктовку и будет конкурировать за CPU с ботами и API.

Если локальный STT принципиален — нужен VPS с 8–16 ГБ RAM и 4+ vCPU (для base),
либо GPU (для small/medium). Это дороже облачного STT и требует обслуживания.

### 5.3. Локальная LLM — тоже нет

Qwen 1.5B в Q4 занимает ~1,2 ГБ и оставляет мало запаса; 3B — ~2 ГБ, уже тесно
рядом с Postgres/Redis; 7B — ~4,5 ГБ, не влезает. Качество 1.5B–3B для русских
стилей и шаблонов заметно ниже облачных Qwen 35B, поэтому локальная LLM на 4 ГБ
не имеет смысла.

**Вывод:** стек потянет, локальный Whisper — нет. Ставим облачные LLM и STT в РФ
(NeuralDeep + Selectel fallback), а VPS оставляем под бэкенд.

### 5.4. Что сделать на VPS перед установкой

```bash
# swap на 2 ГБ — страховка от OOM при сборке образа и пиках
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# лимиты Docker-логов, чтобы диск не забился
# /etc/docker/daemon.json: {"log-driver":"json-file","log-opts":{"max-size":"10m","max-file":"3"}}
```

Проверить после запуска: `docker stats --no-stream`, `free -h`, `df -h`.

---

## 6. План переезда

1. Зарегистрироваться в **NeuralDeep**, создать `sk-` ключ, проверить бесплатный
   тариф на `qwen3.6-35b-a3b` и `whisper-podlodka-turbo`.
2. (Опционально) создать ключ в **Selectel Token Factory** для fallback.
3. Прописать `AI_*` и `WHISPER_*` в `.env` на VPS.
4. Перезапустить: `docker compose up -d --force-recreate`.
5. Проверить: «Проверить AI» в клавиатуре, `/keyboard/stt`, `/keyboard/template`,
   `/keyboard/stylize`.
6. Убедиться, что нет запросов к зарубежным доменам:
   ```bash
   docker compose logs --tail=300 backend | grep -Ei 'openai|deepseek|anthropic'
   ```
7. Обновить «Передача третьим лицам» в `legal/privacy-policy.md`: указать
   NeuralDeep/Selectel и РФ.

---

## 7. Источники

* RuStore, правила модерации: [требования к приложениям](https://www.rustore.ru/help/developers/publishing-and-verifying-apps/requirement-apps).
* NeuralDeep: [сайт](https://neuraldeep.ru), [документация](https://neuraldeep.ru/docs), [транскрибация](https://neuraldeep.ru/docs/transcribe.md), [privacy](https://neuraldeep.ru/docs/privacy.md), [тарифы](https://neuraldeep.ru/pricing).
* Selectel Token Factory: [быстрый старт](https://docs.selectel.ru/token-factory/quickstart/), [анонс DeepSeek V4.1 Flash в РФ](https://selectel.ru/blog/deepseek-v4-1-flash-token-factory/).
* Caila: [OpenAI-совместимый API](https://docs.caila.io/hub/api/openai-api/).
* GigaChat: [совместимость с OpenAI](https://developers.sber.ru/docs/ru/gigachat/guides/compatible-openai).
* Cloud.ru Foundation Models: [каталог](https://cloud.ru/products/evolution-ai-factory/catalog-foundation-models).
* speaches (локальный Whisper): [github.com/speaches-ai/speaches](https://github.com/speaches-ai/speaches).
