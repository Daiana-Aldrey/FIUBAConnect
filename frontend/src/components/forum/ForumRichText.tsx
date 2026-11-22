import { Fragment, memo, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import katex from 'katex';
import 'katex/dist/katex.min.css';
import '../../styles/foros.css';

interface ForumRichTextProps {
  content: string;
  /** Modo compacto para tarjetas/extractos (una línea o line-clamp, sin bloques ni enlaces anidados). */
  compact?: boolean;
  className?: string;
}

type Block =
  | { kind: 'heading'; level: number; text: string }
  | { kind: 'code'; lang: string; code: string }
  | { kind: 'math'; tex: string }
  | { kind: 'blockquote'; lines: string[] }
  | { kind: 'ul' | 'ol'; items: string[] }
  | { kind: 'hr' }
  | { kind: 'p'; lines: string[] };

function renderKatexHtml(tex: string, displayMode: boolean): string {
  return katex.renderToString(tex.trim(), {
    displayMode,
    throwOnError: false,
    strict: false,
    trust: false,
    output: 'htmlAndMathml',
  });
}

function MathSpan({ tex, displayMode, keyId }: { tex: string; displayMode: boolean; keyId: string }) {
  const html = renderKatexHtml(tex, displayMode);
  return (
    <span
      key={keyId}
      className={displayMode ? 'foros-math-block' : 'foros-math-inline'}
      dangerouslySetInnerHTML={{ __html: html }}
    />
  );
}

function isSafeHref(url: string): boolean {
  const trimmed = url.trim();
  if (trimmed.startsWith('/')) return !trimmed.startsWith('//');
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

const BARE_POWER_RE = /^(?:\([^()\n]{1,24}\)|[A-Za-z]{1,4}|[0-9]+)\^(?:\{[^}\n]+\}|\([^)\n]+\)|-?[A-Za-z0-9]+)/;
const URL_RE = /^https?:\/\/[^\s<>()]+(?:\([^\s<>()]*\)[^\s<>()]*)*/;
const VALID_BOUNDARY_BEFORE = /^$|[\s([=+\-*/<>.,:;!¿¡"'«]/;
const ALPHA_NUM = /[\p{L}\p{N}]/u;

function findClosingDollar(text: string, startIndex: number): number {
  for (let i = startIndex; i < text.length; i++) {
    const ch = text[i];
    if (ch === '\n') return -1;
    if (ch === '\\') {
      i += 1;
      continue;
    }
    if (ch === '$' && text[i + 1] !== '$') {
      const next = text[i + 1] ?? '';
      if (/[0-9]/.test(next)) continue;
      if (i > startIndex) return i;
    }
  }
  return -1;
}

function findUnescapedDelimiter(text: string, delimiter: string, startIndex: number): number {
  let idx = startIndex;
  while (idx < text.length) {
    const found = text.indexOf(delimiter, idx);
    if (found === -1) return -1;
    let backslashes = 0;
    for (let k = found - 1; k >= startIndex && text[k] === '\\'; k--) {
      backslashes++;
    }
    if (backslashes % 2 === 0) return found;
    idx = found + delimiter.length;
  }
  return -1;
}

function findInlineClose(text: string, marker: string, startIndex: number, isUnderscore = false): number {
  let idx = startIndex;
  while (idx < text.length) {
    const found = text.indexOf(marker, idx);
    if (found === -1) return -1;
    if (text[found - 1] === '\\' || text[found - 1] === undefined) {
      idx = found + marker.length;
      continue;
    }
    const content = text.slice(startIndex, found);
    if (!content.trim() || content.includes('\n')) {
      idx = found + marker.length;
      continue;
    }
    if (marker === '*' && text[found + 1] === '*') {
      idx = found + 2;
      continue;
    }
    if (isUnderscore) {
      const after = text[found + marker.length] ?? '';
      if (ALPHA_NUM.test(after)) {
        idx = found + marker.length;
        continue;
      }
    }
    if (/\s/.test(text[found - 1])) {
      idx = found + marker.length;
      continue;
    }
    return found;
  }
  return -1;
}

function normalizeBarePowerToTex(raw: string): string {
  const caret = raw.indexOf('^');
  const base = raw.slice(0, caret);
  let exp = raw.slice(caret + 1);
  if (exp.startsWith('{') && exp.endsWith('}')) {
    exp = exp.slice(1, -1);
  } else if (exp.startsWith('(') && exp.endsWith(')')) {
    exp = exp.slice(1, -1).replace(/\*/g, '\\cdot ');
  }
  return `${base}^{${exp}}`;
}

function renderInline(text: string, compact: boolean, keyPrefix: string): ReactNode[] {
  const nodes: ReactNode[] = [];
  let plain = '';
  let i = 0;
  let seq = 0;

  const flushPlain = () => {
    if (plain) {
      nodes.push(<Fragment key={`${keyPrefix}-t${seq++}`}>{plain}</Fragment>);
      plain = '';
    }
  };

  while (i < text.length) {
    const ch = text[i];

    // 1. Escapes and \(...\) / \[...\] math
    if (ch === '\\') {
      const next = text[i + 1];
      if (next === '(') {
        const close = findUnescapedDelimiter(text, '\\)', i + 2);
        if (close !== -1) {
          flushPlain();
          nodes.push(
            <MathSpan
              key={`${keyPrefix}-m${seq++}`}
              keyId={`${keyPrefix}-m${seq}`}
              tex={text.slice(i + 2, close)}
              displayMode={false}
            />,
          );
          i = close + 2;
          continue;
        }
      }
      if (next === '[') {
        const close = findUnescapedDelimiter(text, '\\]', i + 2);
        if (close !== -1) {
          flushPlain();
          nodes.push(
            <MathSpan
              key={`${keyPrefix}-dm${seq++}`}
              keyId={`${keyPrefix}-dm${seq}`}
              tex={text.slice(i + 2, close)}
              displayMode={!compact}
            />,
          );
          i = close + 2;
          continue;
        }
      }
      if (next && '$^*_`~\\[]()'.includes(next)) {
        plain += next;
        i += 2;
        continue;
      }
      plain += ch;
      i += 1;
      continue;
    }

    // 2. Inline code `...`
    if (ch === '`') {
      const close = text.indexOf('`', i + 1);
      if (close !== -1 && !text.slice(i + 1, close).includes('\n')) {
        flushPlain();
        nodes.push(<code key={`${keyPrefix}-c${seq++}`}>{text.slice(i + 1, close)}</code>);
        i = close + 1;
        continue;
      }
      plain += ch;
      i += 1;
      continue;
    }

    // 3. Display math $$...$$ inline
    if (ch === '$' && text[i + 1] === '$') {
      const close = findUnescapedDelimiter(text, '$$', i + 2);
      if (close !== -1) {
        flushPlain();
        nodes.push(
          <MathSpan
            key={`${keyPrefix}-dm${seq++}`}
            keyId={`${keyPrefix}-dm${seq}`}
            tex={text.slice(i + 2, close)}
            displayMode={!compact}
          />,
        );
        i = close + 2;
        continue;
      }
    }

    // 4. Inline math $...$
    if (ch === '$' && text[i + 1] !== '$') {
      const close = findClosingDollar(text, i + 1);
      if (close !== -1) {
        const tex = text.slice(i + 1, close);
        if (tex.trim().length > 0) {
          flushPlain();
          nodes.push(
            <MathSpan
              key={`${keyPrefix}-m${seq++}`}
              keyId={`${keyPrefix}-m${seq}`}
              tex={tex}
              displayMode={false}
            />,
          );
          i = close + 1;
          continue;
        }
      }
    }

    // 5. Markdown links [label](url)
    if (ch === '[') {
      const closeBracket = text.indexOf(']', i + 1);
      if (closeBracket !== -1 && text[closeBracket + 1] === '(') {
        const closeParen = text.indexOf(')', closeBracket + 2);
        if (closeParen !== -1) {
          const label = text.slice(i + 1, closeBracket);
          const url = text.slice(closeBracket + 2, closeParen).trim();
          if (label && isSafeHref(url)) {
            flushPlain();
            const key = `${keyPrefix}-a${seq++}`;
            if (compact) {
              nodes.push(<span key={key}>{renderInline(label, true, key)}</span>);
            } else if (url.startsWith('/')) {
              nodes.push(<Link key={key} to={url}>{renderInline(label, false, key)}</Link>);
            } else {
              nodes.push(
                <a key={key} href={url} target="_blank" rel="noopener noreferrer">
                  {renderInline(label, false, key)}
                </a>,
              );
            }
            i = closeParen + 1;
            continue;
          }
        }
      }
    }

    // 6. Bare http(s) URLs in full mode
    if (!compact && (text.startsWith('https://', i) || text.startsWith('http://', i))) {
      const prev = i === 0 ? '' : text[i - 1];
      if (VALID_BOUNDARY_BEFORE.test(prev)) {
        const match = URL_RE.exec(text.slice(i));
        if (match) {
          let url = match[0];
          while (/[.,;:!?)]$/.test(url) && (url.match(/\(/g)?.length ?? 0) < (url.match(/\)/g)?.length ?? 0) + (url.endsWith(')') ? 0 : 1)) {
            url = url.slice(0, -1);
          }
          if (isSafeHref(url)) {
            flushPlain();
            nodes.push(
              <a key={`${keyPrefix}-u${seq++}`} href={url} target="_blank" rel="noopener noreferrer">
                {url}
              </a>,
            );
            i += url.length;
            continue;
          }
        }
      }
    }

    // 7. Bold **...** or __...__
    if ((ch === '*' && text[i + 1] === '*') || (ch === '_' && text[i + 1] === '_')) {
      const marker = ch + ch;
      const prev = i === 0 ? '' : text[i - 1];
      if (ch === '*' || !ALPHA_NUM.test(prev)) {
        const close = findInlineClose(text, marker, i + 2, ch === '_');
        if (close !== -1) {
          flushPlain();
          const key = `${keyPrefix}-b${seq++}`;
          nodes.push(<strong key={key}>{renderInline(text.slice(i + 2, close), compact, key)}</strong>);
          i = close + 2;
          continue;
        }
      }
    }

    // 8. Strikethrough ~~...~~
    if (ch === '~' && text[i + 1] === '~') {
      const close = findInlineClose(text, '~~', i + 2);
      if (close !== -1) {
        flushPlain();
        const key = `${keyPrefix}-s${seq++}`;
        nodes.push(<del key={key}>{renderInline(text.slice(i + 2, close), compact, key)}</del>);
        i = close + 2;
        continue;
      }
    }

    // 9. Italic *...* or _..._
    if (ch === '*' || ch === '_') {
      const prev = i === 0 ? '' : text[i - 1];
      const next = text[i + 1] ?? '';
      const validOpen = next && !/\s/.test(next) && (ch === '*' || !ALPHA_NUM.test(prev));
      if (validOpen) {
        const close = findInlineClose(text, ch, i + 1, ch === '_');
        if (close !== -1) {
          flushPlain();
          const key = `${keyPrefix}-i${seq++}`;
          nodes.push(<em key={key}>{renderInline(text.slice(i + 1, close), compact, key)}</em>);
          i = close + 1;
          continue;
        }
      }
    }

    // 10. Bare math power fallback (e.g., e^2, x^2, (-1)^2, 2^12, e^{-x}) outside math/code/URLs
    const prev = i === 0 ? '' : text[i - 1];
    if (VALID_BOUNDARY_BEFORE.test(prev)) {
      const rest = text.slice(i);
      const powerMatch = BARE_POWER_RE.exec(rest);
      if (powerMatch) {
        const matched = powerMatch[0];
        const after = text[i + matched.length] ?? '';
        if (!after || /[\s),.;:!?\]=+\-*/<>]/.test(after)) {
          flushPlain();
          nodes.push(
            <MathSpan
              key={`${keyPrefix}-p${seq++}`}
              keyId={`${keyPrefix}-p${seq}`}
              tex={normalizeBarePowerToTex(matched)}
              displayMode={false}
            />,
          );
          i += matched.length;
          continue;
        }
      }
    }

    plain += ch;
    i += 1;
  }

  flushPlain();
  return nodes;
}

