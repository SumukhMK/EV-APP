/**
 * The scans module the screens import. It is the live API client; the
 * fixtures in scans.mock.ts are test doubles only (see vitest.config.ts).
 */
export {
  scanAadhaarFile,
  getAadhaarCopyUrl,
  parseChassis,
  scanChassisFile,
  confirmScan,
  getScanCapabilities,
} from './scans.live';
