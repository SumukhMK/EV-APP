import pageTemplate from '../../../../../backend/src/main/resources/receipts/page.pdf.txt?raw';
import designSource from '../../../../../backend/src/main/resources/receipts/design.properties?raw';
import type { Payment } from '../../types';
import { rupeesWithSymbol } from '../format';

// One printable design for live downloads and fixture receipts, independent of app colour mode.
const design: Record<string, string> = Object.fromEntries(designSource.split(/\r?\n/)
  .filter(line => line && !line.startsWith('#')).map(line => {
    const equals = line.indexOf('=');
    return [line.slice(0, equals), line.slice(equals + 1)];
  }));
const n = (key: string) => Number(design[key]);
const font = (bold: boolean, size: number) => `${bold ? 'bold ' : ''}${size}px sans-serif`;

export function demoReceiptPdf(payment: Payment, receipt: string): Blob {
  const canvas = document.createElement('canvas');
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Could not create the receipt. Try again.');
  const date = new Intl.DateTimeFormat('en-IN', { timeZone: 'Asia/Kolkata', day: '2-digit', month: 'short', year: 'numeric' });
  const details = [
    [design['label.receipt'], receipt],
    [design['label.rider'], payment.riderName],
    [design['label.date'], date.format(new Date(payment.at))],
    [design['label.method'], design[`method.${payment.method}`]],
  ];
  if (payment.reference?.trim()) details.push([design['label.reference'], payment.reference]);
  ctx.font = font(true, n('row.size'));
  const rows = details.map(([label, value]) => {
    const clean = value.replace(/\p{Cc}/gu, ' ');
    // Segment by grapheme so a Kannada/Hindi name never breaks inside a character.
    const graphemes = new Intl.Segmenter('en', { granularity: 'grapheme' }).segment(clean);
    const lines: string[] = [];
    let line = '';
    for (const { segment } of graphemes) {
      if (line && ctx.measureText(line + segment).width > n('row.valueWidth')) {
        lines.push(line);
        line = '';
      }
      line += segment;
    }
    lines.push(line);
    return { label, value: clean, lines,
      height: Math.max(n('row.minHeight'), lines.length * n('row.lineHeight') + n('row.padding')) };
  });
  const panelHeight = rows.reduce((sum, row) => sum + row.height, 0);
  const pageHeight = Math.ceil(Math.max(n('page.minHeight'), n('panel.y') + panelHeight + n('footer.panelGap') + n('footer.marginBottom')));
  canvas.width = n('page.width') * n('page.scale');
  canvas.height = pageHeight * n('page.scale');
  ctx.scale(n('page.scale'), n('page.scale'));
  ctx.fillStyle = design['page.background'];
  ctx.fillRect(0, 0, n('page.width'), pageHeight);
  const rounded = (x: number, y: number, width: number, height: number, radius: number, color: string, outline = false) => {
    ctx.beginPath();
    ctx.roundRect(x, y, width, height, radius);
    if (outline) { ctx.strokeStyle = color; ctx.stroke(); }
    else { ctx.fillStyle = color; ctx.fill(); }
  };
  const cardHeight = pageHeight - n('card.top') - n('card.marginBottom');
  rounded(n('card.x'), n('card.top') + 5, n('card.width'), cardHeight, n('card.radius'), design['card.shadow']);
  rounded(n('card.x'), n('card.top'), n('card.width'), cardHeight, n('card.radius'), design['card.background']);
  ctx.beginPath();
  for (let i = 0; i <= 240; i++) {
    const angle = 2 * Math.PI * i / 240;
    const radius = n('badge.radius') + n('badge.wave') * Math.cos(8 * angle);
    const x = n('badge.x') + radius * Math.cos(angle);
    const y = n('badge.y') + radius * Math.sin(angle);
    if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
  }
  ctx.closePath();
  ctx.fillStyle = design['badge.background'];
  ctx.fill();
  ctx.beginPath();
  ctx.moveTo(n('badge.x') - 10, n('badge.y'));
  ctx.lineTo(n('badge.x') - 3, n('badge.y') + 7);
  ctx.lineTo(n('badge.x') + 12, n('badge.y') - 8);
  ctx.strokeStyle = design['badge.foreground'];
  ctx.lineWidth = 3.5;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.stroke();

  const transcript: { value: string; x: number; y: number }[] = [];
  const centered = (value: string, y: number, size: number, bold = false, muted = false) => {
    ctx.font = font(bold, size);
    while (ctx.measureText(value).width > n('panel.width')) ctx.font = font(bold, size -= 0.5);
    const x = (n('page.width') - ctx.measureText(value).width) / 2;
    ctx.fillStyle = design[muted ? 'text.muted' : 'text.foreground'];
    ctx.fillText(value, x, y);
    transcript.push({ value, x, y });
  };
  centered(design['eyebrow.text'], n('eyebrow.y'), n('eyebrow.size'), false, true);
  centered(design['heading.text'], n('heading.y'), n('heading.size'), true);
  centered(rupeesWithSymbol(payment.amount), n('amount.y'), n('amount.size'), true);
  centered(design[`subtitle.${payment.method}`], n('subtitle.y'), n('subtitle.size'), false, true);
  rounded(n('panel.x'), n('panel.y'), n('panel.width'), panelHeight, n('panel.radius'), design['panel.background']);
  ctx.lineWidth = 0.7;
  rounded(n('panel.x'), n('panel.y'), n('panel.width'), panelHeight, n('panel.radius'), design['panel.border'], true);
  let top = n('panel.y');
  const left = n('panel.x') + n('row.inset');
  const right = n('panel.x') + n('panel.width') - n('row.inset');
  rows.forEach((row, index) => {
    let baseline = top + (row.height - row.lines.length * n('row.lineHeight')) / 2 + n('row.size');
    ctx.font = font(false, n('row.size'));
    ctx.fillStyle = design['text.muted'];
    ctx.fillText(row.label, left, baseline);
    transcript.push({ value: `${row.label}: ${row.value}`, x: left, y: baseline });
    ctx.font = font(true, n('row.size'));
    ctx.fillStyle = design['text.foreground'];
    row.lines.forEach(line => {
      ctx.fillText(line, right - ctx.measureText(line).width, baseline);
      baseline += n('row.lineHeight');
    });
    top += row.height;
    if (index < rows.length - 1) {
      ctx.beginPath();
      ctx.moveTo(left, top);
      ctx.lineTo(right, top);
      ctx.strokeStyle = design['panel.divider'];
      ctx.lineWidth = 0.6;
      ctx.stroke();
    }
  });
  centered(design['footer.text'], pageHeight - n('footer.marginBottom'), n('footer.size'), false, true);

  const jpeg = atob(canvas.toDataURL('image/jpeg').split(',')[1]);
  const hex = Array.from(jpeg, byte => byte.charCodeAt(0).toString(16).padStart(2, '0')).join('');
  let page = pageTemplate.replaceAll('\r\n', '\n')
    .replaceAll('@pageHeight@', String(pageHeight)).replace('@imageHeight@', String(canvas.height))
    .replace('@length@', String(hex.length + 1)).replace('@image@', hex);
  const text = transcript.map(({ value, x, y }) => {
    const utf16 = value.split('').map(unit => unit.charCodeAt(0).toString(16).padStart(4, '0')).join('');
    return '/Span << /ActualText <FEFF' + utf16 + '> >> BDC BT /F1 12 Tf 3 Tr ' + Math.round(x) + ' ' +
      (pageHeight - Math.round(y)) + ' Td (' + 'x'.repeat(value.length) + ') Tj ET EMC';
  }).join('\n');
  page = page.replace('@text@', text);
  const contentStart = page.indexOf('q 400 ');
  page = page.replace('@contentLength@', String(page.indexOf('\nendstream', contentStart) - contentStart));
  const xref = page.indexOf('\nxref\n') + 1;
  for (let id = 1; id <= 5; id++) {
    const offset = page.indexOf('\n' + id + ' 0 obj\n') + 1;
    page = page.replace('@' + id + '@', String(offset).padStart(10, '0'));
  }
  return new Blob([page.replace('@xref@', String(xref))], { type: 'application/pdf' });
}