function parseBlocks(markdown: string): Block[] {
  const blocks: Block[] = [];
  const lines = markdown.replace(/\r\n?/g, '\n').split('\n');
  let current: Block | null = null;

  const flush = () => {
    if (current) blocks.push(current);
    current = null;
  };

  for (let idx = 0; idx < lines.length; idx++) {
    const raw = lines[idx];
    const line = raw.trimEnd();
    const trimmed = line.trim();

    // Fenced code block ```
    const fence = /^\s*```([a-zA-Z0-9_+-]*)\s*$/.exec(line);
    if (fence) {
      flush();
      const lang = fence[1] || '';
      const codeLines: string[] = [];
      let closed = false;
      for (let j = idx + 1; j < lines.length; j++) {
        if (/^\s*```\s*$/.test(lines[j])) {
          idx = j;
          closed = true;
          break;
        }
        codeLines.push(lines[j]);
      }
      if (!closed) idx = lines.length - 1;
      blocks.push({ kind: 'code', lang, code: codeLines.join('\n') });
      continue;
    }

    // Display math block $$...$$ or \[...\]
    if (trimmed.startsWith('$$') || trimmed.startsWith('\\[')) {
      const closeToken = trimmed.startsWith('$$') ? '$$' : '\\]';
      const openLen = 2;
      const sameLineClose = findUnescapedDelimiter(trimmed, closeToken, openLen);
      if (sameLineClose !== -1 && sameLineClose + closeToken.length === trimmed.length) {
        flush();
        blocks.push({ kind: 'math', tex: trimmed.slice(openLen, sameLineClose) });
        continue;
      }
      if (sameLineClose === -1) {
        flush();
        const mathLines = [trimmed.slice(openLen)];
        let closed = false;
        let trailingAfterClose = '';
        for (let j = idx + 1; j < lines.length; j++) {
          const candidate = lines[j];
          const closeAt = findUnescapedDelimiter(candidate, closeToken, 0);
          if (closeAt !== -1) {
            mathLines.push(candidate.slice(0, closeAt));
            trailingAfterClose = candidate.slice(closeAt + closeToken.length).trim();
            idx = j;
            closed = true;
            break;
          }
          mathLines.push(candidate);
        }
        if (!closed) idx = lines.length - 1;
        blocks.push({ kind: 'math', tex: mathLines.join('\n') });
        if (trailingAfterClose) {
          current = { kind: 'p', lines: [trailingAfterClose] };
        }
        continue;
      }
    }

    if (!trimmed) {
      flush();
      continue;
    }

    const heading = /^\s{0,3}(#{1,4})\s+(.*)$/.exec(line);
    if (heading) {
      flush();
      blocks.push({ kind: 'heading', level: heading[1].length, text: heading[2] });
      continue;
    }

    if (/^\s{0,3}([-*_])(?:\s*\1){2,}\s*$/.test(line)) {
      flush();
      blocks.push({ kind: 'hr' });
      continue;
    }

    const quote = /^\s*>\s?(.*)$/.exec(line);
    if (quote) {
      if (!current || current.kind !== 'blockquote') {
        flush();
        current = { kind: 'blockquote', lines: [] };
      }
      current.lines.push(quote[1]);
      continue;
    }

    const ul = /^\s*[-*•]\s+(.*)$/.exec(line);
    if (ul) {
      if (!current || current.kind !== 'ul') {
        flush();
        current = { kind: 'ul', items: [] };
      }
      current.items.push(ul[1]);
      continue;
    }

    const ol = /^\s*\d{1,2}[.)]\s+(.*)$/.exec(line);
    if (ol) {
      if (!current || current.kind !== 'ol') {
        flush();
        current = { kind: 'ol', items: [] };
      }
      current.items.push(ol[1]);
      continue;
    }

    if (current && (current.kind === 'ul' || current.kind === 'ol') && /^\s+\S/.test(line)) {
      current.items[current.items.length - 1] += ` ${trimmed}`;
      continue;
    }

    if (!current || current.kind !== 'p') {
      flush();
      current = { kind: 'p', lines: [] };
    }
    current.lines.push(trimmed);
  }

  flush();
  return blocks;
}

