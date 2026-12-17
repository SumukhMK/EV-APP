import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';
import { spacing, touchTarget, typeSize } from '../../packages/shared/src/design/metrics.ts';
import { formatDate, rupeesWithSymbol } from '../../packages/shared/src/format.ts';

type Element = { type: unknown; props: Record<string, unknown> };
type RentData = { balance: number; nextDue: string | null; rider: { planAmount: number } };
const require = createRequire(import.meta.url);
const tokenSource = readFileSync(new URL('../../packages/shared/src/design/tokens.ts', import.meta.url), 'utf8');
const tokenExports: Record<string, unknown> = {};
runInNewContext(ts.transpileModule(tokenSource, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText,
  { exports: tokenExports, require: (name: string) => {
    if (name === './metrics') return { spacing, touchTarget, typeSize };
    throw new Error(`Unexpected theme dependency ${name}`);
  } });
const schemes = tokenExports.schemes as Record<'light' | 'dark', unknown>;
const radius = tokenExports.radius;
let mode: 'light' | 'dark' = 'light';
const source = readFileSync(new URL('../src/rider/components.tsx', import.meta.url), 'utf8');
const compiled = ts.transpileModule(source, { compilerOptions: {
  module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.ReactJSX,
} }).outputText;
const hosts: Record<string, unknown> = {
  react: require('react'),
  'react-native': { View: 'View' },
  'react-native-paper': {},
  '@expo/vector-icons/MaterialCommunityIcons': {},
  'react-native-safe-area-context': {},
  'expo-router': {},
  '@fleetech/shared/format': { formatDate, rupeesWithSymbol },
  '@fleetech/shared/design/tokens': { radius },
  '@fleetech/shared/design/metrics': { spacing, touchTarget, typeSize },
  '@fleetech/shared/labels': {},
  './workspace': {},
  './serviceAvailability': {},
  '../theme': { useAppTheme: () => ({ colors: schemes[mode] }) },
  '../components/ui': { Label: 'Label', Panel: 'Panel', styles: { row: {} } },
};
const exports: { RentSummary?: (props: { data: RentData }) => Element } = {};
runInNewContext(compiled, { exports, require: (name: string) => {
  if (name === 'react/jsx-runtime') return require(name);
  if (!(name in hosts)) throw new Error(`Unexpected rent card dependency ${name}`);
  return hosts[name];
} });
const RentSummary = exports.RentSummary!;

function elements(node: unknown): Element[] {
  if (Array.isArray(node)) return node.flatMap(elements);
  if (!node || typeof node !== 'object' || !('props' in node)) return [];
  const element = node as Element;
  return [element, ...elements(element.props.children)];
}
function labels(tree: Element) {
  return elements(tree).filter(element => element.type === 'Label').map(element => element.props.children);
}

test('the rent card leads with the amount due while retaining the weekly plan and billing date in both themes', () => {
  for (const theme of ['light', 'dark'] as const) {
    mode = theme;
    const tree = RentSummary({ data: { balance: 75000, nextDue: '2026-12-16', rider: { planAmount: 175000 } } });
    assert.deepEqual(labels(tree), ['Current due', '₹750', 'Weekly rent', '₹1,750', 'Next billing date', '16 Dec 2026']);
    assert.equal(elements(tree).some(element => element.props.label === 'Paid'), false);
  }
});

test('zero due remains zero instead of showing the weekly plan as owed', () => {
  const tree = RentSummary({ data: { balance: 0, nextDue: null, rider: { planAmount: 175000 } } });
  assert.deepEqual(labels(tree), ['Current due', '₹0', 'Weekly rent', '₹1,750', 'Next billing date', 'No scheduled date']);
  assert.equal(elements(tree).some(element => element.props.label === 'Paid'), true);
});

test('a negative balance is labelled credit and keeps its full amount', () => {
  const tree = RentSummary({ data: { balance: -25000, nextDue: null, rider: { planAmount: 175000 } } });
  assert.equal(labels(tree)[0], 'Credit');
  assert.equal(labels(tree)[1], '₹250');
  assert.equal(elements(tree).some(element => element.props.label === 'Paid'), true);
});
