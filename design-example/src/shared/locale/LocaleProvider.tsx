import { useEffect, type ReactNode } from 'react';
import { I18nextProvider, useTranslation } from 'react-i18next';
import { i18n } from './i18n';

function DocumentLocale() {
  const { lang, t } = useLocale();
  const title = t('zaglotus');
  useEffect(() => {
    document.documentElement.lang = lang;
    document.title = title;
    localStorage.setItem('zaglotus-lang', lang);
  }, [lang, title]);
  return null;
}

export function LocaleProvider({ children }: { children: ReactNode }) {
  return <I18nextProvider i18n={i18n}><DocumentLocale />{children}</I18nextProvider>;
}

export function useLocale() {
  const { t, i18n } = useTranslation();
  const lang = i18n.resolvedLanguage === 'en' ? 'en' : 'ru';
  return { lang, t, toggle: () => { void i18n.changeLanguage(lang === 'ru' ? 'en' : 'ru'); } };
}
