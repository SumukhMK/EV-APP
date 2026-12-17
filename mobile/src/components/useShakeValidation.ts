import { useEffect, useRef } from 'react';
import { AccessibilityInfo, Animated } from 'react-native';
import { validationShake } from '@fleetech/shared/design/motion';

export function useShakeValidation<K extends string>(fields: readonly K[]) {
  const initialFields = useRef(fields).current;
  const offsets = useRef(Object.fromEntries(initialFields.map(field => [field, new Animated.Value(0)])) as Record<K, Animated.Value>).current;
  const reduceMotion = useRef(true);
  useEffect(() => {
    void AccessibilityInfo.isReduceMotionEnabled().then(value => { reduceMotion.current = value; });
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', value => { reduceMotion.current = value; });
    return () => { subscription.remove(); initialFields.forEach(field => offsets[field].stopAnimation()); };
  }, [initialFields, offsets]);
  return { offsets, shake(field: keyof typeof offsets) {
    if (reduceMotion.current) return;
    offsets[field].setValue(0);
    Animated.sequence(validationShake.offsets.slice(1).map(value => Animated.timing(offsets[field], {
      toValue: value * validationShake.distance, duration: validationShake.durationMs / 5, useNativeDriver: true,
    }))).start();
  } };
}
