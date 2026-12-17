import { API, apiFetch, getStoredToken } from '../config/api';

/**
 * @param {object} donation - fields for Donation entity (no images)
 * @param {File[]} imageFiles
 */
export async function createDonation(donation, imageFiles) {
  const token = getStoredToken();
  const fd = new FormData();
  fd.append(
    'donation',
    new Blob([JSON.stringify(donation)], { type: 'application/json' })
  );
  if (imageFiles?.length) {
    imageFiles.forEach((f) => fd.append('images', f));
  }

  const res = await fetch(`${API.donation}/donations`, {
    method: 'POST',
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    body: fd,
  });
  if (!res.ok) {
    let detail = res.statusText;
    try {
      detail = await res.text();
    } catch {
      /* ignore */
    }
    const err = new Error(detail || `HTTP ${res.status}`);
    err.status = res.status;
    throw err;
  }
  return res.json();
}

export function listDonationsByDonor(donorId, token) {
  return apiFetch(`${API.donation}/donations/donor/${donorId}`, { token });
}

export function getDonation(donationId, token) {
  return apiFetch(`${API.donation}/donations/${donationId}`, { token });
}

export function listDonationsByNgo(ngoId, token) {
  return apiFetch(`${API.donation}/donations/ngo/${ngoId}`, { token });
}

/**
 * Donor withdraws a pending donation.
 */
export function withdrawDonation(donationId, token) {
  const params = new URLSearchParams({ status: 'WITHDRAWN' });
  return apiFetch(`${API.donation}/donations/${donationId}/status?${params}`, {
    method: 'PATCH',
    token,
  });
}

/** Donor removes a donation from their list (and its claim rows). */
export function deleteDonation(donationId, token) {
  return apiFetch(`${API.donation}/donations/${donationId}`, {
    method: 'DELETE',
    token,
  });
}

/**
 * NGO accepts or marks a directed donation not available.
 * Goes through ngo-service so ngoId is bound server-side.
 */
export function updateNgoDonationStatus(donationId, status, token) {
  const params = new URLSearchParams({ status });
  return apiFetch(`${API.ngo}/api/ngos/donations/${donationId}/status?${params}`, {
    method: 'PATCH',
    token,
  });
}
