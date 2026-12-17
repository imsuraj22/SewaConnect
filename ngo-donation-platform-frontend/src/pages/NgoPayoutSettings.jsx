import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import {
  findNgoForUser,
  getMyPayoutAccount,
  saveMyPayoutAccount,
} from '../api/ngos';

const STATUS_LABELS = {
  DRAFT: 'Draft',
  SUBMITTED: 'Submitted — awaiting verification',
  VERIFIED: 'Verified — ready for payouts',
};

export default function NgoPayoutSettings() {
  const { user, token, hasRole } = useAuth();
  const [ngo, setNgo] = useState(null);
  const [saved, setSaved] = useState(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');

  const [accountHolderName, setAccountHolderName] = useState('');
  const [bankName, setBankName] = useState('');
  const [accountNumber, setAccountNumber] = useState('');
  const [routingCode, setRoutingCode] = useState('');
  const [country, setCountry] = useState('IN');
  const [currency, setCurrency] = useState('INR');

  useEffect(() => {
    if (!user?.id) return;
    let cancelled = false;
    (async () => {
      setLoading(true);
      setError('');
      try {
        const n = await findNgoForUser(user.id, token);
        if (cancelled) return;
        setNgo(n);
        if (n && String(n.ngoStatus || '').toUpperCase() === 'APPROVED') {
          try {
            const account = await getMyPayoutAccount(token);
            if (cancelled) return;
            setSaved(account);
            if (account) {
              setAccountHolderName(account.accountHolderName || '');
              setBankName(account.bankName || '');
              setCountry(account.country || 'IN');
              setCurrency(account.currency || 'INR');
            }
          } catch (e) {
            if (e.status !== 404) throw e;
            if (!cancelled) setSaved(null);
          }
        }
      } catch (e) {
        if (!cancelled) setError(e.message || 'Could not load payout settings');
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [user?.id, token]);

  async function onSave(e) {
    e.preventDefault();
    setError('');
    setStatus('');

    if (!saved && (!accountNumber.trim() || !routingCode.trim())) {
      setError('Account number and IFSC/routing code are required for the first save.');
      return;
    }

    setSaving(true);
    try {
      const payload = {
        accountHolderName: accountHolderName.trim(),
        bankName: bankName.trim(),
        country: country.trim() || 'IN',
        currency: currency.trim() || 'INR',
      };
      // Blank on update = keep existing encrypted values
      if (accountNumber.trim()) payload.accountNumber = accountNumber.trim();
      if (routingCode.trim()) payload.routingCode = routingCode.trim();

      const updated = await saveMyPayoutAccount(payload, token);
      setSaved(updated);
      setAccountNumber('');
      setRoutingCode('');
      setStatus(
        'Bank details saved. Sensitive numbers are encrypted at rest; only a masked account is shown.'
      );
    } catch (err) {
      setError(err.message || 'Could not save bank details');
    } finally {
      setSaving(false);
    }
  }

  if (!user) return null;

  if (!hasRole('NGO')) {
    return (
      <div className="container" style={{ padding: '2rem 0 3rem' }}>
        <h1>Payout account</h1>
        <p className="alert alert-error" role="alert">
          Only NGO accounts can manage payout bank details.
        </p>
      </div>
    );
  }

  if (loading) {
    return (
      <div className="container" style={{ padding: '2rem 0' }}>
        <p className="muted">Loading…</p>
      </div>
    );
  }

  const statusUpper = String(ngo?.ngoStatus || '').toUpperCase();
  const isApproved = statusUpper === 'APPROVED';

  if (!ngo) {
    return (
      <div className="container" style={{ padding: '2rem 0 3rem' }}>
        <h1>Payout account</h1>
        <p className="alert alert-error" role="alert">
          {error || 'Could not load your organization.'}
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
        <h1>Payout account</h1>
        <p className="muted">
          Bank details unlock after your organization is approved. Current status:{' '}
          <strong>{statusUpper || 'unknown'}</strong>.
        </p>
        <Link className="btn btn-primary" to="/ngo-dashboard">
          Complete workspace
        </Link>
      </div>
    );
  }

  return (
    <div className="container" style={{ padding: '2rem 0 3rem' }}>
      <h1>Payout account</h1>
      <p className="muted">
        Add the bank account where SewaConnect should send donation settlements.
        Account number and IFSC/routing are encrypted at rest. After saving, only a
        masked number is shown.
      </p>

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

      {saved && (
        <section className="card" style={{ marginBottom: '1.5rem', maxWidth: 560 }}>
          <h2 style={{ marginTop: 0, fontSize: '1.1rem' }}>Saved account</h2>
          <p className="small" style={{ margin: '0.25rem 0' }}>
            <strong>{saved.accountHolderName}</strong> · {saved.bankName}
          </p>
          <p className="small muted" style={{ margin: '0.25rem 0' }}>
            Account: {saved.maskedAccountNumber} · {saved.country} / {saved.currency}
          </p>
          <p className="small" style={{ margin: '0.35rem 0 0' }}>
            Status:{' '}
            <span className="badge">
              {STATUS_LABELS[saved.status] || saved.status}
            </span>
          </p>
        </section>
      )}

      <form className="card form-stack" style={{ maxWidth: 560 }} onSubmit={onSave}>
        <h2 style={{ marginTop: 0 }}>
          {saved ? 'Update bank details' : 'Add bank details'}
        </h2>
        <p className="small muted">
          {saved
            ? 'Leave account number or IFSC blank to keep the existing encrypted values. Filling either field replaces it.'
            : 'Supports digit accounts and IBAN-style alphanumeric numbers. Spaces and hyphens are removed automatically.'}
        </p>

        <label>
          Account holder name
          <input
            value={accountHolderName}
            onChange={(e) => setAccountHolderName(e.target.value)}
            required
            autoComplete="name"
          />
        </label>
        <label>
          Bank name
          <input
            value={bankName}
            onChange={(e) => setBankName(e.target.value)}
            required
          />
        </label>
        <label>
          Account number{saved ? ' (optional to keep current)' : ''}
          <input
            value={accountNumber}
            onChange={(e) => setAccountNumber(e.target.value)}
            required={!saved}
            autoComplete="off"
            placeholder={saved ? `Current: ${saved.maskedAccountNumber}` : 'e.g. 123456789012 or IBAN'}
          />
        </label>
        <label>
          IFSC / routing code{saved ? ' (optional to keep current)' : ''}
          <input
            value={routingCode}
            onChange={(e) => setRoutingCode(e.target.value)}
            required={!saved}
            autoComplete="off"
            placeholder="e.g. HDFC0001234 or US routing number"
          />
        </label>
        <div className="grid-2" style={{ gap: '1rem' }}>
          <label>
            Country
            <input
              value={country}
              onChange={(e) => setCountry(e.target.value.toUpperCase())}
              maxLength={2}
              required
              placeholder="IN"
            />
          </label>
          <label>
            Currency
            <input
              value={currency}
              onChange={(e) => setCurrency(e.target.value.toUpperCase())}
              maxLength={3}
              required
              placeholder="INR"
            />
          </label>
        </div>

        <button type="submit" className="btn btn-primary" disabled={saving}>
          {saving ? 'Saving…' : saved ? 'Update details' : 'Save bank details'}
        </button>
      </form>
    </div>
  );
}
