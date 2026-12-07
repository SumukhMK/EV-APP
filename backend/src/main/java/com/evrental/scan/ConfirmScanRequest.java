package com.evrental.scan;

import java.util.List;
import java.util.UUID;

/**
 * Sent by the web once the rider or vehicle the scan pre-filled has been saved.
 *
 * @param riderId set for an Aadhaar scan; exactly one of the two ids is given
 * @param vehicleId set for a chassis scan
 * @param editedFields names of pre-filled fields staff changed before saving;
 *     names only, so accuracy can be measured without keeping what was typed
 */
public record ConfirmScanRequest(UUID riderId, UUID vehicleId, List<String> editedFields) {}
