# Заглотус

Заглотус помогает студентам вести общие дедлайны группы. Староста заводит доску, приглашает участников и публикует работы. Студент переносит личные работы по канбану и распределяет шаги по календарю с помощью агента. После сдачи работы питомец получает угощение.

На календаре есть занятия из расписания группы. Если срок работы привязан к практике, участники записываются в очередь. Администратор принимает работы по порядку, а открытые доски получают новые данные по WebSocket. Те же доски можно заводить для личных и командных проектов.

## Доменная модель

```mermaid
erDiagram
  USER ||--|| PET : adopts
  USER ||--o{ MEMBERSHIP : joins
  BOARD ||--o{ MEMBERSHIP : includes
  USER ||--o{ INVITATION : sends
  BOARD ||--o{ INVITATION : issues
  USER ||--o{ DEADLINE : publishes
  BOARD ||--o{ DEADLINE : contains
  USER ||--o{ PROGRESS : tracks
  DEADLINE ||--o{ PROGRESS : has
  PROGRESS ||--o{ STEP : contains
  PROGRESS ||--o| FEEDING : awards
  PET ||--o{ FEEDING : receives
  BOARD ||--o{ PRACTICE : imports
  PRACTICE o|--o{ DEADLINE : schedules
  DEADLINE ||--o{ QUEUE_ENTRY : has
  USER ||--o{ QUEUE_ENTRY : reserves
  USER {
    string id PK
    string name
    string email UK
    string avatar
  }
  BOARD {
    string id PK
    string name
    string groupCode
    datetime createdAt
  }
  MEMBERSHIP {
    string id PK
    string boardId FK
    string userId FK
    string role
  }
  INVITATION {
    string id PK
    string boardId FK
    string authorId FK
    string email
    datetime createdAt
    datetime expiresAt
    datetime acceptedAt
  }
  PRACTICE {
    string id PK
    string boardId FK
    date date
    time startsAt
    time endsAt
    string title
    string titleEn
    string room
  }
  DEADLINE {
    string id PK
    string boardId FK
    string authorId FK
    string practiceId FK
    string title
    string description
    string kind
    string foodUrl
    json assessment
    datetime createdAt
    date dueAt
  }
  QUEUE_ENTRY {
    string id PK
    string deadlineId FK
    string userId FK
    datetime joinedAt
    datetime servedAt
  }
  PROGRESS {
    string id PK
    string userId FK
    string deadlineId FK
    string lane
    datetime closedAt
  }
  STEP {
    string id PK
    string progressId FK
    string title
    date plannedAt
    boolean done
  }
  PET {
    string id PK
    string userId FK, UK
    string name
  }
  FEEDING {
    string id PK
    string petId FK
    string progressId FK, UK
    string foodUrl
    datetime createdAt
  }
```