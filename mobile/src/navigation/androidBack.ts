import { createContext, useCallback, useContext, type RefObject } from 'react';
import { Alert, BackHandler } from 'react-native';
import { router, useFocusEffect } from 'expo-router';

export type RiderPath = '/(rider)' | '/(rider)/vehicle' | '/(rider)/service' | '/(rider)/payments' | '/(rider)/profile';
export const RiderHistory = createContext<RefObject<RiderPath[]> | null>(null);

function confirmExit() {
  Alert.alert('Exit FleeTech?', 'Do you want to close the app?', [
    { text: 'Stay', style: 'cancel' },
    { text: 'Exit', style: 'destructive', onPress: () => BackHandler.exitApp() },
  ], { cancelable: true });
}

export function useAndroidBack(handle = confirmExit) {
  useFocusEffect(useCallback(() => {
    const subscription = BackHandler.addEventListener('hardwareBackPress', () => {
      handle();
      return true;
    });
    return () => subscription.remove();
  }, [handle]));
}

// Only links inside a page have a parent. A bottom tab press starts a fresh path.
export function useRiderBack(current: RiderPath, closeDetail?: () => void) {
  const history = useContext(RiderHistory);
  useAndroidBack(() => {
    // A pushed screen owns Back until it is popped.
    if (router.canGoBack()) return router.back();
    if (closeDetail) return closeDetail();
    const parent = history?.current.pop();
    if (parent) router.navigate(parent);
    else confirmExit();
  });
  return (destination: RiderPath) => {
    history?.current.push(current);
    router.navigate(destination);
  };
}

export function leaveRequest() {
  // Use stack removal so the form can intercept Back for unsaved changes.
  if (router.canGoBack()) router.back();
  else router.replace('/(rider)/service');
}
