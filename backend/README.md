# Система управления производством лодок

Backend-приложение на Kotlin и Spring Boot для управления изготовлением лодок: заказами, работами, сотрудниками, доступностью и согласованием выполнения.

## Архитектура

Модульный монолит с элементами гексагональной архитектуры.

Модули:

- `order` -- заказы и их жизненный цикл
- `work` -- производственные работы
- `employee` -- сотрудники и интервалы доступности
- `planning` -- предложения, согласование и отчёты
- `history` -- журнал событий
- `common` -- общие ошибки и настройки

Структура модулей:

- `domain` -- бизнес-модели
- `application` -- сервисы и порты
- `infrastructure` -- R2DBC-репозитории
- `presentation` -- REST-контроллеры

## Запуск

Требуется Docker с Docker Compose.

Из корня проекта:

```bash
docker compose up --build -d
```

Проверить контейнеры:

```bash
docker compose ps
```

Проверить приложение:

```bash
curl http://localhost:8080/api/health
```

Ожидаемый ответ:

```json
{"status":"OK"}
```

Swagger UI:

http://localhost:8080/swagger-ui.html

OpenAPI JSON:

http://localhost:8080/v3/api-docs

Запросы приложения используют R2DBC (`DB_R2DBC_URL`). Flyway применяет миграции при запуске через отдельный JDBC URL (`DB_URL`). В Docker Compose оба адреса настроены автоматически.

## Интеграционные тесты

Тесты расположены в:

`src/test/kotlin/ru/e1exus/ProductionIntegrationTest.kt`

Запуск тестов через Docker Compose:

```bash
docker compose --profile test run --rm test
```

Тесты запускают Spring Boot и проверяют API и операции через R2DBC на отдельном PostgreSQL. Данные тестовой базы хранятся в памяти и удаляются при остановке контейнера `test-postgres`.

## Основные эндпоинты

### Заказы

- `POST /api/orders` -- создать заказ
- `GET /api/orders` -- список заказов
- `GET /api/orders/{id}` -- получить заказ
- `PUT /api/orders/{id}` -- изменить заказ
- `POST /api/orders/{id}/accept` -- приёмка заказчиком
- `POST /api/orders/{id}/complete` -- завершить заказ
- `POST /api/orders/{id}/cancel` -- отменить заказ

### Работы

- `POST /api/orders/{orderId}/works` -- создать работу
- `GET /api/orders/{orderId}/works` -- работы заказа
- `GET /api/works/{id}` -- получить работу
- `PUT /api/works/{id}` -- изменить работу
- `POST /api/works/{id}/cancel` -- отменить работу

### Сотрудники

- `POST /api/employees` -- создать сотрудника
- `GET /api/employees` -- список сотрудников
- `GET /api/employees/{id}` -- получить сотрудника
- `POST /api/employees/{id}/availability` -- добавить доступность
- `GET /api/employees/{id}/availability` -- получить интервалы
- `PUT /api/employees/{id}/availability/{intervalId}` -- изменить интервал
- `DELETE /api/employees/{id}/availability/{intervalId}` -- удалить интервал
- `GET /api/employees/{id}/check-availability` -- проверить доступность

### Планирование

- `POST /api/works/{workId}/executions` -- предложить выполнение
- `GET /api/works/{workId}/executions` -- сессии работы
- `GET /api/executions/{id}` -- получить сессию
- `POST /api/executions/{id}/responses` -- ответ на приглашение
- `POST /api/executions/{id}/cancel` -- отменить сессию

### Результаты

- `POST /api/executions/{id}/result` -- отправить отчёт
- `GET /api/executions/{id}/result` -- получить отчёт

## Просмотр логов

```bash
docker compose logs --tail=100 app
```

## Остановка

```bash
docker compose down
```

Обычная остановка сохраняет данные PostgreSQL.

Удаление контейнеров вместе с данными:

```bash
docker compose down -v
```