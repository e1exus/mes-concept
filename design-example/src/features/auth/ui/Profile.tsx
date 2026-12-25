import { useState, type SubmitEvent } from 'react';
import { FileInput, Popover, TextInput } from '@mantine/core';
import { ChevronDown, CircleUserRound, ImagePlus, LogOut, Pencil, X } from 'lucide-react';
import type { User } from '../../../entities/model';
import { errorText, useLocale } from '../../../shared/locale';
import { Feedback, Press } from '../../../shared/ui';
import { useSession } from '../model/session';
import css from './profile.module.css';

function Avatar({ src }: { src?: string }) {
  return src ? <img src={src} alt="" /> : <CircleUserRound aria-hidden="true" />;
}
function readAvatar(file: File) {
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = reject;
    reader.readAsDataURL(file);
  });
}

export function Profile({ user }: { user: User }) {
  const { t } = useLocale();
  const { signOut, updateProfile } = useSession();
  const [opened, setOpened] = useState(false);
  const [editing, setEditing] = useState(false);
  const [avatar, setAvatar] = useState(user.avatar ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  async function upload(file: File | null) {
    setError('');
    if (!file) return;
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) || file.size > 500_000) {
      setError(t('choose_a_png_jpeg_or_webp_under_500_kb'));
      return;
    }
    setBusy(true);
    try { setAvatar(await readAvatar(file)); }
    catch { setError(t('could_not_open_the_image')); }
    finally { setBusy(false); }
  }
  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const name = String(new FormData(event.currentTarget).get('name'));
    setBusy(true); setError('');
    try {
      await updateProfile(name, avatar);
      setEditing(false);
      setNotice(t('profile_saved'));
    } catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  function edit() { setAvatar(user.avatar ?? ''); setEditing(true); setNotice(''); setError(''); }
  return <Popover opened={opened} onChange={setOpened} position="bottom-end" offset={12} trapFocus>
    <Popover.Target>
      <button type="button" className={css.trigger} aria-expanded={opened} aria-label={t('open_profile') + ': ' + user.name} onClick={() => setOpened(value => !value)}>
        <span className={css.smallAvatar}><Avatar src={user.avatar} /></span><span className={css.triggerName}>{user.name}</span><ChevronDown size={16} aria-hidden="true" />
      </button>
    </Popover.Target>
    <Popover.Dropdown className={css.dropdown}>
      <section className={css.card} aria-labelledby="profile-title">
        <div className={css.portrait}><Avatar src={editing ? avatar : user.avatar} /></div>
        <div className={css.identity}>
          <h2 id="profile-title">{user.name}</h2><p>{user.email}</p>
        </div>
        {editing ? <form className={css.form} onSubmit={save}>
          <fieldset><legend>{t('profile_settings')}</legend>
            <TextInput name="name" label={t('name_2')} defaultValue={user.name} minLength={2} maxLength={70} required autoComplete="name" />
            <FileInput label={t('avatar')} placeholder={t('png_jpeg_or_webp')} accept="image/png,image/jpeg,image/webp" leftSection={<ImagePlus size={16} />} onChange={file => void upload(file)} />
          </fieldset>
          {avatar && <Press leftSection={<X size={15} />} onClick={() => setAvatar('')}>{t('remove_avatar')}</Press>}
          <div className={css.actions}>
            <Press onClick={() => { setEditing(false); setError(''); }}>{t('cancel')}</Press>
            <Press type="submit" disabled={busy}>{t('save')}</Press>
          </div>
        </form> : <div className={css.actionBar}>
          <Press leftSection={<Pencil size={15} />} onClick={edit}>{t('edit')}</Press>
          <Press leftSection={<LogOut size={15} />} disabled={busy} onClick={() => {
            setError(''); setBusy(true);
            void signOut().catch(reason => setError(errorText(reason, t))).finally(() => setBusy(false));
          }}>{t('sign_out')}</Press>
        </div>}
        <Feedback text={error} error /><Feedback text={notice} />
      </section>
    </Popover.Dropdown>
  </Popover>;
}
