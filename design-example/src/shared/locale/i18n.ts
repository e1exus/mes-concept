import { createInstance } from 'i18next';
import ru from './ru.json';
import en from './en.json';

export const i18n = createInstance();
void i18n.init({
  lng: localStorage.getItem('zaglotus-lang') === 'en' ? 'en' : 'ru',
  fallbackLng: 'ru',
  supportedLngs: ['ru', 'en'],
  resources: { ru: { translation: ru }, en: { translation: en } },
  initAsync: false,
  interpolation: { escapeValue: false },
});
