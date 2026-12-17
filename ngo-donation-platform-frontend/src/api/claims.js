import { API, apiFetch } from '../config/api';

/**
 * NGO creates a claim via ngo-service (approved-NGO check + sync donation-service create).
 */
export function createClaimRequest(donationId, token) {
  return apiFetch(`${API.ngo}/api/ngos/claim-request`, {
    method: 'POST',
    token,
    json: {
      donationId: Number(donationId),
    },
  });
}

export function listClaimsByNgo(ngoId, token) {
  return apiFetch(`${API.donation}/claims/ngo/${ngoId}`, { token });
}

export function listClaimsByDonor(donorId, token) {
  return apiFetch(`${API.donation}/claims/donor/${donorId}`, { token });
}

export function listClaimsByDonation(donationId, token) {
  return apiFetch(`${API.donation}/claims/donation/${donationId}`, { token });
}

export function getClaim(claimId, token) {
  return apiFetch(`${API.donation}/claims/${claimId}`, { token });
}

/** Donor accepts or declines a claim. status: ACCEPTED | NOT_AVAILABLE */
export function updateClaimStatus(claimId, status, token) {
  const params = new URLSearchParams({ status });
  return apiFetch(`${API.donation}/claims/${claimId}/status?${params}`, {
    method: 'PUT',
    token,
  });
}

/** NGO withdraws their pending claim. */
export function withdrawClaim(claimId, ngoId, token) {
  const params = new URLSearchParams({ ngoId: String(ngoId) });
  return apiFetch(`${API.donation}/claims/${claimId}/withdraw?${params}`, {
    method: 'PUT',
    token,
  });
}

/** Donor offers exactly 3 pickup dates (ISO date strings). */
export function offerPickupDates(claimId, dates, token) {
  return apiFetch(`${API.donation}/claims/${claimId}/pickup-dates`, {
    method: 'POST',
    token,
    json: { dates },
  });
}

/** NGO selects one of the three offered dates. */
export function schedulePickup(claimId, scheduledDate, token) {
  return apiFetch(`${API.donation}/claims/${claimId}/schedule-pickup`, {
    method: 'POST',
    token,
    json: { scheduledDate },
  });
}

/** NGO generates a one-time pickup OTP (emailed to donor; code not returned). */
export function generatePickupOtp(claimId, token) {
  return apiFetch(`${API.donation}/claims/${claimId}/pickup-otp`, {
    method: 'POST',
    token,
  });
}

/** NGO enters the donor's OTP to mark the item collected. */
export function verifyPickupOtp(claimId, otp, token) {
  return apiFetch(`${API.donation}/claims/${claimId}/verify-pickup-otp`, {
    method: 'POST',
    token,
    json: { otp },
  });
}
