import { Button, type ButtonProps } from '@mantine/core';
import type { ComponentPropsWithoutRef } from 'react';
import styles from './ui.module.css';

export function Press({ className, ...props }: ButtonProps & ComponentPropsWithoutRef<'button'>) {
  return <Button className={[styles.press, className].filter(Boolean).join(' ')} radius="xl" {...props} />;
}
