import type { ButtonHTMLAttributes } from 'react';
import './publish-action.css';

export default function PublishAction({ children, ...props }: ButtonHTMLAttributes<HTMLButtonElement>) {
  return <button {...props} type="button" className="publish-action"><span aria-hidden="true">＋</span>{children}</button>;
}
