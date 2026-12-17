import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { getNgo, getPackages, ngoLogoUrl, packageImageUrl } from '../api/ngos';

function statusLabel(status) {
  if (!status) return '';
  const s = String(status).toUpperCase();
  if (s === 'APPROVED') return 'Verified';
  if (s === 'PENDING') return 'In review';
  if (s === 'REJECTED') return 'Not approved';
  if (s === 'SUSPENDED') return 'Paused';
  if (s === 'DEACTIVATED') return 'Inactive';
  return status;
}

function formatAmount(amount) {
  if (amount == null) return '—';
  return Number(amount).toLocaleString('en-IN');
}

export default function NgoDetail() {
  const { id } = useParams();
  const { token } = useAuth();
  const [ngo, setNgo] = useState(null);
  const [packages, setPackages] = useState([]);
  const [loadingNgo, setLoadingNgo] = useState(true);
  const [loadingPackages, setLoadingPackages] = useState(true);
  const [error, setError] = useState('');
  const [packagesError, setPackagesError] = useState('');

  useEffect(() => {
    let cancelled = false;
    (async () => {
      setLoadingNgo(true);
      setError('');
      try {
        const n = await getNgo(id, token);
        if (!cancelled) setNgo(n);
      } catch (e) {
        if (!cancelled) setError(e.message || 'Failed to load organization');
      } finally {
        if (!cancelled) setLoadingNgo(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [id, token]);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      setLoadingPackages(true);
      setPackagesError('');
      try {
        const pkgs = await getPackages(id, token);
        if (!cancelled) setPackages(Array.isArray(pkgs) ? pkgs : []);
      } catch (e) {
        if (!cancelled) {
          setPackages([]);
          setPackagesError(e.message || 'Could not load support bundles');
        }
      } finally {
        if (!cancelled) setLoadingPackages(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [id, token]);

  if (loadingNgo && !ngo) {
    return (
      <div className="container" style={{ padding: '2rem 0' }}>
        <p className="muted">Loading organization…</p>
      </div>
    );
  }

  if (error || !ngo) {
    return (
      <div className="container" style={{ padding: '2rem 0' }}>
        <p className="alert alert-error">{error || 'Organization not found'}</p>
        <Link to="/ngos">← Back to verified NGOs</Link>
      </div>
    );
  }

  return (
    <div className="container" style={{ padding: '2rem 0 3rem' }}>
      <p className="small">
        <Link to="/ngos">← Verified NGOs</Link>
      </p>

      <header className="card ngo-detail-header">
        <div className="ngo-profile-header">
          {ngo.hasOrganizationImage ? (
            <img src={ngoLogoUrl(ngo.id)} alt="" className="ngo-logo-preview" />
          ) : (
            <div className="ngo-carousel-logo-fallback" aria-hidden="true">
              {(ngo.name || 'NG').slice(0, 2).toUpperCase()}
            </div>
          )}
          <div>
            <h1 style={{ marginTop: 0 }}>{ngo.name || `Organization #${ngo.id}`}</h1>
            <span className="badge">{statusLabel(ngo.ngoStatus)}</span>
          </div>
        </div>
        {ngo.description && <p style={{ marginBottom: 0 }}>{ngo.description}</p>}
        <dl className="profile-dl" style={{ marginTop: '1rem' }}>
          {ngo.address && (
            <>
              <dt>Address</dt>
              <dd>{ngo.address}</dd>
            </>
          )}
          {ngo.phoneNumber && (
            <>
              <dt>Phone</dt>
              <dd>
                <a href={`tel:${ngo.phoneNumber}`}>{ngo.phoneNumber}</a>
              </dd>
            </>
          )}
          {ngo.contactEmail && (
            <>
              <dt>Email</dt>
              <dd>
                <a href={`mailto:${ngo.contactEmail}`}>{ngo.contactEmail}</a>
              </dd>
            </>
          )}
        </dl>
      </header>

      <section className="section" style={{ paddingTop: '2rem', paddingBottom: 0 }}>
        <h2 style={{ marginTop: 0 }}>Support bundles</h2>
        <p className="muted small">
          Choose a bundle published by this organization and sponsor it, or record a
          general money gift on the donate page.
        </p>

        {loadingPackages && <p className="muted">Loading bundles…</p>}

        {packagesError && (
          <p className="alert alert-error" role="alert">
            {packagesError}
          </p>
        )}

        {!loadingPackages && !packagesError && packages.length === 0 && (
          <p className="alert alert-info">
            This organization has not published any support bundles yet. You can still
            offer a general donation from the{' '}
            <Link to={`/donate?ngoId=${ngo.id}`}>donate page</Link>.
          </p>
        )}

        {!loadingPackages && packages.length > 0 && (
          <div className="bundle-grid">
            {packages.map((p) => (
              <article key={p.id} className="card bundle-card">
                {p.imageIds?.length > 0 ? (
                  <div className="bundle-card-gallery">
                    {p.imageIds.map((imgId) => (
                      <img
                        key={imgId}
                        src={packageImageUrl(ngo.id, p.id, imgId)}
                        alt=""
                        className="bundle-card-image"
                      />
                    ))}
                  </div>
                ) : (
                  <div className="bundle-card-gallery bundle-card-gallery--empty">
                    <span className="muted small">No photo</span>
                  </div>
                )}

                <div className="bundle-card-body">
                  <h3 style={{ margin: '0 0 0.35rem' }}>{p.title}</h3>
                  <p className="bundle-card-amount">₹{formatAmount(p.amount)}</p>

                  {p.items?.length > 0 && (
                    <>
                      <p className="small muted" style={{ margin: '0.75rem 0 0.35rem' }}>
                        Includes:
                      </p>
                      <ul className="small bundle-card-items">
                        {p.items.map((it, i) => (
                          <li key={i}>{it.name}</li>
                        ))}
                      </ul>
                    </>
                  )}

                  <div className="bundle-card-actions">
                    <Link
                      className="btn btn-primary"
                      to={`/donate?ngoId=${ngo.id}&packageId=${p.id}&amount=${p.amount ?? ''}`}
                    >
                      Sponsor this bundle
                    </Link>
                    <Link
                      className="btn btn-ghost"
                      to={`/donate?ngoId=${ngo.id}&type=money`}
                    >
                      Other amount
                    </Link>
                  </div>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
