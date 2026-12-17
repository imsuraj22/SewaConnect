import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import {
  deleteDonation,
  listDonationsByDonor,
  withdrawDonation,
} from '../api/donations';
import { listClaimsByDonor, updateClaimStatus } from '../api/claims';

const TYPE_LABELS = {
  DIRECT_MONETARY: 'Money',
  PACKAGE: 'Support bundle',
  ITEM: 'In-kind item',
};

const STATUS_LABELS = {
  PENDING: 'Pending',
  ACCEPTED: 'Accepted',
  WITHDRAWN: 'Withdrawn',
  NOT_AVAILABLE: 'Not available',
};

const PAYMENT_LABELS = {
  NOT_REQUIRED: 'No payment',
  UNPAID: 'Unpaid',
  INTENT_CREATED: 'Payment started',
  REQUIRES_ACTION: 'Auth required',
  PROCESSING: 'Processing',
  PAID: 'Paid',
  FAILED: 'Payment failed',
  CANCELED: 'Payment canceled',
};

function label(map, key) {
  if (key == null) return '—';
  return map[key] || String(key);
}

function typeBadgeClass(type) {
  if (type === 'DIRECT_MONETARY') return 'badge badge-type-money';
  if (type === 'PACKAGE') return 'badge badge-type-bundle';
  if (type === 'ITEM') return 'badge badge-type-item';
  return 'badge badge-muted';
}

function statusBadgeClass(status) {
  if (status === 'ACCEPTED') return 'badge badge-success';
  if (status === 'PENDING') return 'badge badge-pending';
  if (status === 'WITHDRAWN' || status === 'NOT_AVAILABLE') return 'badge badge-danger';
  return 'badge badge-muted';
}

function paymentBadgeClass(status) {
  if (status === 'PAID') return 'badge badge-success';
  if (status === 'FAILED' || status === 'CANCELED') return 'badge badge-danger';
  if (
    status === 'UNPAID' ||
    status === 'INTENT_CREATED' ||
    status === 'REQUIRES_ACTION' ||
    status === 'PROCESSING'
  ) {
    return 'badge badge-warning';
  }
  return 'badge badge-muted';
}

function cardToneClass(donationStatus, paymentStatus) {
  if (donationStatus === 'ACCEPTED' || paymentStatus === 'PAID') {
    return 'activity-card activity-card--success';
  }
  if (donationStatus === 'WITHDRAWN' || donationStatus === 'NOT_AVAILABLE') {
    return 'activity-card activity-card--danger';
  }
  if (donationStatus === 'PENDING') return 'activity-card activity-card--pending';
  return 'activity-card';
}

