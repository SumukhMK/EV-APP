import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';
import { spacing, touchTarget, typeSize } from '../../packages/shared/src/design/metrics.ts';
import * as capsLock from '../src/components/capsLock.ts';

type Element = { type: unknown; props: Record<string, unknown> };
type ButtonProps = { loading?: boolean; icon?: string; children?: string; destructive?: boolean;
  textColor?: string; accessibilityState?: { expanded?: boolean }; onPress?: () => void };

// Exercise the actual TSX wrapper with native hosts replaced by inert elements.
// Node cannot load React Native's platform modules directly.
const nativeIndicator = 'NativeActivityIndicator';
const paperButton = 'PaperButton';
const require = createRequire(import.meta.url);
const source = readFileSync(new URL('../src/components/ui.tsx', import.meta.url), 'utf8');
const compiled = ts.transpileModule(source, { compilerOptions: {
  module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.ReactJSX,
} }).outputText;
const colors = { base: { accent: 'accent', text: 'text' }, status: { bad: { fg: 'bad' } }, neutral: { 600: 'outline' } };
const hosts: Record<string, unknown> = {
  'react-native': { ActivityIndicator: nativeIndicator, StyleSheet: { create: (styles: unknown) => styles } },
  'react-native-paper': { Button: paperButton },
  'react-native-safe-area-context': {},
  '@fleetech/shared/design/tokens': { radius: { md: 8 } },
  '@fleetech/shared/design/metrics': { spacing, touchTarget, typeSize },
  '@fleetech/shared/labels': {}, '@fleetech/shared/api/failure': {},
  '../theme': { useAppTheme: () => ({ colors }) },
  './capsLock': capsLock,
};
const exports: { Button?: (props: ButtonProps) => Element } = {};
runInNewContext(compiled, { exports, require: (name: string) => {
  if (name === 'react/jsx-runtime') return require(name);
  if (!(name in hosts)) throw new Error(`Unexpected component dependency ${name}`);
  return hosts[name];
} });
const Button = exports.Button!;

test('loading buttons with and without icons use exactly one native spinner and retain their label and press handler', () => {
  for (const icon of [undefined, 'download-outline']) {
    const onPress = () => {};
    const element = Button({ loading: true, icon, children: 'Action', onPress });
    assert.equal(element.type, paperButton);
    assert.equal(element.props.loading, false, 'Paper must not render its two-layer spinner');
    const indicator = (element.props.icon as () => Element)();
    assert.equal(indicator.type, nativeIndicator);
    assert.equal(indicator.props.color, colors.base.accent);
    assert.equal(element.props.children, 'Action');
    assert.equal(element.props.onPress, onPress);
    assert.equal((element.props.accessibilityState as { busy: boolean }).busy, true);
  }
});
test('idle buttons restore their original icon and clear the busy announcement', () => {
  const element = Button({ loading: false, icon: 'download-outline', accessibilityState: { expanded: true } });
  assert.equal(element.props.icon, 'download-outline');
  const state = element.props.accessibilityState as { busy: boolean; expanded: boolean };
  assert.equal(state.busy, false);
  assert.equal(state.expanded, true);
  assert.equal(Button({}).props.icon, undefined);
});
test('native button spinners follow custom and destructive button colours', () => {
  for (const props of [{ textColor: 'custom' }, { destructive: true }]) {
    const element = Button({ ...props, loading: true });
    const indicator = (element.props.icon as () => Element)();
    assert.equal(indicator.props.color, element.props.textColor);
  }
});
