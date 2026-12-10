/**
 * The vehicles module the screens import. It is the live API client; the
 * fixtures in vehicles.mock.ts are test doubles only (see vitest.config.ts).
 */
export {
  listVehicles,
  vehicleFacets,
  vehicleFilterOptions,
  getVehicle,
  createVehicle,
  updateVehicle,
  downloadImportTemplate,
  previewBulkUpload,
  commitBulkUpload,
} from './vehicles.live';
export type { VehicleQuery } from './vehicles.live';
export { deriveMake } from '../vehicleMake';
