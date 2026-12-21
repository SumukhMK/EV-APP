import { createVehiclesApi } from '../../../../../packages/shared/src/api/vehicles';
import { request, downloadFile } from './client';
export * from '../../../../../packages/shared/src/api/vehicles';
export const { listVehicles, vehicleFacets, vehicleFilterOptions, getVehicle, createVehicle, updateVehicle, downloadImportTemplate, previewBulkUpload, commitBulkUpload } = createVehiclesApi({ request, downloadFile });
