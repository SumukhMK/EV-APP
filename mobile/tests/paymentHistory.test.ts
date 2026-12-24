import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';
import { spacing, touchTarget, typeSize } from '../../packages/shared/src/design/metrics.ts';
import { formatDate, rupeesWithSymbol } from '../../packages/shared/src/format.ts';
import { canDownloadRiderReceipt, unavailableReceiptLabel } from '../../packages/shared/src/riderPresentation.ts';

type Element = { type: unknown; props: Record<string, unknown> };
type Payment = Parameters<typeof canDownloadRiderReceipt>[0];
const require = createRequire(import.meta.url);
const source = readFileSync(new URL('../app/(rider)/payments.tsx', import.meta.url), 'utf8');
const compiled = ts.transpileModule(source, { compilerOptions: {
  module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.ReactJSX,
} }).outputText;
const hosts: Record<string, unknown> = {
  '../../src/navigation/androidBack': {},
  react: { useRef: (value: unknown) => ({ current: value }), useState: (value: unknown) => [value, () => {}] },
  'react-native': { View: 'View' },
  '@expo/vector-icons/MaterialCommunityIcons': { default: 'Icon' },
  '@tanstack/react-query': { useMutation: () => ({ isPending: false, error: null }), useQueryClient: () => ({}) },
  '@fleetech/shared/api/client': {}, '@fleetech/shared/api/failure': {},
  '@fleetech/shared/riderPresentation': { canDownloadRiderReceipt, unavailableReceiptLabel },
  '@fleetech/shared/format': { formatDate, rupeesWithSymbol },
  '@fleetech/shared/design/metrics': { spacing, touchTarget, typeSize },
  '@fleetech/shared/design/tokens': { radius: { lg: 14 } },
  '../../src/components/ui': { Button: 'Button', Label: 'Label', Panel: 'Panel' },
  '../../src/rider/components': {}, '../../src/rider/receipts': {},
  '../../src/rider/ReceiptPreviewModal': { ReceiptPreviewModal: 'ReceiptPreviewModal' },
  '../../src/rider/receiptErrors': {}, '../../src/rider/workspace': {},
  '../../src/theme': { useAppTheme: () => ({ colors: {
    base: { bg: 'background', text: 'text', accent: 'accent' }, neutral: { 400: 'muted', 500: 'label' },
    status: { good: { fg: 'good', bg: 'goodBackground' }, neutral: { fg: 'neutral', bg: 'neutralBackground' } },
  } }) },
};
const exports: { PaymentHistoryCard?: (props: { payment: Payment }) => Element } = {};
runInNewContext(compiled, { exports, require: (name: string) => {
  if (name === 'react/jsx-runtime') return require(name);
  if (!(name in hosts)) throw new Error(`Unexpected payment card dependency ${name}`);
  return hosts[name];
} });
const PaymentHistoryCard = exports.PaymentHistoryCard!;
function elements(node: unknown): Element[] {
  if (Array.isArray(node)) return node.flatMap(elements);
  if (!node || typeof node !== 'object' || !('props' in node)) return [];
  const element = node as Element;
  if (typeof element.type === 'function') return elements(element.type(element.props));
  return [element, ...elements(element.props.children)];
}
const payment: Payment = { paymentId: 'payment-1', receipt: 'RCPT-2026-000005', date: '2026-12-15', amount: 100000, kind: 'PAYMENT', reversed: false };
const labels = (tree: Element[]) => tree.filter(element => element.type === 'Label').map(element => element.props.children);

test('a paid history card retains its receipt, date, exact amount and both accessible receipt actions', () => {
  const tree = elements(PaymentHistoryCard({ payment }));
  assert.deepEqual(labels(tree), ['RCPT-2026-000005', '15 Dec 2026', '₹1,000', 'Paid']);
  const buttons = tree.filter(element => element.type === 'Button');
  assert.deepEqual(buttons.map(button => button.props.accessibilityLabel), ['Preview receipt RCPT-2026-000005', 'Download receipt RCPT-2026-000005']);
});

test('reversed payments and reversal rows never display Paid or offer a PDF action', () => {
  for (const record of [{ ...payment, reversed: true }, { ...payment, kind: 'REVERSAL', amount: -100000 }]) {
    const tree = elements(PaymentHistoryCard({ payment: record }));
    assert.equal(labels(tree).includes('Paid'), false);
    assert.equal(labels(tree).includes('Reversed'), true);
    assert.equal(labels(tree).includes('Payment reversed'), true);
    assert.equal(tree.some(element => element.type === 'Button'), false);
    assert.equal(labels(tree).includes(rupeesWithSymbol(record.amount)), true);
  }
});

test('a recorded payment without an issued receipt stays Paid while explaining PDF unavailability', () => {
  const tree = elements(PaymentHistoryCard({ payment: { ...payment, receipt: null, paymentId: null } }));
  assert.equal(labels(tree).includes('Paid'), true);
  assert.equal(labels(tree).includes('Receipt unavailable'), true);
  assert.equal(tree.some(element => element.type === 'Button'), false);
});
