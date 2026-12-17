import { useEffect, useMemo, useState } from 'react';
import { useSearchParams, Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { createDonation } from '../api/donations';
import { createPaymentOrder, syncPayment, verifyPayment } from '../api/payments';
import RazorpayCheckout from '../components/RazorpayCheckout';

function isUsableKeyId(key) {
  return Boolean(key && key.startsWith('rzp_') && !key.includes('replace'));
}

const TYPES = [
  {
    value: 'DIRECT_MONETARY',
    label: 'Money',
    hint: 'Give a custom amount via Razorpay',
    tone: 'money',
  },
  {
    value: 'PACKAGE',
    label: 'Support bundle',
    hint: 'Sponsor a published NGO kit',
    tone: 'bundle',
  },
  {
    value: 'ITEM',
    label: 'In-kind item',
    hint: 'Offer goods — no payment step',
    tone: 'item',
  },
];

export default function Donate() {
  const { user, token } = useAuth();
  const [params] = useSearchParams();
  const initialNgo = params.get('ngoId') || '';
  const initialPkg = params.get('packageId') || '';
  const initialAmount = params.get('amount') || '';
  const initialType = params.get('type') || '';
  const resumeDonationId = params.get('payDonationId');

  const [donationType, setDonationType] = useState(() => {
    if (initialPkg) return 'PACKAGE';
    if (initialType === 'money') return 'DIRECT_MONETARY';
    return 'DIRECT_MONETARY';
  });
  const [ngoId, setNgoId] = useState(initialNgo);
  const [packageId, setPackageId] = useState(initialPkg);
  const [amount, setAmount] = useState(initialAmount);
  const [currency, setCurrency] = useState('INR');
  const [itemName, setItemName] = useState('');
  const [itemDescription, setItemDescription] = useState('');
  const [files, setFiles] = useState([]);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [createdDonation, setCreatedDonation] = useState(null);
  const [paymentOrder, setPaymentOrder] = useState(null);
  const [paymentPhase, setPaymentPhase] = useState('form'); // form | pay | confirming | done

  const donorId = user?.id;
  const needsPayment =
    donationType === 'DIRECT_MONETARY' || donationType === 'PACKAGE';

  useEffect(() => {
    if (!resumeDonationId || !token) return;
    let cancelled = false;
    (async () => {
      setError('');
      setSubmitting(true);
      try {
        const order = await createPaymentOrder(Number(resumeDonationId), token);
        if (cancelled) return;
        if (!order?.orderId) {
          throw new Error('Payment could not be started. Check Razorpay keys on the server.');
        }
        if (!isUsableKeyId(order.keyId)) {
          throw new Error(
            'Razorpay key id is missing or still a placeholder (rzp_test_...).'
          );
        }
        setCreatedDonation({ id: Number(resumeDonationId) });
        setPaymentOrder(order);
        setPaymentPhase('pay');
        setMessage(
          `Resume payment for donation #${resumeDonationId} (Razorpay test mode).`
        );
      } catch (err) {
        if (!cancelled) {
          setError(err.message || 'Could not resume payment');
          setPaymentPhase('form');
        }
      } finally {
        if (!cancelled) setSubmitting(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [resumeDonationId, token]);

  const payloadPreview = useMemo(() => {
    const base = {
      donorId,
      donationType,
      ngoId: ngoId ? Number(ngoId) : null,
    };
    if (donationType === 'DIRECT_MONETARY') {
      return {
        ...base,
        amount: amount ? Number(amount) : null,
        currency,
      };
    }
    if (donationType === 'PACKAGE') {
      return {
        ...base,
        packageId: packageId ? Number(packageId) : null,
        amount: amount ? Number(amount) : null,
        currency,
      };
    }
    return {
      ...base,
      itemName: itemName || null,
      itemDescription: itemDescription || null,
    };
  }, [
    donorId,
    donationType,
    ngoId,
    packageId,
    amount,
    currency,
    itemName,
    itemDescription,
  ]);

  async function handleSubmit(e) {
    e.preventDefault();
    setError('');
    setMessage('');
    if (!donorId) {
      setError('Please sign in again so we know who this donation is from.');
      return;
    }
    if (donationType === 'PACKAGE' && !packageId) {
      setError(
        'Open an NGO’s page and use “Sponsor this bundle” so the bundle is selected for you—or enter the bundle details if your coordinator shared them.'
      );
      return;
    }
    if (donationType === 'ITEM' && !itemName.trim()) {
      setError('Please add a short name for the item you are offering.');
      return;
    }
    if (needsPayment && (!amount || Number(amount) <= 0)) {
      setError('Enter a payment amount greater than zero.');
      return;
    }
    if (needsPayment && Number(amount) < 1) {
      setError('Razorpay requires a minimum of ₹1.');
      return;
    }
    if (needsPayment && String(currency).toUpperCase() !== 'INR') {
      setError('Razorpay currently supports INR only. Set currency to INR.');
      return;
    }

    setSubmitting(true);
    try {
      const donation = { ...payloadPreview };
      if (donation.ngoId == null || Number.isNaN(donation.ngoId)) {
        delete donation.ngoId;
      }
      if (donationType !== 'PACKAGE') {
        delete donation.packageId;
      } else {
        donation.packageId = Number(packageId);
      }

      const saved = await createDonation(donation, [...files]);
      setCreatedDonation(saved);
      setFiles([]);

      if (!needsPayment) {
        setPaymentPhase('done');
        setMessage('Thank you—your in-kind donation has been recorded.');
        return;
      }

      try {
        const order = await createPaymentOrder(saved.id, token);
        if (!order?.orderId) {
          throw new Error('Payment could not be started. Check Razorpay keys on the server.');
        }
        if (!isUsableKeyId(order.keyId)) {
          throw new Error(
            'Razorpay key id is missing or still a placeholder. Set razorpay.key-id on donation-service.'
          );
        }
        setPaymentOrder(order);
        setPaymentPhase('pay');
        setMessage(
          `Donation #${saved.id} created. Complete payment below (Razorpay test mode).`
        );
      } catch (payErr) {
        // Donation already exists — avoid duplicate create on retry; send user to resume
        setPaymentPhase('done');
        setMessage(
          `Donation #${saved.id} was saved, but payment could not start. Use My donations → Complete payment.`
        );
        setError(payErr.message || 'Could not start Razorpay payment');
      }
    } catch (err) {
      setError(err.message || 'Something went wrong. Please try again.');
    } finally {
      setSubmitting(false);
    }
  }

  async function onPaymentSuccess(razorpayResponse) {
    setError('');
    setPaymentPhase('confirming');
    setMessage('Payment received. Verifying with SewaConnect…');
    const donationId = createdDonation?.id;
    if (!donationId) {
      setPaymentPhase('done');
      setError('Missing donation id after checkout. Open My donations to confirm status.');
      return;
    }
    try {
      let verified = await verifyPayment(
        {
          donationId,
          razorpayOrderId: razorpayResponse.razorpayOrderId,
          razorpayPaymentId: razorpayResponse.razorpayPaymentId,
          razorpaySignature: razorpayResponse.razorpaySignature,
        },
        token
      );
      // If verify fails transiently after Razorpay success, sync from gateway
      if (verified?.paymentStatus !== 'PAID') {
        try {
          verified = await syncPayment(donationId, token);
        } catch {
          /* keep original verified */
        }
      }
      if (verified?.paymentStatus === 'PAID') {
        setPaymentPhase('done');
        setMessage('Payment successful. Your donation is marked as paid.');
      } else {
        setPaymentPhase('done');
        setMessage(
          `Payment submitted (status: ${verified?.paymentStatus || 'unknown'}). Check My donations.`
        );
      }
    } catch (err) {
      try {
        const synced = await syncPayment(donationId, token);
        if (synced?.paymentStatus === 'PAID') {
          setPaymentPhase('done');
          setMessage('Payment successful. Your donation is marked as paid.');
          return;
        }
      } catch {
        /* fall through */
      }
      setPaymentPhase('done');
      setMessage(
        'Checkout finished, but verification failed. Open My donations and refresh shortly.'
      );
      setError(err.message || 'Could not verify payment');
    }
  }

  return (
    <div className="container list-page">
      <header className="list-page-header">
        <p className="pill" style={{ marginBottom: '0.65rem' }}>
          Give with clarity
        </p>
        <h1>Make a donation</h1>
        <p className="muted">
          Record what you are offering. Money and bundle gifts continue to Razorpay
          test checkout; in-kind items skip payment.
        </p>
      </header>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}
      {message && (
        <p className="alert alert-info" role="status">
          {message}{' '}
          {paymentPhase === 'done' && <Link to="/my-donations">View my donations</Link>}
        </p>
      )}

      {paymentPhase === 'form' && (
        <div className="donate-layout">
          <form
            className="card donate-form-card form-stack"
            style={{ maxWidth: 'none' }}
            onSubmit={handleSubmit}
          >
            <div>
              <p style={{ margin: '0 0 0.55rem', fontWeight: 600 }}>Type of support</p>
              <div className="donate-type-grid" role="radiogroup" aria-label="Type of support">
                {TYPES.map((t) => (
                  <button
                    key={t.value}
                    type="button"
                    role="radio"
                    aria-checked={donationType === t.value}
                    className={`donate-type-option donate-type-option--${t.tone}${
                      donationType === t.value ? ' is-active' : ''
                    }`}
                    onClick={() => setDonationType(t.value)}
                  >
                    <strong>{t.label}</strong>
                    <span>{t.hint}</span>
                  </button>
                ))}
              </div>
            </div>

            <label>
              Organization (optional)
              <input
                value={ngoId}
                onChange={(e) => setNgoId(e.target.value)}
                placeholder="Filled automatically when you donate from an NGO page"
              />
              <span className="donate-field-hint">
                If you opened this form from a profile, this is usually filled in for you.
              </span>
            </label>

            {(donationType === 'DIRECT_MONETARY' || donationType === 'PACKAGE') && (
              <div className="donate-amount-row">
                <label>
                  Amount
                  <input
                    type="number"
                    min="1"
                    step="0.01"
                    value={amount}
                    onChange={(e) => setAmount(e.target.value)}
                    required
                    placeholder="e.g. 500"
                  />
                </label>
                <label>
                  Currency
                  <input
                    value={currency}
                    onChange={(e) => setCurrency(e.target.value.toUpperCase())}
                    maxLength={3}
                    required
                  />
                </label>
              </div>
            )}

            {donationType === 'PACKAGE' && (
              <label>
                Support bundle reference
                <input
                  value={packageId}
                  onChange={(e) => setPackageId(e.target.value)}
                  required
                />
                <span className="donate-field-hint">
                  Set automatically when you use “Sponsor this bundle” on an NGO page.
                </span>
              </label>
            )}

            {donationType === 'ITEM' && (
              <>
                <label>
                  What are you donating?
                  <input
                    value={itemName}
                    onChange={(e) => setItemName(e.target.value)}
                    placeholder="e.g. Clothes, books, groceries"
                  />
                </label>
                <label>
                  Details (condition, size, quantity, etc.)
                  <textarea
                    value={itemDescription}
                    onChange={(e) => setItemDescription(e.target.value)}
                    placeholder="Share anything that helps the NGO prepare pickup"
                  />
                </label>
              </>
            )}

            <div className="donate-file-box">
              <strong style={{ fontSize: '0.9rem' }}>Photos (optional)</strong>
              <span className="donate-field-hint">
                Add a few clear photos of the item or receipt if you have them.
              </span>
              <input
                type="file"
                accept="image/*"
                multiple
                onChange={(e) => setFiles(Array.from(e.target.files || []))}
              />
              {files.length > 0 && (
                <span className="badge badge-success">
                  {files.length} file{files.length === 1 ? '' : 's'} selected
                </span>
              )}
            </div>

            <div className="donate-submit-row">
              <button type="submit" className="btn btn-primary" disabled={submitting}>
                {submitting
                  ? 'Saving…'
                  : needsPayment
                    ? 'Continue to payment'
                    : 'Submit donation'}
              </button>
              <span className="small muted">
                {needsPayment
                  ? 'You will finish on Razorpay test checkout next.'
                  : 'No payment step for in-kind gifts.'}
              </span>
            </div>
          </form>

          <aside className="card donate-side-card">
            <h2>How it works</h2>
            <ul className="donate-side-list">
              <li>
                <span className="donate-side-icon">1</span>
                <span>Choose money, a support bundle, or an in-kind item.</span>
              </li>
              <li>
                <span className="donate-side-icon donate-side-icon--warm">2</span>
                <span>
                  {needsPayment
                    ? 'Enter the amount, then continue to secure Razorpay checkout.'
                    : 'Describe the item so NGOs know what you can offer.'}
                </span>
              </li>
              <li>
                <span className="donate-side-icon donate-side-icon--ink">3</span>
                <span>
                  Track status anytime under{' '}
                  <Link to="/my-donations">My donations</Link>.
                </span>
              </li>
            </ul>
          </aside>
        </div>
      )}

      {paymentPhase === 'pay' && paymentOrder && isUsableKeyId(paymentOrder.keyId) && (
        <section className="card donate-pay-card">
          <h2 style={{ marginTop: 0 }}>Pay with Razorpay (test)</h2>
          <p className="muted small" style={{ marginTop: 0 }}>
            Use an Indian test card such as <strong>4100 2800 0000 1007</strong>, any
            future expiry, and any CVV.
          </p>
          <RazorpayCheckout
            order={paymentOrder}
            donorName={user?.username}
            donorEmail={user?.email}
            onSuccess={onPaymentSuccess}
            onError={(msg) => setError(msg)}
            onDismiss={() =>
              setMessage('Checkout closed. You can open it again or finish later from My donations.')
            }
          />
        </section>
      )}

      {paymentPhase === 'pay' && paymentOrder && !isUsableKeyId(paymentOrder.keyId) && (
        <p className="alert alert-error" role="alert">
          Razorpay key id is missing or still a placeholder. Set{' '}
          <code>razorpay.key-id</code> on donation-service.
        </p>
      )}

      {paymentPhase === 'confirming' && (
        <p className="alert alert-info" role="status">
          Verifying payment…
        </p>
      )}
    </div>
  );
}
