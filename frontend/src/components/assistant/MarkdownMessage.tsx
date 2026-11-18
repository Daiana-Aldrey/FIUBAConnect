import { Fragment, memo, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import type { AssistantSource } from '../../types/assistant';
import { InlineArrowIcon } from './inlineArrow';
import { isInternalRoute } from './safeRoute';

/**
 * Renderer Markdown mínimo y seguro: arma elementos React (nunca HTML crudo).
 * Soporta párrafos, encabezados (#..####), listas con - * • y 1., **negrita**,
 * *itálica*, `código` y referencias [n] que enlazan a la fuente citada.
 */

const INLINE = /(`[^`\n]+`|\*\*[^*\n]+?\*\*|__[^_\n]+?__|\*[^*\s][^*\n]*?\*|\[\d{1,2}\]|→)/g;

function renderInline(text: string, sources: AssistantSource[], keyPrefix: string): ReactNode[] {
  return text.split(INLINE).map((part, i) => {
    if (!part) return null;
    const key = `${keyPrefix}-${i}`;
    if (part === '→') {
      return <InlineArrowIcon key={key} />;
    }
    if (part.length > 2 && part.startsWith('`') && part.endsWith('`')) {
      return <code key={key}>{part.slice(1, -1)}</code>;
    }
    if (part.length > 4 && (part.startsWith('**') && part.endsWith('**') || part.startsWith('__') && part.endsWith('__'))) {
      return <strong key={key}>{renderInline(part.slice(2, -2), sources, key)}</strong>;
    }
    if (part.length > 2 && part.startsWith('*') && part.endsWith('*')) {
      return <em key={key}>{renderInline(part.slice(1, -1), sources, key)}</em>;
    }
    const ref = /^\[(\d{1,2})\]$/.exec(part);
    if (ref) {
      const source = sources[Number(ref[1]) - 1];
      if (source && isInternalRoute(source.route)) {
        return (
          <Link key={key} to={source.route} className="assistant-ref" title={source.title}
            aria-label={`Fuente ${ref[1]}: ${source.title}`}>
            [{ref[1]}]
          </Link>
        );
      }
      return <span key={key} className="assistant-ref assistant-ref--static">[{ref[1]}]</span>;
    }
    return <Fragment key={key}>{part}</Fragment>;
  });
}

type Block =
  | { kind: 'heading'; level: number; text: string }
  | { kind: 'ul' | 'ol'; items: string[] }
  | { kind: 'p'; lines: string[] };

function parseBlocks(markdown: string): Block[] {
  const blocks: Block[] = [];
  let current: Block | null = null;
  const flush = () => { if (current) blocks.push(current); current = null; };

  for (const raw of markdown.replace(/\r\n?/g, '\n').split('\n')) {
    const line = raw.trimEnd();
    if (!line.trim()) { flush(); continue; }

    const heading = /^\s{0,3}(#{1,4})\s+(.*)$/.exec(line);
    if (heading) {
      flush();
      blocks.push({ kind: 'heading', level: heading[1].length, text: heading[2] });
      continue;
    }
    const ul = /^\s*[-*•]\s+(.*)$/.exec(line);
    if (ul) {
      if (!current || current.kind !== 'ul') { flush(); current = { kind: 'ul', items: [] }; }
      current.items.push(ul[1]);
      continue;
    }
    const ol = /^\s*\d{1,2}[.)]\s+(.*)$/.exec(line);
    if (ol) {
      if (!current || current.kind !== 'ol') { flush(); current = { kind: 'ol', items: [] }; }
      current.items.push(ol[1]);
      continue;
    }
    if (current && (current.kind === 'ul' || current.kind === 'ol') && /^\s+\S/.test(line)) {
      // continuación de un ítem de lista
      current.items[current.items.length - 1] += ` ${line.trim()}`;
      continue;
    }
    if (!current || current.kind !== 'p') { flush(); current = { kind: 'p', lines: [] }; }
    current.lines.push(line.trim());
  }
  flush();
  return blocks;
}

export default memo(function MarkdownMessage({ content, sources = [] }: { content: string; sources?: AssistantSource[] }) {
  const blocks = parseBlocks(content);

  return (
    <div className="assistant-md">
      {blocks.map((block, i) => {
        const key = `b${i}`;
        switch (block.kind) {
          case 'heading': {
            // Dentro del mensaje los encabezados nunca superan h4 para no romper la jerarquía de la página.
            const Tag = (`h${Math.min(block.level + 2, 5)}`) as 'h3' | 'h4' | 'h5';
            return <Tag key={key}>{renderInline(block.text, sources, key)}</Tag>;
          }
          case 'ul':
          case 'ol': {
            const List = block.kind;
            return (
              <List key={key}>
                {block.items.map((item, j) => <li key={j}>{renderInline(item, sources, `${key}-${j}`)}</li>)}
              </List>
            );
          }
          default:
            return (
              <p key={key}>
                {block.lines.map((line, j) => (
                  <Fragment key={j}>{j > 0 && <br />}{renderInline(line, sources, `${key}-${j}`)}</Fragment>
                ))}
              </p>
            );
        }
      })}
    </div>
  );
});
