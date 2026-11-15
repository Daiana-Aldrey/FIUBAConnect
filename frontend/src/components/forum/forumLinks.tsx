import { Fragment, type ReactNode } from 'react';
import { Link } from 'react-router-dom';

export function commentUrl(postId: number, commentId: number) {
  return `${window.location.origin}/foros/p/${postId}#comentario-${commentId}`;
}

export async function copyToClipboard(text: string) {
  try {
    await navigator.clipboard.writeText(text);
  } catch {
    const field = document.createElement('textarea');
    field.value = text;
    field.style.position = 'fixed';
    field.style.opacity = '0';
    document.body.appendChild(field);
    field.select();
    const copied = document.execCommand('copy');
    field.remove();
    if (!copied) throw new Error('No se pudo copiar');
  }
}

const FORUM_LINK = /(https?:\/\/\S+?\/foros\/p\/\d+(?:#comentario-\d+)?)/g;

export function renderWithForumLinks(text: string): ReactNode {
  return text.split(FORUM_LINK).map((part, index) => {
    if (index % 2 === 1) {
      try {
        const url = new URL(part);
        if (url.origin === window.location.origin) {
          return <Link key={index} to={url.pathname + url.hash} style={{ color: 'inherit', textDecoration: 'underline' }}>{part}</Link>;
        }
      } catch {
        return <Fragment key={index}>{part}</Fragment>;
      }
    }
    return <Fragment key={index}>{part}</Fragment>;
  });
}