/** Prepara un extracto truncado (p.ej. 200 caracteres) para render inline sin fórmulas rotas ni bloques. */
function prepareCompactExcerpt(raw: string): string {
  let text = raw
    .replace(/\r\n?/g, '\n')
    .replace(/```[a-zA-Z0-9_+-]*\n?/g, '`')
    .replace(/^\s{0,3}#{1,6}\s+/gm, '')
    .replace(/^\s*>\s?/gm, '')
    .replace(/^\s*[-*•]\s+/gm, '· ')
    .replace(/\s*\n+\s*/g, ' ')
    .trim();

  // Si un corte por SUBSTRING dejó un delimitador matemático abierto al final, recortar la fórmula inconclusa.
  let inCode = false;
  let codeOpenAt = -1;
  let mathOpenAt = -1;
  let mathDelimiter = '';
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (ch === '\\') {
      if (!inCode && !mathDelimiter && (text[i + 1] === '(' || text[i + 1] === '[')) {
        mathOpenAt = i;
        mathDelimiter = text[i + 1] === '(' ? '\\)' : '\\]';
        i += 1;
        continue;
      }
      if (mathDelimiter === '\\)' && text[i + 1] === ')') {
        mathOpenAt = -1;
        mathDelimiter = '';
        i += 1;
        continue;
      }
      if (mathDelimiter === '\\]' && text[i + 1] === ']') {
        mathOpenAt = -1;
        mathDelimiter = '';
        i += 1;
        continue;
      }
      i += 1;
      continue;
    }
    if (ch === '`' && !mathDelimiter) {
      inCode = !inCode;
      codeOpenAt = inCode ? i : -1;
      continue;
    }
    if (!inCode) {
      if (ch === '$' && text[i + 1] === '$') {
        if (!mathDelimiter) {
          mathOpenAt = i;
          mathDelimiter = '$$';
        } else if (mathDelimiter === '$$') {
          mathOpenAt = -1;
          mathDelimiter = '';
        }
        i += 1;
        continue;
      }
      if (ch === '$') {
        if (!mathDelimiter) {
          mathOpenAt = i;
          mathDelimiter = '$';
        } else if (mathDelimiter === '$') {
          const next = text[i + 1] ?? '';
          if (!/[0-9]/.test(next)) {
            mathOpenAt = -1;
            mathDelimiter = '';
          }
        }
      }
    }
  }

  if (mathDelimiter && mathOpenAt > 0) {
    text = `${text.slice(0, mathOpenAt).trimEnd()}…`;
  } else if (inCode && codeOpenAt > 0) {
    text = `${text.slice(0, codeOpenAt).trimEnd()}…`;
  }
  return text;
}

export default memo(function ForumRichText({ content, compact = false, className }: ForumRichTextProps) {
  if (!content) return null;

  if (compact) {
    const prepared = prepareCompactExcerpt(content);
    return (
      <span className={className ? `foros-rich-compact ${className}` : 'foros-rich-compact'}>
        {renderInline(prepared, true, 'c')}
      </span>
    );
  }

  const blocks = parseBlocks(content);
  return (
    <div className={className ? `foros-rich ${className}` : 'foros-rich'}>
      {blocks.map((block, i) => {
        const key = `b${i}`;
        switch (block.kind) {
          case 'heading': {
            const Tag = `h${Math.min(block.level + 2, 6)}` as 'h3' | 'h4' | 'h5' | 'h6';
            return <Tag key={key}>{renderInline(block.text, false, key)}</Tag>;
          }
          case 'code':
            return (
              <pre key={key} className="foros-rich__pre">
                {block.lang && <span className="foros-rich__code-lang">{block.lang}</span>}
                <code>{block.code}</code>
              </pre>
            );
          case 'math':
            return (
              <div key={key} className="foros-rich__math-row">
                <MathSpan tex={block.tex} displayMode keyId={key} />
              </div>
            );
          case 'blockquote':
            return (
              <blockquote key={key} className="foros-rich__quote">
                {block.lines.map((line, j) => (
                  <Fragment key={j}>
                    {j > 0 && <br />}
                    {renderInline(line, false, `${key}-${j}`)}
                  </Fragment>
                ))}
              </blockquote>
            );
          case 'hr':
            return <hr key={key} className="foros-rich__hr" />;
          case 'ul':
          case 'ol': {
            const List = block.kind;
            return (
              <List key={key}>
                {block.items.map((item, j) => (
                  <li key={j}>{renderInline(item, false, `${key}-${j}`)}</li>
                ))}
              </List>
            );
          }
          default:
            return (
              <p key={key}>
                {block.lines.map((line, j) => (
                  <Fragment key={j}>
                    {j > 0 && <br />}
                    {renderInline(line, false, `${key}-${j}`)}
                  </Fragment>
                ))}
              </p>
            );
        }
      })}
    </div>
  );
});
