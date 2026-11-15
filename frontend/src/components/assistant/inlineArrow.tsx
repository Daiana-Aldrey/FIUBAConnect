import { Fragment, type ReactNode } from 'react';
import { HomeIcon } from '../Icons';

export function InlineArrowIcon() {
  return (
    <span className="assistant-inline-arrow" aria-hidden="true">
      <HomeIcon name="arrow-right" size={13} />
    </span>
  );
}

/** Replaces raw `→` arrows in text with the app's standard arrow icon. */
export function renderTextWithArrows(text: string, keyPrefix: string): ReactNode {
  if (!text.includes('→')) return text;
  const parts = text.split('→');
  return parts.map((part, idx) => (
    <Fragment key={`${keyPrefix}-${idx}`}>
      {idx > 0 && <InlineArrowIcon />}
      {part}
    </Fragment>
  ));
}
