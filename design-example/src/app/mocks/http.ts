import { http, HttpResponse, type HttpResponseResolver } from 'msw';
import type { Deadline, DeadlineItem, Draft, Kind, Lane, Progress, StepDraft, User } from '../../entities/model';
import { assessDeadline } from './assessDeadline';
import { day, now, practices, uid, type Database as DB } from './store';

type Access = 'public' | 'user' | 'member' | 'admin';
class Fault { constructor(public status: number, public code: string) {} }
function invalid(): never { throw new Fault(400, 'invalid'); }
function missing(): never { throw new Fault(404, 'missing'); }
function duplicate(): never { throw new Fault(400, 'duplicate'); }
function requireAccess(userId: string | undefined, db: DB, boardId: string, access: Access) {
  if (access === 'public') return;
  if (!userId) throw new Fault(401, 'unauthorized');
  if (access === 'user') return;
  if (!db.boards.some(board => board.id === boardId)) missing();
  const member = db.members.find(item => item.boardId === boardId && item.userId === userId);
  if (!member || (access === 'admin' && member.role !== 'admin')) throw new Fault(403, 'forbidden');
}

export function authorizeSubscription(db: DB, boardId: string, value: string) {
  const message: { type?: string; token?: string } = JSON.parse(value);
  const userId = message.token && Object.hasOwn(db.sessions, message.token) ? db.sessions[message.token] : undefined;
  if (message.type !== 'subscribe' || !userId) throw new Fault(401, 'unauthorized');
  requireAccess(userId, db, boardId, 'member');
  return userId;
}

interface Options {
  origin?: string;
  read: () => DB;
  write: (db: DB) => void;
  broadcast: (boardId: string, userId?: string) => void;
  transact?: <T>(run: () => T) => Promise<T>;
}

