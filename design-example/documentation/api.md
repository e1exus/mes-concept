# Контракт Заглотуса

| Метод и путь относительно API | Тело или query | Ответ |
| --- | --- | --- |
| GET /session | — | User |
| PATCH /session | name, avatar (PNG/JPEG/WebP data URL, пустая строка удаляет аватар) | User |
| POST /auth/login | email, password | Session |
| POST /auth/register | name, email, password | Session |
| POST /auth/providers/:provider | пустой объект | Session |
| POST /auth/logout | token | { ok: true } |
| GET /boards | — | Workspace |
| POST /boards | name, groupCode (необязательно) | BoardWithRole |
| GET /boards/:board/members | — | Members |
| POST /boards/:board/invitations | email | Invitation |
| POST /invitations/:id/accept | пустой объект | BoardWithRole |
| GET /boards/:board/planner | — | PlannerData с работами, своими шагами и расписанием практик |
| GET /boards/:board/deadlines | Query: q, status (all/open/done), page | DeadlinePage |
| POST /boards/:board/deadlines | Draft | DeadlineItem |
| GET /boards/:board/deadlines/:id | — | DeadlineItem |
| PATCH /boards/:board/deadlines/:id | Draft | DeadlineItem |
| DELETE /boards/:board/deadlines/:id | — | { ok: true } |
| POST /boards/:board/deadlines/:id/plan | days (1–14), lang (ru/en) | StepDraft[] |
| PUT /boards/:board/deadlines/:id/progress | steps, done или lane (todo/doing/done) | DeadlineItem |
| GET /boards/:board/deadlines/:id/queue | — | QueueView |
| POST /boards/:board/deadlines/:id/queue | action (join/leave/serve), entryId для serve | QueueView |

- `400`: некорректное поле, дубликат, истёкшее приглашение или изменившаяся очередь.
- `401`: неверные данные входа или отсутствующая сессия.
- `403`: чужая доска, недостаточная роль или приглашение на другую почту.
- `404`: доска, работа, практика, провайдер или приглашение отсутствует.