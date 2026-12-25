import '@mantine/core/styles.css';
import './styles/tokens.css';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createRoot } from 'react-dom/client';
import { MantineProvider, createTheme, TextInput, Textarea, FileInput, NativeSelect, PasswordInput, NumberInput, Drawer, Modal } from '@mantine/core';
import { BrowserRouter, Link, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { CalendarRange, Layers3 } from 'lucide-react';
import type { ReactNode } from 'react';
import { AuthPage } from '../pages/auth';
import { BoardPage } from '../pages/board';
import { BoardsPage } from '../pages/boards';
import { MembersPage } from '../pages/members';
import { Profile, SessionProvider, useSession } from '../features/auth';
import { LocaleProvider, useLocale } from '../shared/locale';
import { getToken, mockMode, setToken } from '../shared/api/client';
import { ListState, Press } from '../shared/ui';
import css from './shell.module.css';

const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
const inputStyles = { input: css.input, label: css.label };
const theme = createTheme({
  fontFamily: 'var(--font)',
  primaryColor: 'moss',
  colors: { moss: ['#f3f5e5','#ebefd3','#dce5a9','#c9d780','#b6c761','#a6b550','#8b9b3b','#687728','#4a571d','#303b10'] },
  defaultRadius: 'lg',
  components: {
    TextInput: TextInput.extend({ classNames: inputStyles }),
    FileInput: FileInput.extend({ classNames: inputStyles }),
    Textarea: Textarea.extend({ classNames: inputStyles }),
    NativeSelect: NativeSelect.extend({ classNames: inputStyles }),
    PasswordInput: PasswordInput.extend({ classNames: inputStyles }),
    NumberInput: NumberInput.extend({ classNames: inputStyles }),
    Drawer: Drawer.extend({ classNames: { content: css.overlayPanel, header: css.overlayPanel } }),
    Modal: Modal.extend({ classNames: { content: css.overlayPanel, header: css.overlayPanel } }),
  },
});

function RequireAccount({ children }: { children: ReactNode }) {
  const { user, loading } = useSession();
  const { t } = useLocale();
  const location = useLocation();
  if (loading) return <ListState loading retry={() => {}}>{null}</ListState>;
  if (!user) return <Navigate to="/login" state={{ from: location.pathname + location.search }} replace />;
  return <div aria-label={t('workspace')}>{children}</div>;
}

function Shell() {
  const { lang, t, toggle } = useLocale();
  const { user } = useSession();
  const { pathname } = useLocation();
  const deadlinesActive = pathname === '/' || pathname.startsWith('/boards/');
  return <div className={css.shell}>
    <a className={css.skip} href="#content">{t('skip_to_content')}</a>
    <header className={css.top}>
      <Link to="/" className={css.brand}><span className={css.brandIcon}><img src="/zaglotus.webp" alt="" /></span>{t('zaglotus')}</Link>
      {user && <nav className={css.nav} aria-label={t('main_navigation')}>
        <Link to="/" aria-current={deadlinesActive ? 'page' : undefined}><CalendarRange size={19} /><span>{t('deadlines')}</span></Link>
        <Link to="/boards" aria-current={pathname === '/boards' ? 'page' : undefined}><Layers3 size={19} /><span>{t('boards')}</span></Link>
      </nav>}
      <div className={css.account}>
        <Press aria-label={t('languageSwitch')} onClick={toggle}>{lang === 'ru' ? 'EN' : 'RU'}</Press>
        {user ? <Profile key={user.id} user={user} />
          : <Link to="/login">{t('sign_in')}</Link>}
      </div>
    </header>
    <main id="content" className={css.main}>
      <Routes>
        <Route path="/" element={<RequireAccount><BoardsPage home /></RequireAccount>} />
        <Route path="/boards" element={<RequireAccount><BoardsPage /></RequireAccount>} />
        <Route path="/boards/:board" element={<RequireAccount><BoardPage /></RequireAccount>} />
        <Route path="/boards/:board/members" element={<RequireAccount><MembersPage /></RequireAccount>} />
        <Route path="/login" element={<AuthPage key="login" />} />
        <Route path="/register" element={<AuthPage key="register" register />} />
        <Route path="*" element={<section className={css.notFound}><h1>404 · {t('page_not_found')}</h1><Link to="/">{t('back_to_deadlines')}</Link></section>} />
      </Routes>
    </main>
  </div>;
}

async function start() {
  if (mockMode) {
    await (await import('./mocks/browser')).worker.start({ onUnhandledRequest: 'bypass', serviceWorker: { url: '/mockServiceWorker.js' } });
    if (!sessionStorage.getItem('zaglotus-visited')) {
      if (!getToken()) setToken('demo-session');
      sessionStorage.setItem('zaglotus-visited', 'yes');
    }
  }
  const node = document.getElementById('root');
  if (!node) throw new Error('Missing SPA root');
  createRoot(node).render(<MantineProvider theme={theme} forceColorScheme="light"><LocaleProvider><QueryClientProvider client={queryClient}><SessionProvider><BrowserRouter><Shell /></BrowserRouter></SessionProvider></QueryClientProvider></LocaleProvider></MantineProvider>);
}
void start().catch(error => {
  console.error(error);
  const node = document.getElementById('root');
  if (node) createRoot(node).render(<p role="alert">Не удалось запустить приложение. Обновите страницу. / Could not start the app. Reload the page.</p>);
});