export default function MyDonations() {
  const { user, token } = useAuth();
  const [rows, setRows] = useState([]);
  const [claims, setClaims] = useState([]);
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');
  const [busyId, setBusyId] = useState(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    if (!user?.id) return;
    setLoading(true);
    setError('');
    try {
      const [donations, claimRows] = await Promise.all([
        listDonationsByDonor(user.id, token),
        listClaimsByDonor(user.id, token),
      ]);
      setRows(Array.isArray(donations) ? donations : []);
      setClaims(Array.isArray(claimRows) ? claimRows : []);
    } catch (e) {
      setError(e.message || 'Could not load donations');
      setRows([]);
      setClaims([]);
    } finally {
      setLoading(false);
    }
  }, [user?.id, token]);

  useEffect(() => {
    load();
  }, [load]);

  const claimsByDonation = useMemo(() => {
    const map = new Map();
    for (const claim of claims) {
      const key = claim.donationId;
      if (!map.has(key)) map.set(key, []);
      map.get(key).push(claim);
    }
    return map;
  }, [claims]);

  async function onAcceptClaim(claimId) {
    setError('');
    setStatus('');
    setBusyId(`accept-${claimId}`);
    try {
      await updateClaimStatus(claimId, 'ACCEPTED', token);
      setStatus('Claim accepted. This donation is now linked to that organization.');
      await load();
    } catch (e) {
      setError(e.message || 'Could not accept claim');
    } finally {
      setBusyId(null);
    }
  }

  async function onDeclineClaim(claimId) {
    setError('');
    setStatus('');
    setBusyId(`decline-${claimId}`);
    try {
      await updateClaimStatus(claimId, 'NOT_AVAILABLE', token);
      setStatus('Claim declined.');
      await load();
    } catch (e) {
      setError(e.message || 'Could not decline claim');
    } finally {
      setBusyId(null);
    }
  }

  async function onWithdrawDonation(donationId) {
    setError('');
    setStatus('');
    setBusyId(`withdraw-donation-${donationId}`);
    try {
      await withdrawDonation(donationId, token);
      setStatus('Donation withdrawn. Open claims on it were closed.');
      await load();
    } catch (e) {
      setError(e.message || 'Could not withdraw donation');
    } finally {
      setBusyId(null);
    }
  }

  async function onDeleteDonation(donation) {
    const labelText = donation.itemName
      ? donation.itemName
      : `donation #${donation.id}`;
    if (
      !window.confirm(
        `Remove ${labelText} from your list? This cannot be undone.`
      )
    ) {
      return;
    }
    setError('');
    setStatus('');
    setBusyId(`delete-donation-${donation.id}`);
    try {
      await deleteDonation(donation.id, token);
      setStatus(`Removed donation #${donation.id} from your list.`);
      await load();
    } catch (e) {
      setError(e.message || 'Could not delete donation');
    } finally {
      setBusyId(null);
    }
  }

  return (
    <div className="container list-page">
      <header className="list-page-header">
        <h1>My donations</h1>
        <p className="muted">
          Track what you offered, withdraw a pending gift if plans change, and
          respond to NGO claim requests. Use Remove to clear withdrawn, canceled,
          or finished gifts from this list.
        </p>
      </header>
      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}
      {status && (
        <p className="alert alert-info" role="status">
          {status}
        </p>
      )}

      {loading ? (
        <p className="muted">Loading…</p>
      ) : rows.length === 0 && !error ? (
        <p className="empty-state">You have not recorded any donations yet.</p>
      ) : (
        <ul className="activity-list">
          {rows.map((d) => {
            const donationClaims = (claimsByDonation.get(d.id) || [])
              .slice()
              .sort((a, b) => (b.id || 0) - (a.id || 0));
            const pendingClaims = donationClaims.filter((c) => c.status === 'PENDING');
            const canWithdraw =
              d.donationStatus === 'PENDING' && d.paymentStatus !== 'PAID';
            const canResumePay =
              d.donationStatus === 'PENDING' &&
              (d.donationType === 'DIRECT_MONETARY' || d.donationType === 'PACKAGE') &&
              d.paymentStatus !== 'PAID' &&
              d.paymentStatus !== 'NOT_REQUIRED';
            // Hide only unsettled paid+pending gifts (must withdraw/accept first)
            const canDelete = !(
              d.donationStatus === 'PENDING' && d.paymentStatus === 'PAID'
            );

            return (
              <li
                key={d.id}
                className={`card ${cardToneClass(d.donationStatus, d.paymentStatus)}`}
              >
                <div className="activity-card-top">
                  <div>
                    <div className="activity-card-title">
                      <strong>Donation #{d.id}</strong>
                      <span className={typeBadgeClass(d.donationType)}>
                        {label(TYPE_LABELS, d.donationType)}
                      </span>
                      <span className={statusBadgeClass(d.donationStatus)}>
                        {label(STATUS_LABELS, d.donationStatus)}
                      </span>
                      <span className={paymentBadgeClass(d.paymentStatus)}>
                        {label(PAYMENT_LABELS, d.paymentStatus)}
                      </span>
                    </div>
                    <ul className="activity-meta">
                      <li>
                        Organization <span>{d.ngoId ?? '—'}</span>
                      </li>
                      <li>
                        Bundle <span>{d.packageId ?? '—'}</span>
                      </li>
                      {d.amount != null && (
                        <li>
                          Amount{' '}
                          <span>
                            {`${d.amount} ${d.currency || ''}`.trim()}
                          </span>
                        </li>
                      )}
                      {d.itemName && (
                        <li>
                          Item <span>{d.itemName}</span>
                        </li>
                      )}
                      {d.createdAt && (
                        <li>
                          Recorded <span>{d.createdAt}</span>
                        </li>
                      )}
                    </ul>
                    {d.itemDescription && (
                      <p className="small muted" style={{ margin: '0.45rem 0 0' }}>
                        {d.itemDescription}
                      </p>
                    )}
                  </div>
                  <div className="activity-actions">
                    {canResumePay && (
                      <Link
                        className="btn btn-primary"
                        to={`/donate?payDonationId=${d.id}`}
                      >
                        Complete payment
                      </Link>
                    )}
                    {canWithdraw && (
                      <button
                        type="button"
                        className="btn btn-outline"
                        disabled={busyId === `withdraw-donation-${d.id}`}
                        onClick={() => onWithdrawDonation(d.id)}
                      >
                        {busyId === `withdraw-donation-${d.id}`
                          ? 'Withdrawing…'
                          : 'Withdraw donation'}
                      </button>
                    )}
                    {canDelete && (
                      <button
                        type="button"
                        className="btn btn-danger-ghost"
                        disabled={busyId === `delete-donation-${d.id}`}
                        onClick={() => onDeleteDonation(d)}
                      >
                        {busyId === `delete-donation-${d.id}`
                          ? 'Removing…'
                          : 'Remove'}
                      </button>
                    )}
                  </div>
                </div>

                {donationClaims.length > 0 && (
                  <div className="claim-panel">
                    <p className="claim-panel-title">Claim requests</p>
                    <ul style={{ listStyle: 'none', padding: 0, margin: 0 }}>
                      {donationClaims.map((c) => (
                        <li key={c.id} className="claim-row">
                          <span className="small">
                            Claim #{c.id} · NGO ref {c.ngoId} ·{' '}
                            <span className={statusBadgeClass(c.status)}>
                              {label(STATUS_LABELS, c.status)}
                            </span>
                            {c.createdAt ? ` · ${c.createdAt}` : ''}
                          </span>
                          {c.status === 'PENDING' && d.donationStatus === 'PENDING' && (
                            <div className="activity-actions" style={{ marginTop: '0.5rem' }}>
                              {d.donationType === 'ITEM' ||
                              (c.pickupStatus &&
                                c.pickupStatus !== 'NONE' &&
                                c.pickupStatus !== 'RELEASED') ? (
                                <>
                                  <span
                                    className={
                                      c.pickupStatus === 'COLLECTED'
                                        ? 'badge badge-success'
                                        : c.pickupStatus === 'SCHEDULED'
                                          ? 'badge badge-info'
                                          : 'badge badge-warning'
                                    }
                                  >
                                    Pickup: {c.pickupStatus || '—'}
                                  </span>
                                  {(c.pickupStatus === 'AWAITING_DATES' ||
                                    !c.pickupStatus ||
                                    c.pickupStatus === 'NONE') && (
                                    <Link
                                      className="btn btn-primary"
                                      to={`/my-donations/pickup/${c.id}`}
                                    >
                                      Offer 3 pickup dates
                                    </Link>
                                  )}
                                  {c.pickupStatus === 'DATES_OFFERED' && (
                                    <span className="small muted">
                                      Waiting for NGO to pick one of your dates
                                    </span>
                                  )}
                                  {c.pickupStatus === 'SCHEDULED' && (
                                    <span className="small">
                                      Pickup on <strong>{c.scheduledPickupDate}</strong>
                                      . When the NGO generates an OTP it is emailed to you —
                                      tell them the code at the door.
                                    </span>
                                  )}
                                  {c.pickupStatus === 'COLLECTED' && (
                                    <span className="small">
                                      Collected — thank you for donating.
                                    </span>
                                  )}
                                  {c.pickupStatus !== 'COLLECTED' && (
                                    <button
                                      type="button"
                                      className="btn btn-danger-ghost"
                                      disabled={busyId === `decline-${c.id}`}
                                      onClick={() => onDeclineClaim(c.id)}
                                    >
                                      {busyId === `decline-${c.id}`
                                        ? 'Declining…'
                                        : 'Decline claim'}
                                    </button>
                                  )}
                                </>
                              ) : (
                                <>
                                  <button
                                    type="button"
                                    className="btn btn-primary"
                                    disabled={busyId === `accept-${c.id}`}
                                    onClick={() => onAcceptClaim(c.id)}
                                  >
                                    {busyId === `accept-${c.id}`
                                      ? 'Accepting…'
                                      : 'Accept claim'}
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-danger-ghost"
                                    disabled={busyId === `decline-${c.id}`}
                                    onClick={() => onDeclineClaim(c.id)}
                                  >
                                    {busyId === `decline-${c.id}`
                                      ? 'Declining…'
                                      : 'Decline'}
                                  </button>
                                </>
                              )}
                            </div>
                          )}
                        </li>
                      ))}
                    </ul>
                    {pendingClaims.length === 0 &&
                      d.donationStatus === 'PENDING' &&
                      donationClaims.length > 0 && (
                        <p className="small muted" style={{ marginTop: '0.35rem' }}>
                          No open claims waiting on this donation.
                        </p>
                      )}
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
