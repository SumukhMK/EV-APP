/**
 * The assignments module the screens import. It is the live API client; the
 * fixtures in assignments.mock.ts are test doubles only (see vitest.config.ts).
 */
export {
  assignVehicle,
  exchangeVehicle,
  deboardRider,
} from './assignments.live';
