import { useEffect, useRef } from 'react';
import { AccessibilityInfo, Animated } from 'react-native';
import { validationShake } from '@fleetech/shared/design/motion';

export function useShakeValidation() {
  const offsets = useRef({ email: new Animated.Value(0), password: new Animated.Value(0) }).current;
  const reduceMotion = useRef(true);
  useEffect(() => {
    void AccessibilityInfo.isReduceMotionEnabled().then(value => { reduceMotion.current = value; });
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', value => { reduceMotion.current = value; });
    return () => { subscription.remove(); offsets.email.stopAnimation(); offsets.password.stopAnimation(); };
  }, [offsets]);
  return { offsets, shake(field: keyof typeof offsets) {
    if (reduceMotion.current) return;
    offsets[field].setValue(0);
    Animated.sequence(validationShake.offsets.slice(1).map(value => Animated.timing(offsets[field], {
      toValue: value * validationShake.distance, duration: validationShake.durationMs / 5, useNativeDriver: true,
    }))).start();
  } };
}
