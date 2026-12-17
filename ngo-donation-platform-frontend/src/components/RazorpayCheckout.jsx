import { useEffect, useRef, useState } from 'react';

function loadRazorpayScript() {
  return new Promise((resolve) => {
    if (window.Razorpay) {
      resolve(true);
      return;
    }

    const existing = document.querySelector('script[data-razorpay-checkout="1"]');
    if (existing) {
      // Script tag already present — either still loading, loaded, or failed.
      if (existing.dataset.loaded === '1') {
        resolve(Boolean(window.Razorpay));
        return;
      }
      if (existing.dataset.failed === '1') {
        resolve(false);
        return;
      }
      const onLoad = () => {
        existing.dataset.loaded = '1';
        resolve(Boolean(window.Razorpay));
      };
      const onError = () => {
        existing.dataset.failed = '1';
        resolve(false);
      };
      existing.addEventListener('load', onLoad, { once: true });
      existing.addEventListener('error', onError, { once: true });
      // If it finished between checks, or load event already fired
      setTimeout(() => {
        if (window.Razorpay) {
          existing.dataset.loaded = '1';
          resolve(true);
        }
      }, 0);
      // Hard stop so a stuck script cannot hang the UI forever
      setTimeout(() => {
        if (!window.Razorpay) resolve(false);
      }, 12000);
      return;
    }

    const script = document.createElement('script');
    script.src = 'https://checkout.razorpay.com/v1/checkout.js';
    script.async = true;
    script.dataset.razorpayCheckout = '1';
    script.onload = () => {
      script.dataset.loaded = '1';
      resolve(true);
    };
    script.onerror = () => {
      script.dataset.failed = '1';
      resolve(false);
    };
    document.body.appendChild(script);
  });
}

/**
 * Opens Razorpay Checkout for an existing order.
 */
export default function RazorpayCheckout({
  order,
  donorName,
  donorEmail,
  onSuccess,
  onError,
  onDismiss,
}) {
  const [ready, setReady] = useState(() => Boolean(typeof window !== 'undefined' && window.Razorpay));
  const [opening, setOpening] = useState(false);
  const onErrorRef = useRef(onError);
  const onSuccessRef = useRef(onSuccess);
  const onDismissRef = useRef(onDismiss);

  useEffect(() => {
    onErrorRef.current = onError;
    onSuccessRef.current = onSuccess;
    onDismissRef.current = onDismiss;
  }, [onError, onSuccess, onDismiss]);

  useEffect(() => {
    let cancelled = false;
    loadRazorpayScript().then((ok) => {
      if (cancelled) return;
      setReady(ok);
      if (!ok) {
        onErrorRef.current?.('Could not load Razorpay Checkout script.');
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  async function openCheckout() {
    if (!ready || !window.Razorpay || !order?.orderId || !order?.keyId) {
      onErrorRef.current?.(
        'Razorpay is not ready. Check razorpay.key-id on donation-service.'
      );
      return;
    }
    if (!order.amountPaise || Number(order.amountPaise) < 100) {
      onErrorRef.current?.('Amount must be at least ₹1.00 for Razorpay.');
      return;
    }
    setOpening(true);
    const options = {
      key: order.keyId,
      amount: order.amountPaise,
      currency: order.currency || 'INR',
      name: 'SewaConnect',
      description: `Donation #${order.donationId}`,
      order_id: order.orderId,
      prefill: {
        name: donorName || '',
        email: donorEmail || '',
      },
      theme: { color: '#0f766e' },
      handler(response) {
        setOpening(false);
        onSuccessRef.current?.({
          razorpayOrderId: response.razorpay_order_id,
          razorpayPaymentId: response.razorpay_payment_id,
          razorpaySignature: response.razorpay_signature,
        });
      },
      modal: {
        ondismiss() {
          setOpening(false);
          onDismissRef.current?.();
        },
      },
    };

    try {
      const rzp = new window.Razorpay(options);
      rzp.on('payment.failed', (resp) => {
        const msg =
          resp?.error?.description ||
          resp?.error?.reason ||
          'Payment failed in Razorpay Checkout';
        onErrorRef.current?.(msg);
        setOpening(false);
      });
      rzp.open();
    } catch (err) {
      onErrorRef.current?.(err.message || 'Could not open Razorpay Checkout');
      setOpening(false);
    }
  }

  return (
    <div>
      <p className="small muted" style={{ marginBottom: '1rem' }}>
        Test mode: use Razorpay test cards / UPI from the Razorpay dashboard docs.
        Currency must be INR (min ₹1).
      </p>
      <button
        type="button"
        className="btn btn-primary"
        disabled={!ready || opening}
        onClick={openCheckout}
      >
        {!ready ? 'Loading Razorpay…' : opening ? 'Checkout open…' : 'Pay with Razorpay'}
      </button>
    </div>
  );
}
