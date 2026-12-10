/**
 * The inspections module the screens import. It is the live API client; the
 * fixtures in inspections.mock.ts are test doubles only (see vitest.config.ts).
 */
export {
  listInspectableVehicles,
  getVehicleServiceHistory,
} from './inspections.live';
