import type { VehicleState } from '@fleetech/shared/types';

/** `state` is reserved by React Navigation; resource filters use their own name. */
export function vehicleListLink(state?: VehicleState) {
  return {
    pathname: '/(staff)/vehicles' as const,
    params: state ? { vehicleState: state } : {},
  };
}
