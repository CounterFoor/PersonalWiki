// Tiny, dependency-free Markdown preview renderer.
// Safety rule: every character of user input is HTML-escaped BEFORE any markup
// is added, so raw HTML in a note can never become live markup.

import { escapeHtml } from './format.js';

function inline(text) {
  // 1. Protect inline code spans behind placeholders.
  const codes = [];
  let s = text.replace(/`([^`\n]+)`/g, (_, code) => {
    const token = `\u0000C${codes.length}\u0000`;
    codes.push(`<code>${code}</code>`);
    return token;
  });
  // 2. Links: only http(s) and mailto are allowed. Everything is already escaped.
  s = s.replace(/\[([^\]\n]+)\]\(([^)\s]+)\)/g, (whole, label, href) => {
    if (!/^(https?:\/\/|mailto:)/i.test(href)) return whole;
    return `<a href="${href}" target="_blank" rel="noopener noreferrer">${label}</a>`;
  });
  // 3. Emphasis.
  s = s.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>');
  s = s.replace(/__([^_\n]+)__/g, '<strong>$1</strong>');
  s = s.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
  s = s.replace(/~~([^~\n]+)~~/g, '<del>$1</del>');
  // 4. Restore code spans.
  s = s.replace(/\u0000C(\d+)\u0000/g, (_, i) => codes[Number(i)] || '');
  return s;
}

/**
 * Render a restricted Markdown subset to safe HTML.
 * Supports headings, fenced code, blockquotes, lists, hr, bold/italic/strike,
 * inline code and safe links.
 */
export function renderMarkdown(source) {
  const lines = String(source ?? '').replace(/\r\n?/g, '\n').split('\n');
  const html = [];
  let i = 0;
  let paragraph = [];
  let listType = null; // 'ul' | 'ol'

  const flushParagraph = () => {
    if (paragraph.length) {
      html.push(`<p>${paragraph.map(inline).join('<br>')}</p>`);
      paragraph = [];
    }
  };
  const closeList = () => {
    if (listType) {
      html.push(`</${listType}>`);
      listType = null;
    }
  };

  while (i < lines.length) {
    const raw = lines[i];
    const escaped = escapeHtml(raw);

    // Fenced code block
    const fence = /^\s*```(.*)$/.exec(raw);
    if (fence) {
      flushParagraph();
      closeList();
      const buf = [];
      i += 1;
      while (i < lines.length && !/^\s*```\s*$/.test(lines[i])) {
        buf.push(escapeHtml(lines[i]));
        i += 1;
      }
      i += 1; // skip closing fence (or run off the end)
      const lang = fence[1].trim().replace(/[^a-zA-Z0-9_+#.-]/g, '');
      html.push(`<pre><code${lang ? ` class="lang-${lang}"` : ''}>${buf.join('\n')}</code></pre>`);
      continue;
    }

    if (/^\s*$/.test(raw)) {
      flushParagraph();
      closeList();
      i += 1;
      continue;
    }

    const heading = /^(#{1,6})\s+(.*)$/.exec(raw);
    if (heading) {
      flushParagraph();
      closeList();
      const level = heading[1].length;
      html.push(`<h${level}>${inline(escapeHtml(heading[2]))}</h${level}>`);
      i += 1;
      continue;
    }

    if (/^\s*([-*_])\s*(\1\s*){2,}$/.test(raw)) {
      flushParagraph();
      closeList();
      html.push('<hr>');
      i += 1;
      continue;
    }

    const quote = /^\s*>\s?(.*)$/.exec(raw);
    if (quote) {
      flushParagraph();
      closeList();
      const buf = [];
      while (i < lines.length) {
        const m = /^\s*>\s?(.*)$/.exec(lines[i]);
        if (!m) break;
        buf.push(inline(escapeHtml(m[1])));
        i += 1;
      }
      html.push(`<blockquote>${buf.join('<br>')}</blockquote>`);
      continue;
    }

    const ul = /^\s*[-*+]\s+(.*)$/.exec(raw);
    const ol = /^\s*(\d+)[.)]\s+(.*)$/.exec(raw);
    if (ul || ol) {
      flushParagraph();
      const want = ul ? 'ul' : 'ol';
      if (listType !== want) {
        closeList();
        listType = want;
        html.push(`<${want}>`);
      }
      const content = ul ? ul[1] : ol[2];
      html.push(`<li>${inline(escapeHtml(content))}</li>`);
      i += 1;
      continue;
    }

    closeList();
    paragraph.push(escaped);
    i += 1;
  }

  flushParagraph();
  closeList();
  return html.join('\n');
}
