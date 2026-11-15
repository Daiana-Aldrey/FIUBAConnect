import type { ReactNode } from 'react';
import './page-heading.css';

interface PageHeadingProps {
  title: ReactNode;
  eyebrow?: ReactNode;
  description?: ReactNode;
  id?: string;
}

export default function PageHeading({ title, eyebrow, description, id }: PageHeadingProps) {
  return <div className="page-heading">
    {eyebrow && <p className="page-heading__eyebrow">{eyebrow}</p>}
    <h1 id={id} className="page-heading__title">{title}</h1>
    {description && <div className="page-heading__description">{description}</div>}
  </div>;
}
