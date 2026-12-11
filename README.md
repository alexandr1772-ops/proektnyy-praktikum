# Проектный практикум — трекер посещаемости

Учебный групповой проект для учёта посещаемости занятий: REST API на FastAPI, PostgreSQL и мобильный Android-клиент. Backend и база запускаются одной командой через Docker Compose; таблицы и демонстрационные данные создаются автоматически.

## Команда и роли

| Участник | Роль | Ответственность |
| --- | --- | --- |
| **Климов Н.** | Mobile | Android-приложение на Kotlin и Jetpack Compose |
| **Сурков Г.** | Backend, БД и ML | API, модели, схема PostgreSQL и ML-функция |
| **Гусаров А.** | QA / DevOps | GitHub, Docker Compose, PostgreSQL, pytest, CI и сетевой доступ |

Подробнее: [docs/team.md](docs/team.md).

## Запуск одной командой

Нужен запущенный Docker Desktop или Docker Engine с Compose. Для чистого локального демо выполните из корня репозитория:

```bash
docker compose --env-file .env.example up --build
```

После запуска откройте нужный адрес.

- `http://localhost:8000/health` — состояние API;
- `http://localhost:8000/health/db` — соединение с PostgreSQL и количество записей;
- `http://localhost:8000/docs` — Swagger UI;
- `http://localhost:8000/docs#/default` — журнал, отметки, сводка, риск и уведомления через API.

`GET /health/db` подтверждает соединение и возвращает счётчики шести основных таблиц: `users`, `groups`, `students`, `subjects`, `lessons`, `attendance`.

Остановка без удаления данных:

```bash
docker compose --env-file .env.example down
```

Для повторного демо с готовыми исходными данными используйте отдельное имя проекта Compose. Оно создаст новый том PostgreSQL, если ранее под этим именем база не запускалась.

```bash
docker compose --env-file .env.example -p attendance-defense up --build
```

## Переменные окружения и секреты

В [.env.example](.env.example) указаны значения для локального демо. Для своей установки скопируйте его в `.env`, замените пароли, выставьте `DEMO_DATA=false` и запустите `docker compose up --build`. Git игнорирует `.env`.

```dotenv
POSTGRES_DB=attendance
POSTGRES_USER=attendance
POSTGRES_PASSWORD=your_local_password
ADMIN_LOGIN=admin
ADMIN_PASSWORD=your_local_admin_password
DEMO_DATA=false
API_BIND_HOST=127.0.0.1
```

На новой демонстрационной базе создаются `demo-teacher` и `demo-student`. Пароли берутся из `DEMO_TEACHER_PASSWORD` и `DEMO_STUDENT_PASSWORD` выбранного файла окружения. Для уже заполненной базы администратор может создать аккаунты через `POST /staff` и `PUT /students/{id}/account`.

## Доступ к API с телефона

По умолчанию порт доступен на ноутбуке. Для проверки с телефона задайте `API_BIND_HOST=0.0.0.0` в собственном `.env`, замените демонстрационные пароли и подключите оба устройства к одной Wi-Fi сети.

1. Узнайте локальный IPv4-адрес ноутбука (`ipconfig`, `ip addr` или `ifconfig`).
2. Разрешите входящие TCP-подключения к порту 8000 в брандмауэре.
3. На телефоне откройте `http://<IP-НОУТБУКА>:8000/health`.

Например: `http://192.168.1.25:8000/health`. Для Android-клиента с обычным HTTP в отладочной конфигурации должен быть разрешён cleartext-трафик.

## База данных и ER-диаграмма

[ER-диаграмма и ограничения схемы](docs/er-diagram.md) · [Схема DBML](docs/schema.dbml).

База хранит пользователей, группы, студентов, предметы, занятия и отметки. Таблицы `staff_groups` и `access_sessions` хранят назначения сотрудников и сессии API. `risk_snapshots` хранит последнюю оценку по каждому студенту. Приложение создаёт недостающие таблицы и сохраняет старые отметки при обновлении схемы. В режиме демо новая база получает две группы, 15 студентов, пять предметов, историю и сегодняшнюю пару без отметок.

## API

Вызовите `POST /auth/login` с логином и паролем. Для следующих запросов передавайте `Authorization: Bearer <access_token>`. В Swagger UI нажмите **Authorize** и вставьте значение `access_token` из ответа. Токен действует восемь часов. Его нужно передавать и из Android-клиента.

