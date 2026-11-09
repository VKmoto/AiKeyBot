# ADR 0005: зависимости, обновления и аудит

**Статус:** принято.

## Контекст

Зависимости обновляются Dependabot, но один PR уже пытался поднять pydantic выше
`<2.14`, который жёстко требует `aiogram 3.31`. Полного lockfile пока нет: сборка
ставит диапазоны из `requirements.txt`.

## Решение

* Dependabot обновляет pip, GitHub Actions и Docker еженедельно.
* Несовместимые диапазоны фиксируются в `dependabot.yml` (`pydantic >=2.14`
  игнорируется, пока aiogram её не поддержит), а не «ручным merge».
* `pydantic`/`aiogram` считаются связанной парой: сначала обновляется aiogram,
  затем pydantic.
* `requirements-dev.txt` — только для CI/разработки; в production-образ не попадает.
* `pip check` в CI проверяет, что установленное окружение не имеет конфликтов.
* Аудит: `backend/scripts/audit_dependencies.sh` (`pip-audit`) — ежемесячно и
  перед релизом. В CI: информационный шаг в backend-ci и отдельный
  weekly workflow `.github/workflows/dependency-audit.yml` (блокирующий).
  Блокирующие CVE исправляются обновлением или точечным пиннингом.
* Lockfile: workflow `.github/workflows/lockfile.yml` генерирует
  `requirements.lock` (`pip-compile --generate-hashes`) и коммитит его; CI и
  Docker используют lock, если он содержит пакеты. Файл-заглушка до первого
  прогона не содержит версий — это осознанный bootstrap.

## Последствия

* Обновления не ломают сборку «несовместимым» PR.
* Пока нет lockfile, воспроизводимость ограничена диапазонами; это известный
  технический долг, а не скрытая проблема.
