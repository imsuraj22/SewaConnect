import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { getClaim, offerPickupDates } from '../api/claims';
import { getDonation } from '../api/donations';

/** Local calendar YYYY-MM-DD (avoid UTC shift from toISOString). */
function toLocalYmd(date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function addDays(from, days) {
  const base = from instanceof Date ? from : new Date();
  const d = new Date(base.getFullYear(), base.getMonth(), base.getDate() + days);
  return toLocalYmd(d);
}

export default function PickupSchedule() {
  const { claimId } = useParams();
  const { user, token } = useAuth();
  const [claim, setClaim] = useState(null);
  const [donation, setDonation] = useState(null);
  const [dates, setDates] = useState(['', '', '']);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const minDate = useMemo(() => addDays(new Date(), 1), []);
  const maxDate = useMemo(() => addDays(new Date(), 30), []);

  const load = useCallback(async () => {
    if (!token || !claimId) return;
    setLoading(true);
    setError('');
    try {
      const c = await getClaim(Number(claimId), token);
      setClaim(c);
      if (c?.donationId) {
        const d = await getDonation(c.donationId, token);
        setDonation(d);
        if (d?.donorId != null && user?.id != null && Number(d.donorId) !== Number(user.id)) {
          throw new Error('Only the donor of this item can offer pickup dates.');
        }
      }
    } catch (e) {
      setError(e.message || 'Could not load claim');
      setClaim(null);
    } finally {
      setLoading(false);
    }
  }, [claimId, token, user?.id]);

  useEffect(() => {
    load();
  }, [load]);

  async function onSave(e) {
    e.preventDefault();
    setError('');
    setMessage('');
    const cleaned = dates.map((d) => d.trim()).filter(Boolean);
    if (cleaned.length !== 3) {
      setError('Select exactly 3 different dates.');
      return;
    }
    if (new Set(cleaned).size !== 3) {
      setError('Dates must be three different days.');
      return;
    }
    setSaving(true);
    try {
      const updated = await offerPickupDates(Number(claimId), cleaned, token);
      setClaim(updated);
      setMessage('Dates saved. The NGO can now pick one day for collection.');
    } catch (err) {
      setError(err.message || 'Could not save pickup dates');
    } finally {
      setSaving(false);
    }
  }

  if (!user) return null;

  if (loading) {
    return (
      <div className="container" style={{ padding: '2rem 0' }}>
        <p className="muted">Loading claim…</p>
      </div>
    );
  }

  if (!claim) {
    return (
      <div className="container" style={{ padding: '2rem 0' }}>
        <p className="alert alert-error">{error || 'Claim not found'}</p>
        <Link to="/my-donations">Back to my donations</Link>
      </div>
    );
  }

  // AWAITING_DATES, or legacy ITEM claims still on NONE
  const awaiting =
    claim.status === 'PENDING' &&
    (claim.pickupStatus === 'AWAITING_DATES' ||
      ((!claim.pickupStatus || claim.pickupStatus === 'NONE') &&
        (!donation || donation.donationType === 'ITEM')));
  const offered = claim.pickupStatus === 'DATES_OFFERED';
  const scheduled = claim.pickupStatus === 'SCHEDULED';

  return (
    <div className="container" style={{ padding: '2rem 0 3rem', maxWidth: 560 }}>
      <p className="small muted">
        <Link to="/my-donations">← My donations</Link>
      </p>
      <h1>Offer pickup dates</h1>
      <p className="muted">
        NGO #{claim.ngoId} claimed{' '}
        <strong>{donation?.itemName || `donation #${claim.donationId}`}</strong>. Choose 3
        days in the next month when they can collect it.
      </p>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}
      {message && (
        <p className="alert alert-info" role="status">
          {message}
        </p>
      )}

      <div className="card" style={{ marginBottom: '1rem' }}>
        <p className="small" style={{ margin: 0 }}>
          Claim #{claim.id} · Donation #{claim.donationId} · Pickup:{' '}
          <strong>{claim.pickupStatus || '—'}</strong>
        </p>
        {donation?.itemDescription && (
          <p className="small muted" style={{ margin: '0.35rem 0 0' }}>
            {donation.itemDescription}
          </p>
        )}
        {claim.donorDatesDeadline && awaiting && (
          <p className="small muted" style={{ margin: '0.35rem 0 0' }}>
            Respond by {String(claim.donorDatesDeadline).replace('T', ' ')}
          </p>
        )}
      </div>

      {awaiting && (
        <form className="form-stack" onSubmit={onSave}>
          {[0, 1, 2].map((i) => (
            <label key={i}>
              Date {i + 1}
              <input
                type="date"
                min={minDate}
                max={maxDate}
                value={dates[i]}
                required
                onChange={(e) => {
                  const next = [...dates];
                  next[i] = e.target.value;
                  setDates(next);
                }}
              />
            </label>
          ))}
          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving ? 'Saving…' : 'Save 3 dates'}
          </button>
        </form>
      )}

      {(offered || scheduled) && (
        <div className="card">
          <p style={{ marginTop: 0 }}>
            Offered dates:{' '}
            <strong>
              {[claim.offeredDate1, claim.offeredDate2, claim.offeredDate3]
                .map((d) => (typeof d === 'string' ? d.slice(0, 10) : d))
                .filter(Boolean)
                .join(', ')}
            </strong>
          </p>
          {scheduled && (
            <p>
              Scheduled pickup:{' '}
              <strong>
                {typeof claim.scheduledPickupDate === 'string'
                  ? claim.scheduledPickupDate.slice(0, 10)
                  : claim.scheduledPickupDate}
              </strong>
            </p>
          )}
          {!scheduled && (
            <p className="small muted">Waiting for the NGO to pick one of these days.</p>
          )}
        </div>
      )}

      {claim.pickupStatus === 'COLLECTED' && (
        <p className="alert alert-info">
          This item was collected and accepted. It is no longer available to other NGOs.
        </p>
      )}

      {claim.pickupStatus === 'RELEASED' && (
        <p className="alert alert-info">
          This pickup claim was released (missed dates or no-show). Other NGOs can claim
          the item again.
        </p>
      )}
    </div>
  );
}
