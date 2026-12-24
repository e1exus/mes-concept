import type { Draft, Kind, TreatAssessment } from '../../entities/model';

const subjects: Array<{ kind: Kind; words: RegExp }> = [
  { kind: 'design', words: /макет|дизайн|палитр|figma|wireframe|layout|prototype|визуал/i },
  { kind: 'code', words: /код[а-я]*|программ|репозитор|разметк|сверста|бекенд|бэкенд|typescript|python|react|javascript|api|веб|сервер|тест|\bcode\b|\bbuild\b/i },
  { kind: 'study', words: /конспект|билет|лекци|подготов|экзамен|семинар|задач|study|lecture|exam/i },
];

export function assessDeadline(input: Pick<Draft, 'title' | 'description' | 'kind'>) {
  const title = input.title.toLowerCase();
  const description = input.description.toLowerCase();
  const kind = subjects.find(subject => subject.words.test(title))?.kind
    ?? subjects.find(subject => subject.words.test(description))?.kind
    ?? input.kind ?? 'study';
  const actions = (description.match(/[.!?;\n]+/g) || []).length;
  const complexWork = /исследов|интеграц|с нуля|разработ|архитектур|реализова|сверста|отлад|алгоритм|implement|integrat|research|algorithm|from scratch/i;
  const shortWork = /отправ|загруз|сдать|проверить|прочитать|upload|submit|send|read/i;
  const score =
    Number(description.length >= 56) +
    Number(description.length >= 220) +
    Number(actions >= 3) +
    Number(complexWork.test(title + ' ' + description)) * 2 -
    Number(description.length < 85 && shortWork.test(title));
  const difficulty = score >= 3 ? 'hard' : score >= 1 ? 'medium' : 'easy';
  const levels = {
    easy: { treat: 'jam-cookie', protein: 2, fat: 4, carbs: 21 },
    medium: { treat: 'macaron', protein: 7, fat: 7, carbs: 23 },
    hard: { treat: 'brownie', protein: 16, fat: 12, carbs: 25 },
  } as const;
  const nutrients = levels[difficulty];
  const assessment: TreatAssessment = {
    difficulty, ...nutrients, calories: 4 * (nutrients.protein + nutrients.carbs) + 9 * nutrients.fat,
  };
  return { kind, assessment, foodUrl: '/treat-' + nutrients.treat + '.webp' };
}
