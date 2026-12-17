package com.service;

import com.entity.NGO;
import com.entity.NGOStatus;
import com.exceptions.AccessForbiddenException;
import com.exceptions.EntityNotFoundException;

public final class NgoAccessControl {

    private NgoAccessControl() {
    }

    public static void assertOwner(NGO ngo, Long userId) {
        if (userId == null || !userId.equals(ngo.getUserId())) {
            throw new AccessForbiddenException("You can only manage your own organization profile");
        }
    }

    /** Profile fields may be edited while pending or after approval (not during admin review). */
    public static void assertProfileEditable(NGO ngo) {
        NGOStatus status = ngo.getStatus();
        if (status != NGOStatus.PENDING && status != NGOStatus.APPROVED) {
            throw new AccessForbiddenException(
                    "Your profile is locked while it is under review or after a decision. Contact support if you need changes.");
        }
    }

    /** Verification documents may be uploaded only before the first admin review. */
    public static void assertDocumentsEditable(NGO ngo) {
        if (ngo.getStatus() != NGOStatus.PENDING) {
            throw new AccessForbiddenException(
                    "Verification documents can only be uploaded while your profile is still pending review.");
        }
    }

    public static void assertApproved(NGO ngo) {
        if (ngo.getStatus() != NGOStatus.APPROVED) {
            throw new AccessForbiddenException(
                    "Your organization must be approved by an administrator before you can use this feature.");
        }
    }

    public static NGO requireNgo(NGO ngo, Long ngoId) {
        if (ngo == null) {
            throw new EntityNotFoundException("NGO not found with id " + ngoId);
        }
        return ngo;
    }
}
