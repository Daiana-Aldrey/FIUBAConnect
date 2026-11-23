import { useEffect } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import type { PersonalProfile, SocialNetwork } from '../api/profile';
import InterestsStep from '../pages/InterestsStep';
import AvatarStep from '../pages/AvatarStep';

type ProfileTab = 'datos' | 'avatar' | 'intereses';

const TABS: { id: ProfileTab; label: string }[] = [
  { id: 'datos', label: 'Datos y redes' },
  { id: 'avatar', label: 'Avatar' },
  { id: 'intereses', label: 'Intereses y preferencias' },
];

interface Props {
  profile: PersonalProfile | null;
  socialNetworks: SocialNetwork[];
  onAvatarChange?: (avatarUrl: string | null) => void;
  onEdit: () => void;
}

export default function PersonalDataSummary({
  profile,
  socialNetworks,
  onAvatarChange,
  onEdit,
}: Props) {
  const [searchParams, setSearchParams] = useSearchParams();
  const requested = searchParams.get('tab');
  const tab: ProfileTab = requested === 'avatar' || requested === 'intereses' ? requested : 'datos';

  useEffect(() => {
    document.getElementById(`personal-tab-${tab}`)
      ?.scrollIntoView({ behavior: 'smooth', block: 'nearest', inline: 'nearest' });
  }, [tab]);

  return (
    <>
    <div className="personal-tabs" role="tablist" aria-label="Secciones del perfil">
      {TABS.map(t => (
        <button
          key={t.id}
          type="button"
          role="tab"
          id={`personal-tab-${t.id}`}
          aria-selected={tab === t.id}
          aria-controls={`personal-panel-${t.id}`}
          className={`personal-tabs__tab${tab === t.id ? ' personal-tabs__tab--active' : ''}`}
          onClick={() => setSearchParams(t.id === 'datos' ? {} : { tab: t.id }, { replace: true })}
        >
          {t.label}
        </button>
      ))}
    </div>

    {tab === 'datos' && (
    <section className="home-panel personal-summary" role="tabpanel" id="personal-panel-datos" aria-labelledby="personal-tab-datos">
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

        <button
          type="button"
          className="personal-edit-button"
          onClick={onEdit}
        >
          Editar
        </button>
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
    )}

    {tab === 'intereses' && (
      <div role="tabpanel" id="personal-panel-intereses" aria-labelledby="personal-tab-intereses">
        <InterestsStep onboarding={false} />
      </div>
    )}

    {tab === 'avatar' && (
      <div role="tabpanel" id="personal-panel-avatar" aria-labelledby="personal-tab-avatar">
        <AvatarStep
          onboarding={false}
          initialAvatarUrl={profile?.avatarUrl ?? null}
          onAvatarSaved={onAvatarChange}
        />
      </div>
    )}

    <Link to="/home" className="personal-back personal-summary-back">
      Volver al inicio
    </Link>
    </>
  );
}