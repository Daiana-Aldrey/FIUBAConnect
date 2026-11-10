import { useEffect, useRef, useState } from 'react';
import HomeIcon from '../../components/HomeIcon';
import { Link } from 'react-router-dom';
import { connectionsApi, type SuggestedMatchDTO, type ConnectionStatusDTO } from '../../api/connections';
import '../../styles/connections.css';

const interestLabels: Record<string, string> = {
  DEPORTES: 'Deportes',
  PROYECTOS: 'Proyectos',
  TUTORIAS: 'Tutorías',
  DESARROLLO: 'Desarrollo',
  INVESTIGACION: 'Investigación',
  CULTURA: 'Cultura',
  EMPRENDIMIENTOS: 'Emprendimientos',
  IDIOMAS: 'Idiomas',
};

const campusLabels: Record<string, string> = {
  PASEO_COLON: 'Paseo Colón',
  LAS_HERAS: 'Las Heras',
};

const shiftLabels: Record<string, string> = {
  MANANA: 'Mañana',
  TARDE: 'Tarde',
  NOCHE: 'Noche',
};

interface SuggestedMatchesSectionProps {
  refreshKey: number;
  onRequestChanged: () => void;
}

export default function SuggestedMatchesSection({ refreshKey, onRequestChanged }: SuggestedMatchesSectionProps) {
  const [matches, setMatches] = useState<SuggestedMatchDTO[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionLoading, setActionLoading] = useState<number | null>(null);
  const [requestStatus, setRequestStatus] = useState<Record<number, ConnectionStatusDTO>>({});
  const carouselRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    loadMatches();
  }, [refreshKey]);

  async function loadMatches() {
    setLoading(true);
    try {
      const data = await connectionsApi.getSuggestedMatches(20);
      setMatches(data);
      // Cargar estado de conexión para cada match
      for (const match of data) {
        try {
          const status = await connectionsApi.getConnectionStatus(match.userId);
          setRequestStatus(prev => ({ ...prev, [match.userId]: status }));
        } catch {
          // Ignorar errores individuales
        }
      }
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }

  async function handleConnect(match: SuggestedMatchDTO) {
    setActionLoading(match.userId);
    try {
      await connectionsApi.createRequest(match.userId);
      // Actualizar estado local
      setRequestStatus(prev => ({ ...prev, [match.userId]: { status: 'PENDING_SENT', requestId: 0, requestStatus: 'PENDING', requestCreatedAt: new Date().toISOString() } }));
      onRequestChanged();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setActionLoading(null);
    }
  }

  function getConnectButtonState(userId: number): { label: string; variant: 'primary' | 'secondary' | 'danger' | 'disabled'; disabled: boolean } {
    const status = requestStatus[userId];
    if (!status || status.status === 'NONE') {
      return { label: 'Conectar', variant: 'primary', disabled: actionLoading === userId };
    }
    if (status.status === 'PENDING_SENT') {
      return { label: 'Solicitud enviada', variant: 'secondary', disabled: true };
    }
    if (status.status === 'PENDING_RECEIVED') {
      return { label: 'Tienes una solicitud', variant: 'secondary', disabled: true };
    }
    if (status.status === 'CONNECTED') {
      return { label: 'Conectados', variant: 'disabled', disabled: true };
    }
    if (status.status === 'BLOCKED') {
      return { label: 'Bloqueado', variant: 'danger', disabled: true };
    }
    if (status.status === 'COOLDOWN') {
      return { label: 'Espera tras rechazo', variant: 'disabled', disabled: true };
    }
    return { label: 'Conectar', variant: 'primary', disabled: false };
  }

  function moveCarousel(direction: 'previous' | 'next') {
    carouselRef.current?.scrollBy({
      left: direction === 'next' ? carouselRef.current.clientWidth : -carouselRef.current.clientWidth,
      behavior: 'smooth',
    });
  }

  if (matches.length === 0) {
    return (
      <section className="connections-section suggested-section" aria-labelledby="suggested-title">
        <h2 id="suggested-title" className="connections-section-title">
          <HomeIcon name="people" size={20} />
          Matches sugeridos
        </h2>
        {loading && <p className="connections-loading">Buscando matches…</p>}
        {!loading && matches.length === 0 && (
          <div className="connections-empty">
            <HomeIcon name="people" size={32} />
            <h3>No hay matches sugeridos</h3>
            <p>Los matches se basan en materias cursadas o aprobadas, intereses académicos y preferencias de sede y turno en común.</p>
          </div>
        )}
      </section>
    );
  }

  return (
    <section className="connections-section suggested-section" aria-labelledby="suggested-title">
      <h2 id="suggested-title" className="connections-section-title">
        <HomeIcon name="people" size={20} />
        Matches sugeridos
      </h2>
      {error && <div className="connections-error" role="alert">{error}</div>}
      <div className="suggested-carousel">
        <button
          type="button"
          className="suggested-carousel-control"
          onClick={() => moveCarousel('previous')}
          aria-label="Ver matches anteriores"
        >
          ‹
        </button>
        <div className="suggested-carousel-viewport" ref={carouselRef} role="region" aria-label="Matches sugeridos">
          <div className="suggested-carousel-track">
        {matches.map(match => {
          const btnState = getConnectButtonState(match.userId);
          return (
            <article key={match.userId} className="suggested-card">
              <Link className="suggested-profile-link" to={`/perfil/${match.userId}`}>
                <div className="suggested-avatar">
                  {match.name.charAt(0).toUpperCase()}
                </div>
                <div className="suggested-info">
                  <strong>{match.name}</strong>
                  <span className="suggested-reason">{match.reason}</span>
                  <div className="suggested-badges">
                    {match.commonSubjects > 0 && (
                      <span className="suggested-common">
                        <HomeIcon name="book" size={12} />
                        {match.commonSubjects} {match.commonSubjects === 1 ? 'materia' : 'materias'} en común
                      </span>
                    )}
                    {Boolean(match.commonInterests && match.commonInterests > 0) && (
                      <span className="suggested-common suggested-common--interests">
                        <HomeIcon name="sparkle" size={12} />
                        {match.commonInterests} {match.commonInterests === 1 ? 'interés' : 'intereses'} en común
                      </span>
                    )}
                    {Boolean(match.sameCampus) && (
                      <span className="suggested-common suggested-common--preference">
                        <HomeIcon name="campus" size={12} />
                        Misma sede{match.campus ? ` (${campusLabels[match.campus] ?? match.campus})` : ''}
                      </span>
                    )}
                    {Boolean(match.sameShift) && (
                      <span className="suggested-common suggested-common--preference">
                        <HomeIcon name="clock" size={12} />
                        Mismo turno{match.shift ? ` (${shiftLabels[match.shift] ?? match.shift})` : ''}
                      </span>
                    )}
                  </div>
                  {match.sharedInterests && match.sharedInterests.length > 0 && (
                    <div className="suggested-tags" aria-label="Intereses compartidos">
                      {match.sharedInterests.map(interest => (
                        <span key={interest} className="suggested-tag">
                          {interestLabels[interest] ?? interest}
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              </Link>
              <button
                type="button"
                className={`btn btn--${btnState.variant}`}
                onClick={() => handleConnect(match)}
                disabled={btnState.disabled}
              >
                {actionLoading === match.userId ? 'Enviando…' : btnState.label}
              </button>
            </article>
          );
        })}
          </div>
        </div>
        <button
          type="button"
          className="suggested-carousel-control"
          onClick={() => moveCarousel('next')}
          aria-label="Ver más matches"
        >
          ›
        </button>
      </div>
    </section>
  );
}