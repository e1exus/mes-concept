import styles from './ui.module.css';

export function Feedback({ text, error = false }: { text: string; error?: boolean }) {
  return <div className={error ? styles.error : styles.feedback} role={error ? 'alert' : 'status'}>{text}</div>;
}
