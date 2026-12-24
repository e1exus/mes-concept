import { useState, type SubmitEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { PasswordInput, TextInput } from '@mantine/core';
import { ArrowRight, Github } from 'lucide-react';
import { authenticate, useSession } from '../../../features/auth';
import { errorText, useLocale } from '../../../shared/locale';
import { Feedback, Press } from '../../../shared/ui';
import layout from '../../../shared/ui/page.module.css';
import css from './auth-page.module.css';

export function AuthPage({ register = false }: { register?: boolean }) {
  const { t } = useLocale();
  const { signIn } = useSession();
  const navigate = useNavigate();
  const location = useLocation();
  const from = location.state?.from || '/';
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  async function submit(mode: string, input?: FormData) {
    setBusy(true);
    setError('');
    try {
      signIn(await authenticate(mode, input ? Object.fromEntries(input) : {}));
      navigate(from, { replace: true });
    } catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  function onSubmit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    void submit(register ? 'register' : 'login', new FormData(event.currentTarget));
  }
  return <section className={css.auth}>
    <div className={css.authArtwork}><img src="/zaglotus.webp" alt={t('ceramic_zaglotus')} /></div>
    <div className={css.authContent}>
      <h1>{register ? t('create_an_account') : t('sign_in_2')}</h1>
      <form className={layout.form} onSubmit={onSubmit}>
        <fieldset><legend>{register ? t('your_account') : t('sign_in_by_email')}</legend>
          {register && <TextInput name="name" label={t('name_2')} autoComplete="name" minLength={2} maxLength={70} required />}
          <TextInput name="email" label={t('email')} type="email" autoComplete="email" maxLength={120} required />
          <PasswordInput name="password" label={t('password')} visibilityToggleButtonProps={{ 'aria-label': t('show_or_hide_password') }} autoComplete={register ? 'new-password' : 'current-password'} minLength={8} maxLength={120} required />
        </fieldset>
        <Feedback text={error} error />
        <Press type="submit" disabled={busy} rightSection={<ArrowRight size={17} />}>{register ? t('create_account') : t('sign_in')}</Press>
      </form>
      <div className={css.providers}>
        <Press onClick={() => void submit('providers/google')} disabled={busy} leftSection={<b aria-hidden="true">G</b>}>Google</Press>
        <Press onClick={() => void submit('providers/github')} disabled={busy} leftSection={<Github size={16} />}>GitHub</Press>
      </div>
      <Link state={{ from }} to={register ? '/login' : '/register'}>{register ? t('go_to_sign_in') : t('create_an_account_2')}</Link>
    </div>
  </section>;
}
