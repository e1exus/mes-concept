import { useCallback, useEffect, useState } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { Button, TextInput } from '@mantine/core';
import { ArrowLeft, ArrowRight, CalendarDays, Columns3, FolderOpen, List, Plus, Search, Users } from 'lucide-react';
import { boardKeys, plannerQuery, watchBoard, workspaceQuery } from '../../../entities/board';
import { DeadlineDrawer, DeadlineForm, DetailContent, SubmissionQueue } from '../../../features/deadlines';
import { deadlinesApi, queueApi } from '../../../entities/deadline';
import type { Lane } from '../../../entities/model';
import { useSession } from '../../../features/auth';
import { Calendar, Kanban, DeadlineCard, PetPanel } from '../../../widgets/board';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { formatDate, taskCount, useLocale } from '../../../shared/locale';
import { Feedback, ListState, Press } from '../../../shared/ui';
import css from './board-page.module.css';

export function BoardPage() {
  const id = useParams().board ?? '';
  return <Board key={id} id={id} />;
}

function Board({ id }: { id: string }) {
  const { t, lang } = useLocale();
  const { user } = useSession();
  const location = useLocation();
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const status = params.get('status') ?? 'all';
  const page = params.get('page') ?? '1';
  const detail = params.get('task') ?? '';
  const rawView = params.get('view');
  const view = rawView === 'kanban' || rawView === 'calendar' ? rawView : 'list';
  const month = params.get('month') ?? '';
  const day = params.get('day') ?? '';
  const creating = detail === 'new';
  const [search, setSearch] = useState(q);
  const [editingSearch, setEditingSearch] = useState(false);
  const [online, setOnline] = useState(false);
  const [liveUpdate, setLiveUpdate] = useState(0);
  const [notice, setNotice] = useState(location.state?.created ? t('board_created') : '');
  const workspace = useQuery(workspaceQuery);
  const board = workspace.data?.boards.find(item => item.id === id);
  const admin = board?.role === 'admin';
  const queryClient = useQueryClient();
  const list = useQuery({
    queryKey: [...boardKeys.board(id), 'deadlines', { q, status, page }],
    queryFn: ({ signal }) => deadlinesApi.list(id, new URLSearchParams({ q, status, page }), signal),
    placeholderData: previous => previous,
  });
  const planner = useQuery(plannerQuery(id));
  const selected = useQuery({
    queryKey: [...boardKeys.board(id), 'deadline', detail],
    queryFn: ({ signal }) => deadlinesApi.detail(id, detail, signal),
    enabled: Boolean(detail) && !creating,
  });
  const practiceId = selected.data?.practiceId;
  const queue = useQuery({
    queryKey: [...boardKeys.board(id), 'queue', detail],
    queryFn: ({ signal }) => queueApi.read(id, detail, signal),
    enabled: Boolean(practiceId),
  });
  const { refetch: refresh } = list;
  const { refetch: refreshPlanner } = planner;
  const { refetch: refreshQueue } = queue;
  const { refetch: refreshDetail } = selected;
  const refreshBoard = useCallback(() => queryClient.invalidateQueries({ queryKey: boardKeys.board(id) }), [id, queryClient]);
  const progress = useMutation({
    mutationFn: ({ taskId, lane }: { taskId: string; lane: Lane }) => deadlinesApi.progress(id, taskId, { lane }),
    onSuccess: refreshBoard,
    scope: { id: 'board-progress:' + id },
  });

  useEffect(() => watchBoard(id, changed => {
    refreshBoard();
    if (changed) setLiveUpdate(value => value + 1);
  }, setOnline), [id, refreshBoard]);
  useEffect(() => { setSearch(q); setEditingSearch(false); }, [q, location.key]);
  useEffect(() => {
    if (!editingSearch) return;
    if (search.trim() === q) return;
    const timer = window.setTimeout(() => {
      setParams(current => {
        if (search.trim()) current.set('q', search.trim()); else current.delete('q');
        current.delete('page');
        return current;
      });
    }, 350);
    return () => clearTimeout(timer);
  }, [search, q, editingSearch, setParams]);

  function update(key: string, value: string) {
    setParams(current => {
      if (value) current.set(key, value); else current.delete(key);
      if (key === 'status') current.delete('page');
      return current;
    });
  }
  function taskLink(task: string) {
    const current = new URLSearchParams(params);
    current.set('task', task);
    return '?' + current.toString();
  }
  function feedback(result: 'saved' | 'deleted' | 'created' | 'submitted') {
    setNotice({
      saved: t('changes_saved'),
      deleted: t('deadline_deleted'),
      created: t('deadline_created'),
      submitted: t('task_submitted'),
    }[result]);
    if (result !== 'saved') update('task', '');
    refreshBoard();
  }
  const filters = [
    { id: 'all', label: t('all') },
    { id: 'open', label: t('in_progress') },
    { id: 'done', label: t('submitted_2') },
  ];
  const views = [
    { id: 'list', label: t('list'), icon: List },
    { id: 'kanban', label: t('kanban'), icon: Columns3 },
    { id: 'calendar', label: t('calendar'), icon: CalendarDays },
  ];
  function calendarDate(value: string) {
    setParams(current => {
      current.set('month', value.slice(0, 7));
      if (value.length > 7) current.set('day', value); else current.delete('day');
      return current;
    });
  }
  const today = new Date();
  const summary = list.data?.summary;
  const pet = view !== 'calendar' && <PetPanel summary={summary} items={planner.data?.items ?? []} busy={progress.isPending} onFeed={async taskId => {
    await progress.mutateAsync({ taskId, lane: 'done' });
  }} />;
  return <div className={css.board}>
    <span className="sr-only" role="status">{liveUpdate > 0 && <span key={liveUpdate}>{t('board_data_updated')}</span>}</span>
    <header className={css.boardHeading}>
      <div>
        <div className={css.context}><FolderOpen size={16} /><span>{t('board')}{board && ' / ' + board.name}</span></div>
        <h1>{t('deadlines')}</h1>
        <time dateTime={today.toISOString()}>{formatDate(today.toISOString(), lang, { weekday: 'long', day: 'numeric', month: 'long' })}</time>
      </div>
      {board && <Link className={css.members} to={'/boards/' + id + '/members'}><Users size={18} /> {t('members')}</Link>}
    </header>
    <div className={css.viewBar}>
      <nav className={css.filters} aria-label={t('board_view')}>
        {views.map(({ id, label, icon: Icon }) => {
          const next = new URLSearchParams(params);
          if (id === 'list') next.delete('view'); else next.set('view', id);
          next.delete('task');
          return <Link key={id} to={'?' + next.toString()} aria-current={view === id ? 'page' : undefined}><Icon size={16} />{label}</Link>;
        })}
      </nav>
      {admin && <Button component={Link} to={taskLink('new')} className={css.primary} leftSection={<Plus size={19} />} radius="xl">{t('new_task')}</Button>}
      {board?.role === 'member' && <p className={css.memberNote}>
        {t('the_board_admin_adds_tasks_here')}{' '}
        <Link to="/boards?new=1">{t('create_your_own_board')}</Link>
      </p>}
    </div>
    {view !== 'list' && <Feedback text={notice} />}
    {view === 'kanban' || view === 'calendar' ? <div className={view === 'kanban' ? css.kanbanLayout : undefined}><ListState loading={planner.isPending} error={planner.error} retry={refreshPlanner}>
      {planner.data && (view === 'kanban'
        ? <Kanban items={planner.data.items} taskLink={taskLink} updating={progress.isPending} onMove={async (taskId, lane) => {
          await progress.mutateAsync({ taskId, lane });
        }} />
        : <Calendar data={planner.data} month={month} day={day} onMonth={calendarDate} onDay={calendarDate} taskLink={taskLink} />)}
    </ListState>{pet}</div> : <div className={css.grid}>
      <section className={css.listPanel}>
        <div className={css.listHead}>
          <div><h2>{t('assignments')}</h2><span>{taskCount(summary?.total ?? 0, lang)}</span></div>
        </div>
        <div className={css.tools}>
          <label className="sr-only" htmlFor="task-search">{t('search_tasks')}</label>
          <TextInput className={css.search} id="task-search"  type="search" value={search} onChange={event => {
            setSearch(event.currentTarget.value); setEditingSearch(true);
          }} placeholder={t('find_a_task')} leftSection={<Search size={17} />} />
          <div className={css.filters} aria-label={t('task_status')}>
            {filters.map(filter => <button key={filter.id} type="button" aria-pressed={status === filter.id} onClick={() => update('status', filter.id === 'all' ? '' : filter.id)}>{filter.label}</button>)}
          </div>
        </div>
        <Feedback text={notice} />
        <ListState loading={list.isPending || list.isPlaceholderData} error={list.error} retry={refresh} empty={!list.data?.items.length}>
          <ul className={css.tasks} aria-busy={list.isFetching}>
            {list.data?.items.map(item => <DeadlineCard key={item.id} item={item} to={taskLink(item.id)} dragMode={!progress.isPending && !item.practiceId && !item.progress?.closedAt ? 'feed' : undefined} />)}
          </ul>
        </ListState>
        {list.data && !list.isPlaceholderData && <nav className={css.pagination} aria-label={t('deadline_pages')}>
          <Press aria-label={t('previous_page')} disabled={list.data.page <= 1} onClick={() => update('page', String(list.data!.page - 1))}><ArrowLeft size={17} /></Press>
          <span>{list.data.page} / {list.data.pages}</span>
          <Press aria-label={t('next_page')} disabled={list.data.page >= list.data.pages} onClick={() => update('page', String(list.data!.page + 1))}><ArrowRight size={17} /></Press>
        </nav>}
      </section>
      {pet}
    </div>}
    <footer className={css.boardFooter}>
      <span className={online ? css.online : css.offline} role="status">{online ? t('board_is_live') : t('connecting_to_the_board')}</span>
      {board && <span>{board.name} / {t('group_board')}</span>}
    </footer>
    <DeadlineDrawer opened={Boolean(detail) && (!creating || Boolean(admin))} creating={creating} onClose={() => update('task', '')}>
      {creating ? <DeadlineForm board={id} practices={planner.data?.practices || []} onSaved={() => feedback('created')} /> :
        <ListState loading={selected.isPending} error={selected.error} retry={refreshDetail}>
          {selected.data && <DetailContent key={selected.data.id} item={selected.data} board={id} admin={Boolean(admin)} practices={planner.data?.practices || []} onChange={refreshBoard} onNotice={feedback}>
            {practiceId && <SubmissionQueue view={queue.data} loading={queue.isPending} error={queue.error} retry={refreshQueue} board={id}
              deadline={detail} userId={user?.id} admin={Boolean(admin)} submitted={Boolean(selected.data.progress?.closedAt)} onChange={refreshBoard} />}
          </DetailContent>}
        </ListState>}
    </DeadlineDrawer>
  </div>;
}
