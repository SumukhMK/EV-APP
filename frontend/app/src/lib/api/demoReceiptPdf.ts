import pageTemplate from '../../../../../backend/src/main/resources/receipts/page.pdf.txt?raw';
import type { Payment } from '../../types';
import { rupeesWithSymbol } from '../format';
import { PAYMENT_METHOD_LABEL } from '../labels';

export function demoReceiptPdf(payment: Payment, receipt: string): Blob {
  const canvas = document.createElement('canvas');
  canvas.width = 1200;
  canvas.height = 1650;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Could not create the receipt. Try again.');
  ctx.fillStyle = 'white';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.fillStyle = 'black';
  ctx.font = 'bold 58px sans-serif';
  ctx.fillText('Payment receipt', 80, 138);
  ctx.font = '36px sans-serif';
  const date = new Intl.DateTimeFormat('en-IN', { timeZone: 'Asia/Kolkata', day: '2-digit', month: 'short', year: 'numeric' });
  const lines = [receipt, 'Payment date: ' + date.format(new Date(payment.at)), 'Rider: ' + payment.riderName,
    'Amount paid: ' + rupeesWithSymbol(payment.amount), 'Method: ' + PAYMENT_METHOD_LABEL[payment.method]];
  if (payment.reference) lines.push('Reference: ' + payment.reference);
  lines.forEach((line, i) => ctx.fillText(line, 80, 225 + 80 * i, 1040));

  const jpeg = atob(canvas.toDataURL('image/jpeg').split(',')[1]);
  const hex = Array.from(jpeg, (byte) => byte.charCodeAt(0).toString(16).padStart(2, '0')).join('');
  let page = pageTemplate.replaceAll('\r\n', '\n').replace('@length@', String(hex.length + 1)).replace('@image@', hex);
  const transcript = ['Payment receipt', ...lines].map((line, index) => {
    const utf16 = line.split('').map((unit) => unit.charCodeAt(0).toString(16).padStart(4, '0')).join('');
    const y = index === 0 ? 138 : 225 + 80 * (index - 1);
    return '/Span << /ActualText <FEFF' + utf16 + '> >> BDC BT /F1 12 Tf 3 Tr 27 ' +
      (550 - Math.round(y / 3)) + ' Td (' + 'x'.repeat(line.length) + ') Tj ET EMC';
  }).join('\n');
  page = page.replace('@text@', transcript);
  const contentStart = page.indexOf('q 400 ');
  page = page.replace('@contentLength@', String(page.indexOf('\nendstream', contentStart) - contentStart));
  const xref = page.indexOf('\nxref\n') + 1;
  for (let id = 1; id <= 5; id++) {
    const offset = page.indexOf('\n' + id + ' 0 obj\n') + 1;
    page = page.replace('@' + id + '@', String(offset).padStart(10, '0'));
  }
  return new Blob([page.replace('@xref@', String(xref))], { type: 'application/pdf' });
}
