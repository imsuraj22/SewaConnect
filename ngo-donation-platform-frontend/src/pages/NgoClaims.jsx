import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { findNgoForUser } from '../api/ngos';
import { listDonationsByNgo, updateNgoDonationStatus } from '../api/donations';
import {
  createClaimRequest,
  generatePickupOtp,
  listClaimsByNgo,
  schedulePickup,
  verifyPickupOtp,
  withdrawClaim,
} from '../api/claims';

const DONATION_TYPE_LABELS = {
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

function pickupBadgeClass(status) {
  if (status === 'COLLECTED') return 'badge badge-success';
  if (status === 'SCHEDULED' || status === 'DATES_OFFERED') return 'badge badge-info';
  if (status === 'RELEASED') return 'badge badge-muted';
  if (status === 'AWAITING_DATES') return 'badge badge-warning';
  return 'badge badge-muted';
}

function claimCardTone(status, pickupStatus) {
  if (status === 'ACCEPTED' || pickupStatus === 'COLLECTED') {
    return 'activity-card activity-card--success';
  }
  if (status === 'WITHDRAWN' || status === 'NOT_AVAILABLE') {
    return 'activity-card activity-card--danger';
  }
  if (pickupStatus === 'SCHEDULED' || pickupStatus === 'DATES_OFFERED') {
    return 'activity-card activity-card--info';
  }
  if (status === 'PENDING') return 'activity-card activity-card--pending';
  return 'activity-card';
}

/** Normalize LocalDate from API (ISO string or [y,m,d] array). */
function formatPickupDate(d) {
  if (d == null || d === '') return '';
  if (typeof d === 'string') return d.slice(0, 10);
  if (Array.isArray(d) && d.length >= 3) {
    return `${d[0]}-${String(d[1]).padStart(2, '0')}-${String(d[2]).padStart(2, '0')}`;
  }
  return String(d);
}

export default function NgoClaims() {
  const { user, token, hasRole } = useAuth();
  const [ngo, setNgo] = useState(null);
  const [donations, setDonations] = useState([]);
  const [claims, setClaims] = useState([]);
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState(null);
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');
  const [otpByClaim, setOtpByClaim] = useState({});

  const load = useCallback(async () => {
    if (!user?.id || !token) return;
    setLoading(true);
    setError('');
    try {
      const n = await findNgoForUser(user.id, token);
      setNgo(n);
      if (!n?.id) {
        setDonations([]);
        setClaims([]);
        return;
      }
      const statusUpper = String(n.ngoStatus || '').toUpperCase();
      if (statusUpper !== 'APPROVED') {
        setDonations([]);
        setClaims([]);
        return;
      }
      const [d, c] = await Promise.all([
        listDonationsByNgo(n.id, token),
        listClaimsByNgo(n.id, token),
      ]);
      setDonations(Array.isArray(d) ? d : []);
      setClaims(Array.isArray(c) ? c : []);
    } catch (e) {
      setError(e.message || 'Could not load claims');
      setDonations([]);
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

  const myOpenClaimFor = useCallback(
    (donationId) => {
      const list = claimsByDonation.get(donationId) || [];
      return list.find(
        (c) =>
          Number(c.ngoId) === Number(ngo?.id) &&
          (c.status === 'PENDING' || c.status === 'ACCEPTED')
      );
    },
    [claimsByDonation, ngo?.id]
  );

  async function onClaim(donationId) {
    setError('');
    setStatus('');
    setBusyId(`claim-${donationId}`);
    try {
      await createClaimRequest(donationId, token);
      setStatus(
        'Claim recorded. The donor was asked to offer 3 pickup dates (email + My donations).'
      );
      await load();
    } catch (e) {
      setError(e.message || 'Could not create claim');
    } finally {
      setBusyId(null);
    }
  }

  async function onSchedulePickup(claimId, scheduledDate) {
    setError('');
    setStatus('');
    setBusyId(`schedule-${claimId}`);
    try {
      await schedulePickup(claimId, scheduledDate, token);
      setStatus(`Pickup scheduled for ${scheduledDate}.`);
      await load();
    } catch (e) {
      setError(e.message || 'Could not schedule pickup');
    } finally {
      setBusyId(null);
    }
  }

  async function onGenerateOtp(claimId) {
    setError('');
    setStatus('');
    setBusyId(`otp-gen-${claimId}`);
    try {
      await generatePickupOtp(claimId, token);
      setStatus(
        'Pickup OTP sent to the donor’s email. Ask them for the code at the door.'
      );
      await load();
    } catch (e) {
      setError(e.message || 'Could not generate pickup OTP');
    } finally {
      setBusyId(null);
    }
  }

  async function onVerifyOtp(claimId) {
    const otp = String(otpByClaim[claimId] || '').replace(/\D/g, '');
    if (!otp) {
      setError('Enter the pickup OTP from the donor.');
      return;
    }
    if (otp.length !== 6) {
      setError('Pickup OTP must be 6 digits.');
      return;
    }
    setError('');
    setStatus('');
    setBusyId(`otp-verify-${claimId}`);
    try {
      await verifyPickupOtp(claimId, otp, token);
      setStatus('Item marked collected. It is no longer available to other NGOs.');
      setOtpByClaim((prev) => {
        const next = { ...prev };
        delete next[claimId];
        return next;
      });
      await load();
    } catch (e) {
      setError(e.message || 'Could not verify pickup OTP');
    } finally {
      setBusyId(null);
    }
  }

  async function onWithdrawClaim(claimId) {
    if (!ngo?.id) return;
    setError('');
    setStatus('');
    setBusyId(`withdraw-${claimId}`);
    try {
      await withdrawClaim(claimId, ngo.id, token);
      setStatus('Claim withdrawn.');
      await load();
    } catch (e) {
      setError(e.message || 'Could not withdraw claim');
    } finally {
      setBusyId(null);
    }
  }

  async function onAcceptDonation(donationId) {
    setError('');
    setStatus('');
    setBusyId(`accept-donation-${donationId}`);
    try {
      await updateNgoDonationStatus(donationId, 'ACCEPTED', token);
      setStatus('Donation accepted. It is now marked claimed for your organization.');
      await load();
    } catch (e) {
      setError(e.message || 'Could not accept donation');
    } finally {
      setBusyId(null);
    }
  }

  if (!user) return null;

  if (!hasRole('NGO')) {
    return (
      <div className="container" style={{ padding: '2rem 0 3rem' }}>
        <h1>Donation claims</h1>
        <p className="alert alert-error" role="alert">
          Only NGO accounts can claim donations.
        </p>
      </div>
    );
  }

  if (loading) {
    return (
      <div className="container" style={{ padding: '2rem 0' }}>
        <p className="muted">Loading claims…</p>
      </div>
    );
  }

  const statusUpper = String(ngo?.ngoStatus || '').toUpperCase();
  const isApproved = statusUpper === 'APPROVED';

  if (!ngo) {
    return (
      <div className="container" style={{ padding: '2rem 0 3rem' }}>
        <h1>Donation claims</h1>
        <p className="alert alert-error" role="alert">
          {error || 'Could not load your organization profile.'}
        </p>
        <Link className="btn btn-primary" to="/ngo-dashboard">
          Open NGO workspace
        </Link>
      </div>
    );
  }

  if (!isApproved) {
    return (
      <div className="container" style={{ padding: '2rem 0 3rem' }}>
        <h1>Donation claims</h1>
        <p className="muted">
          Claims unlock after your organization is approved. Current status:{' '}
          <strong>{statusUpper || 'unknown'}</strong>.
        </p>
        <Link className="btn btn-primary" to="/ngo-dashboard">
          Complete workspace
        </Link>
      </div>
    );
  }

  return (
    <div className="container list-page">
      <header className="list-page-header">
        <h1>Donations &amp; claims</h1>
        <p className="muted">
          Paid money and support bundles directed to you: accept. Open in-kind items
          (and items sent to your organization): request a claim. Once claimed or
          accepted, the gift leaves other NGOs’ lists.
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
      {ngo?.itemClaimBanned && (
        <p className="alert alert-error" role="alert">
          In-kind item claims are blocked after 2 consecutive pickup no-shows.
          Money and support bundles still work. An admin can clear this ban.
        </p>
      )}
      {!ngo?.itemClaimBanned &&
        Number(ngo?.consecutiveItemNoShowCount) > 0 && (
          <p className="alert alert-info" role="status">
            Pickup no-show streak: {ngo.consecutiveItemNoShowCount}/2
            {Number(ngo.consecutiveItemNoShowCount) === 1
              ? ' — one more consecutive no-show will block new item claims.'
              : '.'}
          </p>
        )}

      <section className="list-page-section">
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'flex-start',
            gap: '1rem',
            flexWrap: 'wrap',
          }}
        >
          <div>
            <h2>Open gifts you can act on</h2>
            <p className="small muted" style={{ margin: 0, maxWidth: '62ch' }}>
              Includes gifts directed to your organization and open in-kind items from
              any donor. Paid money/bundles: Accept. In-kind: Request claim. Unpaid,
              withdrawn, already claimed, and items locked by another NGO are hidden.
            </p>
          </div>
          <button type="button" className="btn btn-outline" onClick={load}>
            Refresh
          </button>
        </div>
        {(() => {
          // Only show gifts the NGO can act on: paid money/bundles, or in-kind items.
          // Hide unpaid, payment-in-progress, canceled, and withdrawn.
          const visibleDonations = donations.filter((d) => {
            // Only open gifts; claimed/accepted/declined/withdrawn leave the queue
            if (d.donationStatus !== 'PENDING') return false;
            if (d.claimed) return false;
            const isInKind =
              d.donationType === 'ITEM' || d.paymentStatus === 'NOT_REQUIRED';
            const isPaidMoney = d.paymentStatus === 'PAID';
            return isInKind || isPaidMoney;
          });
          if (visibleDonations.length === 0) {
            return (
              <p className="empty-state" style={{ marginTop: '1rem' }}>
                No open paid or in-kind donations for your organization.
                Unpaid, withdrawn, and already claimed gifts are hidden.
              </p>
            );
          }
          return (
          <ul className="activity-list">
            {visibleDonations.map((d) => {
              const openClaim = myOpenClaimFor(d.id);
              const isPending = d.donationStatus === 'PENDING';
              const isPaidOrInKind =
                d.paymentStatus === 'PAID' ||
                d.paymentStatus === 'NOT_REQUIRED' ||
                d.donationType === 'ITEM';
              // Money/bundle already paid → Accept only (no claim handshake).
              // In-kind items → Request claim so donor can confirm among NGOs.
              const isMoneyOrBundle =
                d.donationType === 'DIRECT_MONETARY' || d.donationType === 'PACKAGE';
              const isItem = d.donationType === 'ITEM';
              const canAccept =
                isPending && !d.claimed && isPaidOrInKind && isMoneyOrBundle;
              const activePickup =
                openClaim &&
                (openClaim.pickupStatus === 'AWAITING_DATES' ||
                  openClaim.pickupStatus === 'DATES_OFFERED' ||
                  openClaim.pickupStatus === 'SCHEDULED' ||
                  openClaim.pickupStatus === 'COLLECTED');
              const itemClaimBanned = Boolean(ngo?.itemClaimBanned);
              const canClaim =
                isPending &&
                !d.claimed &&
                !openClaim &&
                isPaidOrInKind &&
                isItem &&
                !itemClaimBanned;
              const pendingMine = openClaim?.status === 'PENDING';

              return (
                <li key={d.id} className="card activity-card activity-card--pending">
                  <div className="activity-card-top">
                    <div>
                      <div className="activity-card-title">
                        <strong>Donation #{d.id}</strong>
                        <span className={typeBadgeClass(d.donationType)}>
                          {label(DONATION_TYPE_LABELS, d.donationType)}
                        </span>
                        <span className={statusBadgeClass(d.donationStatus)}>
                          {label(STATUS_LABELS, d.donationStatus)}
                        </span>
                        <span className={paymentBadgeClass(d.paymentStatus)}>
                          {label(PAYMENT_LABELS, d.paymentStatus)}
                        </span>
                        {d.claimed && (
                          <span className="badge badge-success">Claimed</span>
                        )}
                        {activePickup && (
                          <span className={pickupBadgeClass(openClaim.pickupStatus)}>
                            Pickup: {openClaim.pickupStatus}
                          </span>
                        )}
                      </div>
                      <ul className="activity-meta">
                        <li>
                          Donor <span>{d.donorId ?? '—'}</span>
                        </li>
                        {d.amount != null ? (
                          <li>
                            Amount{' '}
                            <span>{`${d.amount} ${d.currency || ''}`.trim()}</span>
                          </li>
                        ) : (
                          d.itemName && (
                            <li>
                              Item <span>{d.itemName}</span>
                            </li>
                          )
                        )}
                      </ul>
                      {openClaim && (
                        <p className="small" style={{ margin: '0.45rem 0 0' }}>
                          Your claim #{openClaim.id}:{' '}
                          <span className={statusBadgeClass(openClaim.status)}>
                            {label(STATUS_LABELS, openClaim.status)}
                          </span>
                          {openClaim.pickupStatus === 'AWAITING_DATES' &&
                            ' · waiting for donor dates'}
                          {openClaim.pickupStatus === 'DATES_OFFERED' &&
                            ' · pick a date below in claim list'}
                          {openClaim.scheduledPickupDate &&
                            ` · pickup ${formatPickupDate(openClaim.scheduledPickupDate)}`}
                        </p>
                      )}
                    </div>
                    <div className="activity-actions">
                      {canAccept && (
                        <button
                          type="button"
                          className="btn btn-primary"
                          disabled={busyId === `accept-donation-${d.id}`}
                          onClick={() => onAcceptDonation(d.id)}
                        >
                          {busyId === `accept-donation-${d.id}`
                            ? 'Accepting…'
                            : 'Accept donation'}
                        </button>
                      )}
                      {canClaim && (
                        <button
                          type="button"
                          className="btn btn-outline"
                          disabled={busyId === `claim-${d.id}`}
                          onClick={() => onClaim(d.id)}
                        >
                          {busyId === `claim-${d.id}` ? 'Claiming…' : 'Request claim'}
                        </button>
                      )}
                      {isItem &&
                        isPending &&
                        !d.claimed &&
                        !openClaim &&
                        itemClaimBanned && (
                          <span className="badge badge-danger">
                            Item claims blocked (no-show ban)
                          </span>
                        )}
                      {pendingMine && (
                        <button
                          type="button"
                          className="btn btn-danger-ghost"
                          disabled={busyId === `withdraw-${openClaim.id}`}
                          onClick={() => onWithdrawClaim(openClaim.id)}
                        >
                          {busyId === `withdraw-${openClaim.id}`
                            ? 'Withdrawing…'
                            : 'Withdraw claim'}
                        </button>
                      )}
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
          );
        })()}
      </section>

      <section className="list-page-section">
        <h2>All your claim requests</h2>
        {claims.length === 0 ? (
          <p className="empty-state">You have not submitted any claims yet.</p>
        ) : (
          <ul className="activity-list">
            {claims
              .slice()
              .sort((a, b) => (b.id || 0) - (a.id || 0))
              .map((c) => (
                <li
                  key={c.id}
                  className={`card ${claimCardTone(c.status, c.pickupStatus)}`}
                >
                  <div className="activity-card-top">
                    <div>
                      <div className="activity-card-title">
                        <strong>Claim #{c.id}</strong>
                        <span className={statusBadgeClass(c.status)}>
                          {label(STATUS_LABELS, c.status)}
                        </span>
                        {c.pickupStatus && c.pickupStatus !== 'NONE' && (
                          <span className={pickupBadgeClass(c.pickupStatus)}>
                            Pickup: {c.pickupStatus}
                          </span>
                        )}
                      </div>
                      <ul className="activity-meta">
                        <li>
                          Donation <span>#{c.donationId}</span>
                        </li>
                        {c.createdAt && (
                          <li>
                            Requested <span>{c.createdAt}</span>
                          </li>
                        )}
                      </ul>
                    </div>
                    {c.status === 'PENDING' && (
                      <div className="activity-actions">
                        <button
                          type="button"
                          className="btn btn-danger-ghost"
                          disabled={busyId === `withdraw-${c.id}`}
                          onClick={() => onWithdrawClaim(c.id)}
                        >
                          {busyId === `withdraw-${c.id}` ? 'Withdrawing…' : 'Withdraw'}
                        </button>
                      </div>
                    )}
                  </div>
                  {c.pickupStatus === 'AWAITING_DATES' && (
                    <div className="claim-panel" style={{ marginTop: '0.85rem' }}>
                      <p className="small" style={{ margin: 0 }}>
                        Waiting for donor to offer 3 pickup dates
                        {c.donorDatesDeadline
                          ? ` (by ${String(c.donorDatesDeadline).replace('T', ' ')})`
                          : ''}
                        .
                      </p>
                    </div>
                  )}
                  {c.pickupStatus === 'DATES_OFFERED' && (
                    <div className="claim-panel" style={{ marginTop: '0.85rem' }}>
                      <p className="claim-panel-title">Pick a pickup day</p>
                      <p className="small" style={{ margin: '0 0 0.55rem' }}>
                        Donor offered:{' '}
                        <strong>
                          {[c.offeredDate1, c.offeredDate2, c.offeredDate3]
                            .map(formatPickupDate)
                            .filter(Boolean)
                            .join(', ')}
                        </strong>
                      </p>
                      <div className="activity-actions">
                        {[c.offeredDate1, c.offeredDate2, c.offeredDate3]
                          .map(formatPickupDate)
                          .filter(Boolean)
                          .map((d) => (
                            <button
                              key={d}
                              type="button"
                              className="btn btn-primary"
                              disabled={busyId === `schedule-${c.id}`}
                              onClick={() => onSchedulePickup(c.id, d)}
                            >
                              {d}
                            </button>
                          ))}
                      </div>
                    </div>
                  )}
                  {c.pickupStatus === 'SCHEDULED' && c.status === 'PENDING' && (
                    <div className="claim-panel" style={{ marginTop: '0.85rem' }}>
                      <p className="claim-panel-title">Collect with OTP</p>
                      <p className="small" style={{ margin: '0 0 0.55rem' }}>
                        Scheduled pickup:{' '}
                        <strong>{formatPickupDate(c.scheduledPickupDate)}</strong>
                        {c.collectionDeadline
                          ? ` · collect by ${String(c.collectionDeadline).replace('T', ' ')}`
                          : ''}
                        . Generate an OTP for the donor, then enter it when they tell you.
                      </p>
                      <div className="activity-actions">
                        <button
                          type="button"
                          className="btn btn-outline"
                          disabled={busyId === `otp-gen-${c.id}`}
                          onClick={() => onGenerateOtp(c.id)}
                        >
                          {busyId === `otp-gen-${c.id}`
                            ? 'Sending…'
                            : c.pickupOtpActive
                              ? 'Resend OTP to donor'
                              : 'Generate pickup OTP'}
                        </button>
                        <input
                          type="text"
                          inputMode="numeric"
                          autoComplete="one-time-code"
                          placeholder="6-digit OTP"
                          maxLength={6}
                          value={otpByClaim[c.id] || ''}
                          onChange={(e) =>
                            setOtpByClaim((prev) => ({
                              ...prev,
                              [c.id]: e.target.value.replace(/\D/g, '').slice(0, 6),
                            }))
                          }
                          style={{ maxWidth: 140 }}
                          aria-label={`Pickup OTP for claim ${c.id}`}
                        />
                        <button
                          type="button"
                          className="btn btn-primary"
                          disabled={busyId === `otp-verify-${c.id}`}
                          onClick={() => onVerifyOtp(c.id)}
                        >
                          {busyId === `otp-verify-${c.id}`
                            ? 'Verifying…'
                            : 'Mark collected'}
                        </button>
                      </div>
                      {c.pickupOtpActive && c.pickupOtpExpiresAt && (
                        <p className="small muted" style={{ margin: '0.45rem 0 0' }}>
                          Current OTP expires{' '}
                          {String(c.pickupOtpExpiresAt).replace('T', ' ')}
                        </p>
                      )}
                    </div>
                  )}
                  {c.pickupStatus === 'COLLECTED' && (
                    <div className="claim-panel" style={{ marginTop: '0.85rem' }}>
                      <p className="small" style={{ margin: 0 }}>
                        Collected
                        {c.scheduledPickupDate
                          ? ` (scheduled ${formatPickupDate(c.scheduledPickupDate)})`
                          : ''}
                        . Item is accepted and hidden from other NGOs.
                      </p>
                    </div>
                  )}
                </li>
              ))}
          </ul>
        )}
      </section>
    </div>
  );
}
