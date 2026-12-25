import type { Board, Deadline, Feeding, Invitation, Membership, Pet, Practice, Progress, QueueEntry, Step, User } from '../../entities/model';

interface DemoUser extends User { password?: string }
export interface Database {
  users: DemoUser[];
  sessions: Record<string, string>;
  boards: Board[];
  members: Membership[];
  invitations: Invitation[];
  deadlines: Deadline[];
  progress: Progress[];
  steps: Step[];
  pets: Pet[];
  feedings: Feeding[];
  queue: QueueEntry[];
}

export const uid = () => crypto.randomUUID();
export const now = () => new Date().toISOString();
export function day(offset = 0) {
  const date = new Date();
  date.setDate(date.getDate() + offset);
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-');
}

export function fixtures(): Database {
  const rows = [
    ['Лабораторная № 5', 'Lab assignment 5', 'Сверстать структуру SPA. Проверить семантику, формы и сценарий навигации.', 'Build the SPA structure. Check semantics, forms and navigation.', 'code', 2],
    ['Разбор задач по графам', 'Graph problem set', 'Решить задачи на обход и проверить асимптотику.', 'Solve the traversal exercises and check time complexity.', 'study', 4],
    ['Макет личного кабинета', 'Profile layout', 'Собрать два состояния экрана и подготовить адаптивную версию.', 'Design two screen states and a responsive layout.', 'design', 6],
    ['Конспект по сетям', 'Networking notes', 'Выделить главные понятия и добавить примеры.', 'Summarize key ideas and add examples.', 'study', 8],
    ['Типизация API', 'API types', 'Описать типы запросов и ответов для доски.', 'Define request and response types for the board.', 'code', 10],
    ['Практика по TypeScript', 'TypeScript practice', 'Решить упражнения с обобщёнными типами.', 'Work through the generics exercises.', 'code', -1],
    ['Палитра проекта', 'Project palette', 'Согласовать цвета и проверить контраст.', 'Finalize the colors and check contrast.', 'design', -2],
  ] as const;
  const deadlines = rows.map(([title, translated, description, details, kind, offset], index): Deadline => ({
    id: 'deadline-' + index, boardId: 'm3308', authorId: 'demo', title, description, kind,
    createdAt: day(-9), dueAt: day(offset), practiceId: index === 0 ? 'practice-web' : undefined, foodUrl: '/food.webp', translation: { title: translated, description: details },
  }));
  const progress = [0, 5, 6].map(index => ({
    id: 'progress-' + index, userId: 'demo', deadlineId: 'deadline-' + index, closedAt: index === 0 ? undefined : day(-1),
  }));
  return {
    users: [{ id: 'demo', name: 'Саша Волков', email: 'demo@example.test', password: 'zaglotus-demo' },
      { id: 'anya', name: 'Аня Ким', email: 'anya@example.test', password: 'zaglotus-demo' }],
    sessions: { 'demo-session': 'demo' },
    boards: [{ id: 'm3308', name: 'М3308', groupCode: 'М3308', createdAt: day(-10) }],
    members: [{ id: 'demo-member', boardId: 'm3308', userId: 'demo', role: 'admin' },
      { id: 'anya-member', boardId: 'm3308', userId: 'anya', role: 'member' }],
    invitations: [], deadlines, progress, queue: [],
    steps: [
      { id: 'read', progressId: 'progress-0', title: 'Прочитать условия', plannedAt: day(), done: true },
      { id: 'layout', progressId: 'progress-0', title: 'Собрать разметку', plannedAt: day(1), done: false },
      { id: 'check', progressId: 'progress-0', title: 'Проверить формы и навигацию', plannedAt: day(2), done: false },
    ],
    pets: [{ id: 'pet-demo', userId: 'demo', name: 'Заглотус' }, { id: 'pet-anya', userId: 'anya', name: 'Заглотус' }],
    feedings: progress.filter(item => item.closedAt).map(item => ({ id: item.id, petId: 'pet-demo', progressId: item.id, createdAt: day(-1) })),
  };
}

const key = 'zaglotus-mock-v1';
export function read(): Database {
  const value = localStorage.getItem(key);
  if (value) {
    const saved: Database = JSON.parse(value);
    if (!saved.queue) {
      saved.queue = [];
      const lab = saved.deadlines.find(item => item.id === 'deadline-0');
      if (lab && lab.dueAt === day(2)) lab.practiceId = 'practice-web';
      write(saved);
    }
    return saved;
  }
  const initial = fixtures();
  write(initial);
  return initial;
}
// Simulates the normalized schedule returned by the my.itmo adapter.
export function practices(db: Database, boardId: string): Practice[] {
  const board = db.boards.find(item => item.id === boardId);
  if (boardId !== 'm3308' && !/^[МM]3308$/i.test(board?.groupCode || '')) return [];
  const firstDeadline = db.deadlines.find(item => item.id === 'deadline-0');
  const firstDay = firstDeadline?.createdAt;
  const anchor = firstDay ? new Date(firstDay + 'T12:00:00') : new Date();
  const dates = [11, 18, 25].map(offset => {
    const date = new Date(anchor);
    date.setDate(date.getDate() + offset);
    return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-');
  });
  return dates.map((date, index) => ({
    id: index === 0 ? 'practice-web' : 'practice-web-' + index,
    boardId, date, startsAt: '15:20', endsAt: '16:50', title: 'Веб-разработка',
    titleEn: 'Web development', room: '304',
  }));
}

export function write(db: Database) { localStorage.setItem(key, JSON.stringify(db)); }
