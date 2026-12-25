import { useCallback, useEffect, useState, type SubmitEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { TextInput } from '@mantine/core';
import { ArrowLeft, Copy, UserPlus } from 'lucide-react';
import { boardKeys, boardsApi, membersQuery, watchBoard, workspaceQuery } from '../../../entities/board';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { errorText, formatDate, useLocale } from '../../../shared/locale';
import { Feedback, ListState, Press } from '../../../shared/ui';
import layout from '../../../shared/ui/page.module.css';
import css from './members-page.module.css';

export function MembersPage() {
  const id = useParams().board ?? '';
  const { t, lang } = useLocale();
  const mine = useQuery(workspaceQuery);
  const resource = useQuery(membersQuery(id));
  const queryClient = useQueryClient();
  const refresh = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: boardKeys.board(id) });
  }, [id, queryClient]);
  useEffect(() => watchBoard(id, refresh, () => {}), [id, refresh]);
  const admin = mine.data?.boards.some(board => board.id === id && board.role === 'admin');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [inviteLink, setInviteLink] = useState('');
  const [busy, setBusy] = useState(false);
  async function invite(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    setError(''); setNotice(''); setBusy(true);
    try {
      await boardsApi.invite(id, String(new FormData(form).get('email')));
      form.reset();
      setNotice(t('the_invitation_will_appear_in_the_member_s_account'));
      refresh();
    } catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  async function copy(inviteId: string) {
    const url = new URL('/boards?invite=' + inviteId, location.origin).href;
    if (!navigator.clipboard) {
      setInviteLink(url);
      return;
    }
    try {
      await navigator.clipboard.writeText(url);
      setNotice(t('link_copied'));
    } catch { setInviteLink(url); }
  }
  const invitations = resource.data?.invitations ?? [];
  return <section className={layout.page}>
    <Link to={'/boards/' + id}><ArrowLeft size={16} /> {t('back_to_deadlines')}</Link>
    <h1>{t('members')}</h1>
    <ListState loading={resource.isPending} error={resource.error} retry={refresh} empty={!resource.data?.people.length}>
      <table className={css.table}>
        <thead><tr><th scope="col">{t('member')}</th><th scope="col">{t('role')}</th></tr></thead>
        <tbody>{resource.data?.people.map(person => <tr key={person.id}><td>{person.name}<small>{person.email}</small></td>
          <td>{person.role === 'admin' ? t('admin') : t('member')}</td></tr>)}</tbody>
      </table>
    </ListState>
    {admin && <section>
      <h2>{t('invitations')}</h2>
      <form className={layout.form} onSubmit={invite}>
        <fieldset><legend>{t('new_member')}</legend>
          <TextInput label={t('member_email')} name="email" type="email" required maxLength={120} />
        </fieldset>
        <Press type="submit" leftSection={<UserPlus size={16} />} disabled={busy}>{t('invite')}</Press>
      </form>
      <Feedback text={error} error /><Feedback text={notice} />
      {inviteLink && <TextInput label={t('invitation_link')} value={inviteLink} readOnly />}
      <ListState loading={resource.isPending} error={resource.error} retry={refresh} empty={!invitations.length}>
        <ul className={css.tiles}>{invitations.map(item => <li key={item.id}>
          <span>{item.email}<small>{item.acceptedAt ? t('accepted') : <time dateTime={item.expiresAt}>{formatDate(item.expiresAt, lang)}</time>}</small></span>
          {!item.acceptedAt && <Press aria-label={t('copy_invitation')} onClick={() => void copy(item.id)}><Copy size={16} /></Press>}
        </li>)}</ul>
      </ListState>
    </section>}
  </section>;
}