| Метод | Путь | Назначение |
| --- | --- | --- |
| `GET`, `POST` | `/groups`, `/students`, `/subjects`, `/lessons` | Списки и создание записей |
| `GET`, `PUT`, `DELETE` | `/groups/{id}`, `/students/{id}`, `/subjects/{id}`, `/lessons/{id}` | Просмотр, обновление и удаление. Для занятия с отметками удаление возвращает 409 |
| `POST` | `/staff` | Создать аккаунт преподавателя или старосты с назначением групп |
| `PUT` | `/students/{id}/account` | Создать аккаунт существующему студенту. Администратор также может передать `account` при создании студента |
| `GET` | `/groups/{id}/students`, `/lessons/{id}/attendance` | Список студентов группы или отметок занятия |
| `POST`, `PATCH` | `/attendance`, `/attendance/{id}` | Создать или исправить отметку. Поле `note` принимает текст или `null` |
| `POST` | `/lessons/{id}/attendance/batch` | Одним запросом отметить всю группу. По умолчанию `present`, исключения передаются в `overrides` |
| `GET` | `/stats?group_id={id}`, `/stats/students/{id}`, `/stats/groups/{id}`, `/stats/subjects/{id}` | Статистика по списку студентов, студенту, группе или предмету |
| `POST`, `GET` | `/groups/{id}/students/import`, `/groups/{id}/attendance.csv` | Импорт списка и экспорт журнала CSV |
| `GET` | `/risk?group_id={id}&student_id={id}` | Оценка риска. Параметр `student_id` можно опустить для всей группы |
| `GET` | `/groups/{id}/journal?week_start=YYYY-MM-DD` | Студенты, пары и отметки с понедельника по воскресенье. Студент получает собственные данные |
| `GET` | `/stats/groups/{id}/weekly-summary` | Цифры и текстовая сводка выбранной недели для сотрудника группы |
| `GET` | `/notifications/absences` | Актуальные пропуски вошедшего студента за восемь недель |

**Правило статистики.** Процент = `(present + late) ÷ (present + absent + late + excused) × 100`. Опоздание засчитывается как присутствие. Уважительный пропуск входит в число отмеченных занятий. Занятия без отметки не входят в расчёт. При отсутствии отметок возвращается `0.0`. Для группы и предмета процент считается по общим счётчикам отметок. Параметр `weeks` задаёт период от 1 до 52 недель, по умолчанию 8.

**Права.** Администратор работает со всеми данными. Преподаватель и староста работают с назначенными группами. Студент видит свой профиль, отметки, статистику и прогноз. Справочник предметов доступен после входа. Группы, предметы и аккаунты создаёт администратор.

**CSV.** Импорт принимает тело запроса в UTF-8 с типом `text/csv`. Первая строка — `full_name`, далее по одному имени на строку. Совпадения имён в файле или с карточками группы возвращают 409. При ошибке весь импорт откатывается. Экспорт содержит даты, пары, предметы, студентов, статусы и примечания.

[Порядок показа на защите](demo/README.md) · [Архитектура](docs/architecture.md) · [Мобильный клиент](mobile/README.md)

## Мобильный клиент (Android)

Android-приложение на Kotlin и Jetpack Compose лежит в папке `mobile/`. Поддерживает роли `admin`, `teacher`, `starosta` и `student`, работает с реальным REST API и с локальным демо-режимом (переключение и ввод адреса сервера есть прямо на экране входа в меню **Подключение**).

Сборка и прогон проверок из папки `mobile`:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Для подключения к локальному бэкенду:
- на Android Emulator: `http://10.0.2.2:8000`;
- на реальном телефоне по USB: `adb reverse tcp:8000 tcp:8000` и адрес `http://127.0.0.1:8000`;
- по Wi-Fi: `http://<IP-ноутбука>:8000` (при `API_BIND_HOST=0.0.0.0` в локальном `.env`).

Подробнее: [mobile/README.md](mobile/README.md).

## Скриншоты интерфейса

| Список занятий | Журнал-сетка недели | Группа риска (ML) |
| :---: | :---: | :---: |
| ![Список занятий](demo/screenshots/01-lessons-list.png) | ![Сетка недели](demo/screenshots/02-weekly-grid.png) | ![Группа риска](demo/screenshots/03-risk-list.png) |

| Карточка студента | Экран студента | Уведомления о пропусках |
| :---: | :---: | :---: |
| ![Карточка студента](demo/screenshots/04-student-card.png) | ![Статистика студента](demo/screenshots/05-student-stats.png) | ![Уведомления](demo/screenshots/06-student-notifications.png) |

## Тестирование и CI

```bash
cd backend
python -m pip install -r requirements-dev.txt
python -m pytest -q tests --cov=app --cov-report=term-missing --cov-report=html --cov-fail-under=80
```

На каждый PR GitHub Actions запускает pytest с порогом покрытия 80%, проверяет Compose и выполняет сквозной сценарий с PostgreSQL.

Отчёты JUnit, XML и HTML покрытия доступны в артефакте `backend-test-reports`
на странице прогона GitHub Actions. Локальный HTML-отчёт открывается из
`backend/htmlcov/index.html`. QA-проверки спринтов 3–4 также проверяют изоляцию
чужих групп, границы недели и сохранность прогноза при отказе массовой отметки.

[Протокол QA спринтов 3–4 и подготовка к защите](docs/qa-sprints-3-4.md).

## ML-функция

`/risk` использует логистическую регрессию и возвращает `score`, уровень, причины, время расчёта и признак `stale`. Параметр `risk_level=high` оставляет только группу высокого риска. На синтетической контрольной выборке получены **accuracy 0,76** и **F1 0,6066**. [Признаки, целевая переменная и воспроизведение метрик](docs/ml_plan.md).

## Структура

```text
backend/       FastAPI, SQLAlchemy, заполнение БД, тесты и Dockerfile
mobile/        Android-клиент и материалы
demo/          сценарий защиты и скриншоты интерфейса
docs/          архитектура, роли, ER-схема и ML-план
compose.yaml   API + PostgreSQL
.github/       CI для pytest и Docker Compose
```
