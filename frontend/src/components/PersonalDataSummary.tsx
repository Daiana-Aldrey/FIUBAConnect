import { Link } from 'react-router-dom';
import type { PersonalProfile, SocialNetwork } from '../api/profile';
import InterestsStep from '../pages/InterestsStep';

interface Props {
  profile: PersonalProfile | null;
  socialNetworks: SocialNetwork[];
  onEdit: () => void;
}

export default function PersonalDataSummary({
  profile,
  socialNetworks,
  onEdit,
}: Props) {
  return (
    <>
    <section className="home-panel personal-summary">
      <div className="personal-summary-top">
        <div>
          <p className="home-eyebrow">PERFIL ACADÉMICO</p>
          <h2>
            {[profile?.firstName, profile?.lastName]
              .filter(Boolean)
              .join(' ') || 'Mi perfil'}
          </h2>
          <p>{profile?.career?.name || 'Carrera no informada'}</p>
        </div>

        {/* Botones de acción para Avatar y Perfil */}
        <div style={{ display: 'flex', gap: '12px', alignItems: 'center' }}>
          <Link
            to="/perfil/avatar"
            className="personal-edit-button"
            style={{
              textDecoration: 'none',
              backgroundColor: 'transparent',
              border: '1px solid currentColor',
              display: 'inline-flex',
              alignItems: 'center',
            }}
          >
            Cambiar avatar
          </Link>

          <button
            type="button"
            className="personal-edit-button"
            onClick={onEdit}
          >
            Editar
          </button>
        </div>
      </div>

      <h3>Información personal</h3>

      <dl className="personal-read-grid">
        {[
          ['Correo institucional', profile?.institutionalEmail],
          ['Padrón', profile?.padron],
          ['Nombre', profile?.firstName],
          ['Apellido', profile?.lastName],
          ['Carrera', profile?.career?.name],
          ['Teléfono', profile?.phone],
        ].map(([label, value]) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value || 'No informado'}</dd>
          </div>
        ))}
      </dl>

      <div className="personal-read-section">
        <h3>Sobre mí</h3>
        <p>{profile?.bio || 'Todavía no agregaste una descripción.'}</p>
      </div>

      <div className="personal-read-section">
        <h3>Redes sociales</h3>

        {socialNetworks.length === 0 ? (
          <p>Todavía no agregaste redes sociales.</p>
        ) : (
          <ul className="personal-read-socials">
            {socialNetworks.map((network, index) => (
              <li key={index}>
                <strong>{network.name}</strong>
                <a
                  href={network.link}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  {network.link}
                </a>
              </li>
            ))}
          </ul>
        )}
      </div>

    </section>

    {/* Intereses y preferencias en su propio contenedor, con su botón Editar */}
    <InterestsStep onboarding={false} />

    <Link to="/home" className="personal-back personal-summary-back">
      Volver al inicio
    </Link>
    </>
  );
}