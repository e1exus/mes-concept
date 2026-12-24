import { useState, type SubmitEvent } from 'react';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { TextInput } from '@mantine/core';
import { ArrowUpRight, Layers3, Plus } from 'lucide-react';
import { boardsApi, workspaceQuery } from '../../../entities/board';
import { useQuery } from '@tanstack/react-query';
import { errorText, formatDate, useLocale } from '../../../shared/locale';
import { Feedback, ListState, Press } from '../../../shared/ui';
import layout from '../../../shared/ui/page.module.css';
import css from './boards-page.module.css';

export function BoardsPage({ home = false }: { home?: boolean }) {
  const { lang, t } = useLocale();
  const resource = useQuery(workspaceQuery);
  const [params] = useSearchParams();
  const [showForm, setShowForm] = useState(params.get('new') === '1');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const navigate = useNavigate();
  const boards = resource.data?.boards ?? [];
  const invites = resource.data?.invitations ?? [];
  if (home && boards.length && !invites.length) return <Navigate to={'/boards/' + boards[0].id} replace />;
  async function create(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(''); setBusy(true);
    try {
      const form = new FormData(event.currentTarget);
      const board = await boardsApi.create(String(form.get('name')), String(form.get('groupCode')));
      await resource.refetch();
      navigate('/boards/' + board.id, { state: { created: true } });
    } catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  async function accept(id: string) {
    setError(''); setBusy(true);
    try {
      await boardsApi.accept(id);
      setNotice(t('you_joined_the_board'));
      resource.refetch();
    } catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  const inviteId = params.get('invite');
  const visibleInvites = inviteId ? invites.filter(invite => invite.id === inviteId) : invites;
  return <section className={layout.page}>
    <div className={layout.heading}><h1>{t('my_boards')}</h1>
      <Press leftSection={<Plus size={18} />} onClick={() => setShowForm(value => !value)}>{t('new_board')}</Press>
    </div>
    <Feedback text={notice} />
    {showForm && <form className={layout.form} onSubmit={create}>
      <fieldset><legend>{t('new_board_2')}</legend>
        <TextInput name="name" label={t('name')} minLength={2} maxLength={60} required />
        <TextInput name="groupCode" label={t('itmo_group')} placeholder="М3308" maxLength={16} pattern="[A-Za-zА-Яа-яЁё0-9]{2,16}" />
      </fieldset>
      <Feedback text={error} error />
      <Press type="submit" disabled={busy}>{t('create')}</Press>
    </form>}
    <ListState loading={resource.isPending} error={resource.error} retry={resource.refetch} empty={!boards.length && !visibleInvites.length && !inviteId}>
      <ul className={css.tiles}>{boards.map(board => <li key={board.id}>
        <Link to={'/boards/' + board.id}><Layers3 size={22} /> <span>{board.name}<small>{board.groupCode && board.groupCode !== board.name && board.groupCode + ' · '}<time dateTime={board.createdAt}>{formatDate(board.createdAt, lang)}</time></small></span><ArrowUpRight size={18} /></Link>
      </li>)}</ul>
      {(visibleInvites.length > 0 || inviteId) && <section>
        <h2>{t('invitations')}</h2>
        {!showForm && <Feedback text={error} error />}
        <ListState loading={false} retry={resource.refetch} empty={!visibleInvites.length}>
          <ul className={css.tiles}>{visibleInvites.map(invite => <li key={invite.id}>
            <span>{invite.boardName}</span>
            <Press onClick={() => void accept(invite.id)} disabled={busy}>{t('join')}</Press>
          </li>)}</ul>
        </ListState>
      </section>}
    </ListState>
  </section>;
}
