import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { listApprovedNgosPublic, ngoLogoUrl } from '../api/ngos';

/** Duplicate slides so the marquee fills the screen and loops seamlessly. */
function buildMarqueeSlides(ngos, minPerHalf = 8) {
  const repeat = Math.max(1, Math.ceil(minPerHalf / ngos.length));
  const half = Array.from({ length: repeat }, () => ngos).flat();
  return [...half, ...half];
}

function ngoInitials(name, id) {
  const base = name || `NGO ${id}`;
  const parts = base.trim().split(/\s+/).filter(Boolean);
  if (parts.length >= 2) {
    return (parts[0][0] + parts[1][0]).toUpperCase();
  }
  return base.slice(0, 2).toUpperCase();
}

function slideTarget(isAuthenticated, hasRole, ngoId) {
  if (isAuthenticated && !hasRole('NGO')) return `/ngos/${ngoId}`;
  if (!isAuthenticated) return '/register';
  return '/ngo-dashboard';
}

function NgoSlide({ ngo, isAuthenticated, hasRole }) {
  const title = ngo.name || `Organization #${ngo.id}`;
  const to = slideTarget(isAuthenticated, hasRole, ngo.id);

  return (
    <article className="ngo-carousel-slide">
      <Link to={to} className="ngo-carousel-slide-link">
        <div className="ngo-carousel-media">
          {ngo.hasOrganizationImage ? (
            <img src={ngoLogoUrl(ngo.id)} alt="" className="ngo-carousel-logo" />
          ) : (
            <div className="ngo-carousel-logo-fallback" aria-hidden="true">
              {ngoInitials(ngo.name, ngo.id)}
            </div>
          )}
        </div>
        <div className="ngo-carousel-body">
          <span className="pill ngo-carousel-badge">Verified</span>
          <h3>{title}</h3>
          {ngo.address && (
            <p className="ngo-carousel-meta muted small">{ngo.address}</p>
          )}
          {ngo.description && (
            <p className="ngo-carousel-desc muted small">
              {ngo.description.length > 140
                ? `${ngo.description.slice(0, 140)}…`
                : ngo.description}
            </p>
          )}
        </div>
      </Link>
    </article>
  );
}

export default function ApprovedNgoCarousel() {
  const { isAuthenticated, hasRole } = useAuth();
  const [ngos, setNgos] = useState([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const data = await listApprovedNgosPublic();
        if (!cancelled) {
          setNgos(Array.isArray(data) ? data : []);
        }
      } catch {
        if (!cancelled) setFailed(true);
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  if (loading || failed || ngos.length === 0) {
    return null;
  }

  const loopSlides = buildMarqueeSlides(ngos);
  const durationSeconds = Math.max(ngos.length * 9, 22);

  return (
    <section className="ngo-carousel-section" aria-label="Verified partner organizations">
      <div className="container">
        <div className="ngo-carousel-header">
          <div>
            <p className="pill">Our partners</p>
            <h2>Verified NGOs making a difference</h2>
            <p className="muted small" style={{ marginBottom: 0 }}>
              These organizations completed admin review. Hover to pause the carousel.
            </p>
          </div>
          {isAuthenticated && !hasRole('NGO') && (
            <Link className="btn btn-ghost" to="/ngos">
              View all
            </Link>
          )}
        </div>
      </div>
      <div className="ngo-carousel-viewport">
        <div
          className="ngo-carousel-track"
          style={{ '--carousel-duration': `${durationSeconds}s` }}
        >
          {loopSlides.map((ngo, index) => (
            <NgoSlide
              key={`${ngo.id}-${index}`}
              ngo={ngo}
              isAuthenticated={isAuthenticated}
              hasRole={hasRole}
            />
          ))}
        </div>
      </div>
    </section>
  );
}
