import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { homePathForRoles, useAuth } from '../context/AuthContext';
import { resendOtp, verifyOtp } from '../api/auth';

const OTP_LENGTH = 6;

export default function VerifyOtp() {
  const navigate = useNavigate();
  const location = useLocation();
  const { setSessionFromAuth } = useAuth();

  const email = location.state?.email || '';
  const accountType = location.state?.accountType || 'donor';

  const [digits, setDigits] = useState(Array(OTP_LENGTH).fill(''));
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [resendSeconds, setResendSeconds] = useState(
    location.state?.resendAvailableInSeconds ?? 60
  );
  const inputRefs = useRef([]);

  useEffect(() => {
    if (!email) {
      navigate('/register', { replace: true });
    }
  }, [email, navigate]);

  useEffect(() => {
    if (resendSeconds <= 0) return undefined;
    const timer = setInterval(() => {
      setResendSeconds((s) => Math.max(0, s - 1));
    }, 1000);
    return () => clearInterval(timer);
  }, [resendSeconds]);

  function handleDigitChange(index, value) {
    const digit = value.replace(/\D/g, '').slice(-1);
    setDigits((prev) => {
      const next = [...prev];
      next[index] = digit;
      return next;
    });
    if (digit && index < OTP_LENGTH - 1) {
      inputRefs.current[index + 1]?.focus();
    }
  }

  function handleKeyDown(index, e) {
    if (e.key === 'Backspace' && !digits[index] && index > 0) {
      inputRefs.current[index - 1]?.focus();
    }
  }

  function handlePaste(e) {
    const pasted = e.clipboardData.getData('text').replace(/\D/g, '').slice(0, OTP_LENGTH);
    if (!pasted) return;
    e.preventDefault();
    const next = Array(OTP_LENGTH).fill('');
    pasted.split('').forEach((ch, i) => {
      next[i] = ch;
    });
    setDigits(next);
    const focusIndex = Math.min(pasted.length, OTP_LENGTH - 1);
    inputRefs.current[focusIndex]?.focus();
  }

  async function handleVerify(e) {
    e.preventDefault();
    setError('');
    setInfo('');
    const otp = digits.join('');
    if (otp.length !== OTP_LENGTH) {
      setError('Enter the full 6-digit code from your email.');
      return;
    }
    setSubmitting(true);
    try {
      const data = await verifyOtp(email, otp);
      setSessionFromAuth(data);
      const roles = data?.user?.roles || [];
      const target =
        accountType === 'ngo' && !roles?.length
          ? '/ngo-dashboard'
          : homePathForRoles(roles);
      navigate(target, { replace: true });
    } catch (err) {
      setError(err.message || 'Verification failed');
    } finally {
      setSubmitting(false);
    }
  }

  async function handleResend() {
    if (resendSeconds > 0) return;
    setError('');
    setInfo('');
    try {
      const data = await resendOtp(email);
      setInfo('A new code was sent to your email.');
      setResendSeconds(data.resendAvailableInSeconds ?? 60);
      setDigits(Array(OTP_LENGTH).fill(''));
      inputRefs.current[0]?.focus();
    } catch (err) {
      setError(err.message || 'Could not resend code');
      if (err.message?.includes('wait')) {
        const match = err.message.match(/(\d+)\s+seconds/);
        if (match) setResendSeconds(Number(match[1]));
      }
    }
  }

  if (!email) return null;

  return (
    <div className="container" style={{ padding: '2rem 0 3rem' }}>
      <h1>Verify your email</h1>
      <p className="muted">
        We sent a 6-digit code to <strong>{email}</strong>. Enter it below to
        activate your account. The code expires in 5 minutes.
      </p>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}
      {info && (
        <p className="alert alert-info" role="status">
          {info}
        </p>
      )}

      <form className="card form-stack otp-card" onSubmit={handleVerify} style={{ maxWidth: 420 }}>
        <label>
          Verification code
          <div className="otp-input-row" onPaste={handlePaste}>
            {digits.map((digit, index) => (
              <input
                key={index}
                ref={(el) => {
                  inputRefs.current[index] = el;
                }}
                className="otp-digit-input"
                inputMode="numeric"
                autoComplete={index === 0 ? 'one-time-code' : 'off'}
                maxLength={1}
                value={digit}
                onChange={(e) => handleDigitChange(index, e.target.value)}
                onKeyDown={(e) => handleKeyDown(index, e)}
                aria-label={`Digit ${index + 1}`}
              />
            ))}
          </div>
        </label>

        <button type="submit" className="btn btn-primary" disabled={submitting}>
          {submitting ? 'Verifying…' : 'Verify and continue'}
        </button>

        <p className="small muted" style={{ margin: 0, textAlign: 'center' }}>
          {resendSeconds > 0 ? (
            <>Request a new code in {resendSeconds}s</>
          ) : (
            <button
              type="button"
              className="btn btn-ghost"
              style={{ padding: '0.25rem 0.5rem' }}
              onClick={handleResend}
            >
              Send new code
            </button>
          )}
        </p>
      </form>

      <p className="small muted" style={{ marginTop: '1.5rem' }}>
        Wrong email? <Link to="/register">Register again</Link> or{' '}
        <Link to="/login">sign in</Link> to receive a new code.
      </p>
    </div>
  );
}
