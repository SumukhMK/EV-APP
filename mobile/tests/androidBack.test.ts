import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';

const code = ts.transpileModule(readFileSync(new URL('../src/navigation/androidBack.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText;

function setup(canGoBack = false) {
  const actions: string[] = [];
  const history = { current: [] as string[] };
  let handler: (() => boolean) | undefined;
  let exit: (() => void) | undefined;
  let blur: () => void;
  const hosts: Record<string, unknown> = {
    react: { createContext: () => history, useContext: () => history, useCallback: (fn: unknown) => fn },
    'expo-router': {
      useFocusEffect: (effect: () => () => void) => { blur = effect(); },
      router: { navigate: (path: string) => actions.push(path), canGoBack: () => canGoBack,
        back: () => actions.push('pop'), replace: (path: string) => actions.push(path) },
    },
    'react-native': {
      BackHandler: { exitApp: () => actions.push('exit'), addEventListener(event: string, fn: () => boolean) {
        assert.equal(event, 'hardwareBackPress');
        handler = fn;
        return { remove: () => { handler = undefined; } };
      } },
      Alert: { alert(title: string, _: string, buttons: { text: string; style?: string; onPress?: () => void }[]) {
        actions.push(title);
        assert.equal(buttons[0].style, 'cancel');
        exit = buttons.find(button => button.text === 'Exit')?.onPress;
      } },
    },
  };
  const hooks = {} as typeof import('../src/navigation/androidBack');
  runInNewContext(code, { exports: hooks, require: (key: string) => hosts[key] });
  return { hooks, actions, confirm: () => exit!(), back() {
    assert.equal(handler?.(), true);
    blur();
    assert.equal(handler, undefined);
  } };
}

test('sign-in and all five directly selected tabs consume Back until Exit is confirmed', () => {
  for (const page of [null, '/(rider)', '/(rider)/vehicle', '/(rider)/service', '/(rider)/payments', '/(rider)/profile'] as const) {
    const app = setup();
    if (page) app.hooks.useRiderBack(page);
    else app.hooks.useAndroidBack();
    app.back();
    assert.deepEqual(app.actions, ['Exit FleeTech?']);
    app.confirm();
    assert.deepEqual(app.actions, ['Exit FleeTech?', 'exit']);
  }
});

test('nested shortcuts return through Profile to Home after closing details', () => {
  for (const page of ['/(rider)/service', '/(rider)/payments'] as const) {
    const { hooks, actions, back } = setup();
    hooks.useRiderBack('/(rider)')('/(rider)/profile');
    hooks.useRiderBack('/(rider)/profile')(page);
    hooks.useRiderBack(page, () => actions.push('close'));
    back();
    hooks.useRiderBack(page);
    back();
    hooks.useRiderBack('/(rider)/profile');
    back();
    hooks.useRiderBack('/(rider)');
    back();
    assert.deepEqual(actions, ['/(rider)/profile', page, 'close', '/(rider)/profile', '/(rider)', 'Exit FleeTech?']);
  }
});

test('a pushed screen pops before the tab history is walked', () => {
  const { hooks, actions, back } = setup(true);
  hooks.useRiderBack('/(rider)')('/(rider)/profile');
  hooks.useRiderBack('/(rider)/profile');
  back();
  assert.deepEqual(actions, ['/(rider)/profile', 'pop']);
});

test('requests pop to the caller and standalone links fall back to Service', () => {
  for (const stacked of [true, false]) {
    const { hooks, actions, back } = setup(stacked);
    hooks.useAndroidBack(hooks.leaveRequest);
    back();
    assert.deepEqual(actions, [stacked ? 'pop' : '/(rider)/service']);
  }
});
