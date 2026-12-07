import { IS_LIVE } from './client';
import * as live from './scans.live';
import * as mock from './scans.mock';

/** Which scans module the screens get. Same pattern as riders.ts. */
const impl: typeof mock = IS_LIVE ? { ...mock, ...live } : mock;

export const scanAadhaarFile = impl.scanAadhaarFile;
export const getAadhaarCopyUrl = impl.getAadhaarCopyUrl;
export const parseChassis = impl.parseChassis;
export const scanChassisFile = impl.scanChassisFile;
export const confirmScan = impl.confirmScan;
export const getScanCapabilities = impl.getScanCapabilities;