export function createHttpHandlers({ origin = '', read, write, broadcast, transact }: Options) {
  type Context = { db: DB; userId: string; boardId: string; id: string; body: Record<string, unknown>; url: URL };
  function endpoint(access: Access, run: (context: Context) => object): HttpResponseResolver {
    return async ({ request, params }) => {
      try {
        const body = request.method === 'GET' || request.method === 'DELETE' ? {} : await request.json().catch(invalid);
        if (!body || typeof body !== 'object' || Array.isArray(body)) invalid();
        function execute() {
          const db = read();
          const token = request.headers.get('authorization')?.replace(/^Bearer /, '') || '';
        const userId = Object.hasOwn(db.sessions, token) ? db.sessions[token] : undefined;
          const boardId = String(params.board || '');
          requireAccess(userId, db, boardId, access);
          return HttpResponse.json(run({ db, userId: userId ?? '', boardId, id: String(params.id || ''), body: body as Record<string, unknown>, url: new URL(request.url) }));
        }
        return request.method === 'GET' || !transact ? execute() : await transact(execute);
      } catch (error) {
        if (!(error instanceof Fault)) throw error;
        return HttpResponse.json({ code: error.code }, { status: error.status });
      }
    };
  }
  function string(value: unknown, min: number, max: number) {
    if (typeof value !== 'string' || value.trim().length < min || value.trim().length > max) return invalid();
    return value.trim();
  }
  function email(value: unknown) {
    const address = string(value, 3, 120).toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address)) invalid();
    return address;
  }
  function date(value: unknown) {
    const result = string(value, 10, 10);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(result) || !Number.isFinite(Date.parse(result)) || new Date(result).toISOString().slice(0, 10) !== result) invalid();
    return result;
  }
  function publicUser({ id, name, email, avatar }: User): User { return { id, name, email, avatar }; }
  function startSession(db: DB, user: User) {
    const token = uid();
    db.sessions[token] = user.id;
    write(db);
    return { token, user: publicUser(user) };
  }
  function getDeadline({ db, boardId, id }: Context) {
    return db.deadlines.find(item => item.id === id && item.boardId === boardId) ?? missing();
  }
  function view(db: DB, userId: string, item: Deadline): DeadlineItem {
    const progress = db.progress.find(row => row.deadlineId === item.id && row.userId === userId);
    const assessed = item.assessment ? item : { ...item, ...assessDeadline(item) };
    return { ...assessed, progress, steps: db.steps.filter(step => step.progressId === progress?.id) };
  }
  function draft(body: Record<string, unknown>): Draft {
    const kind = body.kind as Kind;
    if (kind !== undefined && !['code', 'study', 'design'].includes(kind)) invalid();
    return { kind, title: string(body.title, 3, 80), description: string(body.description, 5, 2000), dueAt: date(body.dueAt), practiceId: body.practiceId ? string(body.practiceId, 1, 80) : undefined };
  }

  function validatePractice(db: DB, boardId: string, value: Draft) {
    if (value.practiceId && !practices(db, boardId).some(item => item.id === value.practiceId && item.date === value.dueAt)) invalid();
  }
  function markSubmitted(db: DB, item: Deadline, userId: string, progress: Progress, done: boolean) {
    progress.closedAt = done ? progress.closedAt || now() : undefined;
    progress.lane = done ? 'done' : 'todo';
    const pet = db.pets.find(row => row.userId === userId) ?? missing();
    if (done && !db.feedings.some(row => row.progressId === progress.id)) {
      db.feedings.push({ id: uid(), petId: pet.id, progressId: progress.id, createdAt: now(), foodUrl: item.assessment ? item.foodUrl : assessDeadline(item).foodUrl });
    }
  }
  function queueView(db: DB, item: Deadline) {
    const practice = practices(db, item.boardId).find(row => row.id === item.practiceId) ?? missing();
    const entries = db.queue.filter(row => row.deadlineId === item.id)
      .map(row => ({ ...row, name: db.users.find(u => u.id === row.userId)?.name ?? '' }));
    return { practice, entries };
  }

  const boards = origin + '/api/boards';
  const board = boards + '/:board';
  const deadlines = board + '/deadlines';
  const deadline = deadlines + '/:id';
  return [
    http.get(origin + '/api/session', endpoint('user', ({ db, userId }) => publicUser(db.users.find(u => u.id === userId) ?? missing()))),
    http.patch(origin + '/api/session', endpoint('user', ({ db, userId, body }) => {
      const user = db.users.find(entry => entry.id === userId) ?? missing();
      const avatar = body.avatar ?? '';
      if (typeof avatar !== 'string' || (avatar && (avatar.length > 700_000 || !/^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(avatar)))) invalid();
      user.name = string(body.name, 2, 70);
      user.avatar = avatar || undefined;
      write(db);
      db.members.filter(member => member.userId === userId).forEach(member => broadcast(member.boardId));
      return publicUser(user);
    })),
    http.post(origin + '/api/auth/login', endpoint('public', ({ db, body }) => {
      const address = email(body.email);
      const user = db.users.find(u => u.email === address && u.password && u.password === body.password);
      if (!user) throw new Fault(401, 'credentials');
      return startSession(db, user);
    })),
    http.post(origin + '/api/auth/register', endpoint('public', ({ db, body }) => {
      const address = email(body.email);
      if (db.users.some(u => u.email === address)) duplicate();
      const user = { id: uid(), name: string(body.name, 2, 70), email: address, password: string(body.password, 8, 120) };
      db.users.push(user);
      db.pets.push({ id: uid(), userId: user.id, name: 'Заглотус' });
      return startSession(db, user);
    })),
    http.post(origin + '/api/auth/providers/:id', endpoint('public', ({ db, id }) => {
      if (id !== 'google' && id !== 'github') missing();
      return startSession(db, db.users.find(u => u.id === (id === 'google' ? 'demo' : 'anya')) ?? missing());
    })),
    http.post(origin + '/api/auth/logout', endpoint('user', ({ db, userId, body }) => {
      const token = String(body.token);
      if (db.sessions[token] === userId && token !== 'demo-session') delete db.sessions[token];
      write(db);
      return { ok: true };
    })),
    http.get(boards, endpoint('user', ({ db, userId }) => ({
      boards: db.members.filter(m => m.userId === userId).map(m => ({ ...db.boards.find(b => b.id === m.boardId)!, role: m.role })),
      invitations: db.invitations.filter(i => !i.acceptedAt && i.expiresAt > now() && i.email === db.users.find(u => u.id === userId)?.email)
        .map(i => ({ ...i, boardName: db.boards.find(b => b.id === i.boardId)?.name })),
    }))),
    http.post(boards, endpoint('user', ({ db, userId, body }) => {
      const groupCode = body.groupCode ? string(body.groupCode, 2, 16).toUpperCase() : undefined;
      if (groupCode && !/^[A-ZА-ЯЁ0-9]+$/.test(groupCode)) invalid();
      const newBoard = { id: uid(), name: string(body.name, 2, 60), groupCode, createdAt: now() };
      db.boards.push(newBoard);
      db.members.push({ id: uid(), boardId: newBoard.id, userId, role: 'admin' });
      write(db);
      return { ...newBoard, role: 'admin' };
    })),
    http.get(board + '/members', endpoint('member', ({ db, boardId, userId }) => ({
      people: db.members.filter(m => m.boardId === boardId).map(m => ({ ...publicUser(db.users.find(u => u.id === m.userId)!), role: m.role })),
      invitations: db.members.some(m => m.boardId === boardId && m.userId === userId && m.role === 'admin') ? db.invitations.filter(i => i.boardId === boardId) : [],
    }))),
    http.post(board + '/invitations', endpoint('admin', ({ db, boardId, userId, body }) => {
      const address = email(body.email);
      if (db.invitations.some(i => i.boardId === boardId && i.email === address && !i.acceptedAt && i.expiresAt > now())) duplicate();
      if (db.members.some(m => m.boardId === boardId && db.users.find(u => u.id === m.userId)?.email === address)) duplicate();
      const item = { id: uid(), boardId, authorId: userId, email: address, createdAt: now(), expiresAt: day(7) + 'T23:59:59Z' };
      db.invitations.push(item);
      write(db);
      broadcast(boardId);
      return item;
    })),
    http.post(origin + '/api/invitations/:id/accept', endpoint('user', ({ db, id, userId }) => {
      const item = db.invitations.find(i => i.id === id && !i.acceptedAt) ?? missing();
      if (item.email !== db.users.find(u => u.id === userId)?.email) throw new Fault(403, 'forbidden');
      if (item.expiresAt < now()) throw new Fault(400, 'expired');
      item.acceptedAt = now();
      db.members.push({ id: uid(), boardId: item.boardId, userId, role: 'member' });
      write(db);
      broadcast(item.boardId);
      return { ...db.boards.find(b => b.id === item.boardId), role: 'member' };
    })),
    http.get(board + '/planner', endpoint('member', ({ db, boardId, userId }) => ({
      items: db.deadlines.filter(row => row.boardId === boardId).map(row => view(db, userId, row)),
      practices: practices(db, boardId),
    }))),
    http.get(deadlines, endpoint('member', ({ db, boardId, userId, url }) => {
      const query = url.searchParams.get('q')?.trim().toLowerCase() || '';
      const status = url.searchParams.get('status') || 'all';
      const page = Number(url.searchParams.get('page') || '1');
      const all = db.deadlines.filter(row => row.boardId === boardId).map(row => view(db, userId, row));
      const visible = all.filter(item => {
        const matches = [item.title, item.description, item.translation?.title, item.translation?.description].some(text => text?.toLowerCase().includes(query));
        return matches && (status === 'all' || (status === 'done' ? item.progress?.closedAt : !item.progress?.closedAt));
      }).sort((a, b) => Number(Boolean(a.progress?.closedAt)) - Number(Boolean(b.progress?.closedAt)) || a.dueAt.localeCompare(b.dueAt));
      const pageSize = 4;
      const pages = Math.max(1, Math.ceil(visible.length / pageSize));
      const current = Number.isSafeInteger(page) ? Math.min(pages, Math.max(1, page)) : 1;
      const pet = db.pets.find(item => item.userId === userId) ?? missing();
      const feedings = db.feedings.filter(item => item.petId === pet.id);
      return {
        items: visible.slice((current - 1) * pageSize, current * pageSize), pages, page: current,
        summary: { total: all.length, done: all.filter(item => item.progress?.closedAt).length,
          pet, feedings: feedings.length, recent: feedings.slice(-7) },
      };
    })),
    http.post(deadlines, endpoint('admin', ({ db, body, boardId, userId }) => {
      const input = draft(body);
      validatePractice(db, boardId, input);
      const item = { ...input, ...assessDeadline(input), id: uid(), boardId, authorId: userId, createdAt: now() };
      db.deadlines.push(item);
      write(db);
      broadcast(boardId);
      return view(db, userId, item);
    })),
    http.get(deadline, endpoint('member', ctx => view(ctx.db, ctx.userId, getDeadline(ctx)))),
    http.patch(deadline, endpoint('admin', ctx => {
      const item = getDeadline(ctx);
      const patch = draft(ctx.body);
      if (patch.title !== item.title || patch.description !== item.description) delete item.translation;
      validatePractice(ctx.db, ctx.boardId, patch);
      if (item.practiceId !== patch.practiceId) {
        if (ctx.db.queue.some(row => row.deadlineId === item.id)) throw new Fault(400, 'queueExists');
        ctx.db.queue = ctx.db.queue.filter(row => row.deadlineId !== item.id);
      }
      Object.assign(item, patch, assessDeadline({ ...patch, kind: patch.kind ?? item.kind }));
      write(ctx.db);
      broadcast(ctx.boardId);
      return view(ctx.db, ctx.userId, item);
    })),
    http.delete(deadline, endpoint('admin', ctx => {
      const item = getDeadline(ctx);
      const { db } = ctx;
      const progressIds = new Set(db.progress.filter(row => row.deadlineId === item.id).map(row => row.id));
      db.deadlines = db.deadlines.filter(row => row.id !== item.id);
      db.queue = db.queue.filter(row => row.deadlineId !== item.id);
      db.progress = db.progress.filter(row => !progressIds.has(row.id));
      db.steps = db.steps.filter(row => !progressIds.has(row.progressId));
      db.feedings = db.feedings.filter(row => !progressIds.has(row.progressId));
      write(db);
      broadcast(ctx.boardId);
      return { ok: true };
    })),
    http.get(deadline + '/queue', endpoint('member', ctx => queueView(ctx.db, getDeadline(ctx)))),
    http.post(deadline + '/queue', endpoint('member', ctx => {
      const item = getDeadline(ctx);
      const { db, body, userId } = ctx;
      const queue = queueView(db, item);
      const entry = queue.entries.find(row => row.userId === userId);
      if (body.action === 'join') {
        if (entry || db.progress.some(row => row.deadlineId === item.id && row.userId === userId && row.closedAt)) duplicate();
        db.queue.push({ id: uid(), deadlineId: item.id, userId, joinedAt: now() });
      } else if (body.action === 'leave') {
        if (!entry || entry.servedAt) invalid();
        db.queue = db.queue.filter(row => row.id !== entry?.id);
      } else if (body.action === 'serve') {
        requireAccess(userId, db, ctx.boardId, 'admin');
        const next = queue.entries.find(row => !row.servedAt);
        if (!next || next.id !== body.entryId) throw new Fault(400, 'queueChanged');
        const pending = db.queue.find(row => row.id === next?.id) ?? missing();
        pending.servedAt = now();
        const progress: Progress = db.progress.find(row => row.deadlineId === item.id && row.userId === pending.userId)
          ?? { id: uid(), deadlineId: item.id, userId: pending.userId };
        markSubmitted(db, item, pending.userId, progress, true);
        if (!db.progress.includes(progress)) db.progress.push(progress);
      } else invalid();
      write(db);
      broadcast(ctx.boardId);
      return queueView(db, item);
    })),
    http.put(deadline + '/progress', endpoint('member', ctx => {
      const item = getDeadline(ctx);
      const { db, body, userId, boardId } = ctx;
      const progress: Progress = db.progress.find(row => row.deadlineId === item.id && row.userId === userId)
        ?? { id: uid(), deadlineId: item.id, userId };
      if (body.lane !== undefined && !['todo', 'doing', 'done'].includes(String(body.lane))) invalid();
      if (body.steps === undefined && body.lane === undefined && typeof body.done !== 'boolean') invalid();
      if (body.steps !== undefined) {
        if (!Array.isArray(body.steps) || body.steps.length > 12) return invalid();
        const seen = new Set<string>();
        const steps = body.steps.map((row: StepDraft) => {
          if (!row || typeof row.done !== 'boolean') return invalid();
          const id = string(row.id, 1, 80);
          if (seen.has(id)) invalid();
          seen.add(id);
          return { id, title: string(row.title, 1, 140), plannedAt: date(row.plannedAt), done: row.done, progressId: progress.id };
        });
        db.steps = db.steps.filter(row => row.progressId !== progress.id).concat(steps);
      }
      if (typeof body.done === 'boolean' || body.lane !== undefined) {
        const completed = typeof body.done === 'boolean' ? body.done : body.lane === 'done';
        if (item.practiceId && completed !== Boolean(progress.closedAt)) throw new Fault(400, 'queueRequired');
        markSubmitted(db, item, userId, progress, completed);
        if (!completed && body.lane) progress.lane = body.lane as Lane;
      }
      if (!db.progress.includes(progress)) db.progress.push(progress);
      write(db);
      broadcast(boardId, userId);
      return view(db, userId, item);
    })),
    http.post(deadline + '/plan', endpoint('member', ctx => {
      const item = getDeadline(ctx);
      const days = Number(ctx.body.days);
      if (!Number.isInteger(days) || days < 1 || days > 14) invalid();
      const en = ctx.body.lang === 'en';
      const action = {
        code: en ? 'Build and run the first version' : 'Собрать и запустить первую версию',
        study: en ? 'Work through the material and solve examples' : 'Разобрать материал и решить примеры',
        design: en ? 'Sketch the layout and develop one direction' : 'Сделать эскизы и собрать выбранный вариант',
      };
      const title = en ? item.translation?.title ?? item.title : item.title;
      const description = en ? item.translation?.description ?? item.description : item.description;
      const requirements = description.split(/[.!?;\n]/).map(fragment => fragment.trim()).filter(Boolean);
      const titles = [en ? 'Read the requirements: ' + title : 'Разобрать условия: ' + title,
        (requirements[0] || action[item.kind]).slice(0, 140),
        (requirements[1] || (en ? 'Check the work and prepare submission' : 'Проверить работу и подготовить сдачу')).slice(0, 140)];
      const daysAhead = Array.from({ length: days }, (_, offset) => day(offset));
      const onTime = daysAhead.filter(date => date <= item.dueAt);
      const candidates = onTime.length ? onTime : daysAhead;
      const occupied = new Set(practices(ctx.db, ctx.boardId).map(row => row.date));
      const progressIds = new Set(ctx.db.progress.filter(row => row.userId === ctx.userId && row.deadlineId !== item.id && !row.closedAt).map(row => row.id));
      ctx.db.steps.filter(step => progressIds.has(step.progressId) && !step.done).forEach(step => occupied.add(step.plannedAt));
      const free = candidates.filter(date => !occupied.has(date));
      const dates = free.length >= titles.length ? free : candidates;
      return titles.map((title, index) => ({ id: uid(), title, plannedAt: dates[Math.round(index * (dates.length - 1) / (titles.length - 1))], done: false }));
    })),
  ];
}
