import { API, apiFetch } from '../config/api';

export function createPaymentOrder(donationId, token) {
  return apiFetch(`${API.donation}/payments/create-order`, {
    method: 'POST',
    token,
    json: { donationId: Number(donationId) },
  });
}

export function verifyPayment(payload, token) {
  return apiFetch(`${API.donation}/payments/verify`, {
    method: 'POST',
    token,
    json: payload,
  });
}

export function syncPayment(donationId, token) {
  return apiFetch(`${API.donation}/payments/sync/${donationId}`, {
    method: 'POST',
    token,
  });
}

export function getPaymentStatus(donationId, token) {
  return apiFetch(`${API.donation}/payments/${donationId}`, { token });
}
