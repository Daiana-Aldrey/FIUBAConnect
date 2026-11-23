import PageHeading from '../components/PageHeading';
import UserAvatar from '../components/UserAvatar';
import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import ProfileConnectionActions from '../components/connections/ProfileConnectionActions';
import { connectionsApi, type PublicProfileDTO } from '../api/connections';
import '../styles/public-profile.css';

const campusLabels: Record<string, string> = {
  PASEO_COLON: 'Paseo Colón',
  LAS_HERAS: 'Las Heras',
};

const shiftLabels: Record<string, string> = {
  MANANA: 'Mañana',
  TARDE: 'Tarde',
  NOCHE: 'Noche',
};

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

export default function PublicProfilePage() {
  const { userId } = useParams();
  const [profile, setProfile] = useState<PublicProfileDTO | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [connected, setConnected] = useState(false);

  useEffect(() => {
    const id = Number(userId);
    if (!Number.isInteger(id)) {
      setError('Perfil no encontrado.');
      return;
    }
    connectionsApi.getPublicProfile(id)
      .then(setProfile)
      .catch((cause: Error) => setError(cause.message));
  }, [userId]);

  if (error) {
    return <div className="public-profile-error" role="alert">{error}</div>;
  }
  if (!profile) {
    return <p className="connections-loading">Cargando perfil…</p>;
  }

  const commonSubjects = profile.subjects.filter(subject => subject.common);

  return (
    <section className="public-profile-page" aria-labelledby="public-profile-title">
      <Link className="connections-back" to="/conexiones"><HomeIcon name="chevron-left" size={16} />Volver a conexiones</Link>
      <header className="public-profile-hero">
        <UserAvatar
          className="public-profile-avatar"
          name={profile.name}
          avatarUrl={profile.avatarUrl}
          fallbackMode="single"
        />
        <div className="public-profile-heading">
          <PageHeading id="public-profile-title" eyebrow="Perfil académico" title={<>
            {profile.name}
            {connected && <span className="connection-actions__status connection-actions__status--connected public-profile-connected">Conectados</span>}
          </>} description={<>
            {profile.careerCode && <p>Estudiante de Ingeniería · Carrera {profile.careerCode}</p>}
            {connected && profile.padron && (
              <p className="public-profile-contact"><span className="public-profile-contact__label">Padrón:</span> {profile.padron}</p>
            )}
            {connected && profile.institutionalEmail && (
              <p className="public-profile-contact">
                <span className="public-profile-contact__label">Mail:</span> {profile.institutionalEmail}
              </p>
            )}
          </>} />
        </div>
        <ProfileConnectionActions userId={profile.userId} userName={profile.name} onStatusChange={status => setConnected(status.status === 'CONNECTED')} />
      </header>

      <div className="public-profile-grid">
        <section className="public-profile-card public-profile-card--wide">
          <h2><HomeIcon name="book" size={18} /> Materias en común</h2>
          {commonSubjects.length === 0 ? (
            <p className="public-profile-muted">No tienen materias en común.</p>
          ) : (
            <ul className="public-profile-subjects">
              {commonSubjects.map(subject => (
                <li key={subject.code}>
                  <span><strong>{subject.name}</strong><small>{subject.code}</small></span>
                  <span className="public-profile-status">{subject.state === 'COMPLETED' ? 'Aprobada' : 'Cursando'}</span>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="public-profile-card">
          <h2><HomeIcon name="calendar" size={18} /> Preferencias</h2>
          <dl className="public-profile-preferences">
            <div><dt>Sede</dt><dd>{profile.campus ? campusLabels[profile.campus] ?? profile.campus : 'No indicada'}</dd></div>
            <div><dt>Turno</dt><dd>{profile.shift ? shiftLabels[profile.shift] ?? profile.shift : 'No indicado'}</dd></div>
          </dl>
        </section>

        <section className="public-profile-card public-profile-card--wide">
          <h2><HomeIcon name="bookmark" size={18} /> Intereses académicos</h2>
          <div className="public-profile-tags">
            {profile.interests.length === 0
              ? <span className="public-profile-muted">No indicó intereses académicos.</span>
              : profile.interests.map(interest => <span key={interest}>{interestLabels[interest] ?? interest}</span>)}
          </div>
        </section>
      </div>
    </section>
  );
}
