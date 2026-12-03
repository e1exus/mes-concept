# Система управления производством лодок

`production` обслуживает REST API, заказы, работы, сессии, отчёты и историю. `staff` хранит сотрудников и доступность, принимает запросы по gRPC. У сервисов отдельные базы `boatproduction` и `boatstaff` в одном PostgreSQL. [Контракт gRPC](shared/src/main/proto/staff.proto).

## Запуск

Выполните из каталога `backend` с установленным Docker Compose.

```bash
docker compose up --build --wait
curl -fsS http://localhost:8080/api/health
```

Порт можно изменить переменной `APP_PORT`. REST API по умолчанию доступен на `http://localhost:8080`. [Swagger UI](http://localhost:8080/swagger-ui.html) · [OpenAPI JSON](http://localhost:8080/v3/api-docs).

Остановка выполняется через `docker compose down`. Сервисы ждут активные запросы и текущую обработку событий в пределах окна остановки. PostgreSQL и Kafka сохраняют данные в Docker volumes.

Перед переносом остановите `lab-1`. При первом запуске с её томом сервис `db-init` переносит сотрудников и доступность в новую базу вместе с их идентификаторами. Используйте тот же Compose project name, чтобы Docker подключил существующий том.

## Сценарий производства

| Шаг | REST | Основные поля запроса |
|---|---|---|
| Зарегистрировать заказ | `POST /api/orders` | `source`, `boatModel`, `configuration`, `deadline` |
| Добавить работу | `POST /api/orders/{orderId}/works` | `stage`, `title`, `minParticipants` |
| Создать сотрудника | `POST /api/employees` | `name` |
| Задать доступность | `POST /api/employees/{id}/availability` | `date`, `startTime`, `endTime` |
| Предложить сессию | `POST /api/works/{workId}/executions` | `creatorId`, `date`, `startTime`, `endTime`, `participantIds` |
| Ответить на приглашение | `POST /api/executions/{id}/responses` | `employeeId`, `accepted` |
| Сохранить результат | `POST /api/executions/{id}/result` | `employeeId`, `result`, `report` для `WORKED` |
| Подтвердить приёмку и завершить заказ | `POST /api/orders/{id}/accept`, затем `POST /api/orders/{id}/complete` | Пустое тело |

Сессия становится `AGREED` после согласия всех приглашённых. Инициатор, включивший себя в состав, подтверждается автоматически. При добавлении сессии и подтверждении участия `production` запрашивает доступность по gRPC и проверяет пересечения с уже согласованными сессиями.

Изменение доступности сохраняется вместе с событием в БД `staff`. Фоновая корутина отправляет событие в Kafka. После обработки событие появляется в журнале `production`, а будущие согласованные сессии без отчёта, потерявшие доступного участника, переходят в `CANCELLED`. Повторная доставка безопасна. Клиент может обновить состояние сессии через `GET /api/executions/{id}`.

## Ошибки

Ответы имеют поля `status` и `message`. `400` означает некорректный запрос, `404` -- отсутствующую запись, `409` -- нарушение бизнес-правила. Ошибка зависимости возвращается как `502`, её недоступность -- как `503`, истёкший дедлайн gRPC -- как `504`.

Дедлайн gRPC -- 4 секунды на операцию. При временной недоступности чтение получает один повтор в пределах этого дедлайна. Запись после таймаута может быть уже сохранена. Проверьте состояние через REST перед повторной отправкой запроса.

Если Kafka временно недоступна, `staff` сохраняет события в БД и повторяет публикацию. `production` повторяет обработку при временном сбое, некорректные сообщения отправляет в `staff-events.DLT`.

## Тесты и стиль

Интеграционные тесты запускают REST-сервер на случайном порту и работают с настоящими `staff`, PostgreSQL и Kafka. Запустите их в отдельном Compose-проекте.

```bash
docker compose -p mes-test --profile test run --build --rm test
docker compose -p mes-test down
./gradlew ktlintCheck
```

Для форматирования используйте `./gradlew ktlintFormat`.
