package com.evrental.scan;

import java.util.List;

/**
 * Sent by the web once the rider or vehicle the scan pre-filled has been saved.
 *
 * <p>The ids are the public codes the API returns for the record (a rider's
 * code, a vehicle's registry id), because those are the only ids the web ever
 * sees. The scan log resolves them to the internal ids it stores.
 *
 * @param riderId the rider code, for an Aadhaar scan; exactly one of the two is given
 * @param vehicleId the vehicle registry id, for a chassis scan
 * @param editedFields names of pre-filled fields staff changed before saving;
 *     names only, so accuracy can be measured without keeping what was typed
 */
public record ConfirmScanRequest(String riderId, String vehicleId, List<String> editedFields) {

    /** Longer than any rider code or registry id (the registry column is 20). */
    public static final int CODE_MAX = 20;
}
