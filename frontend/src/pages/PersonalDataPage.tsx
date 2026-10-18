import { useEffect, useState, type FormEvent } from 'react';
import HomeSidebar from '../components/HomeSidebar';
import PersonalDataSummary from '../components/PersonalDataSummary';
import PersonalDataForm from '../components/PersonalDataForm';
import OnboardingLayout from '../components/OnboardingLayout';
import {
  fetchPersonalProfile,
  fetchCareers,
  fetchSocialNetworks,
  saveSocialNetworks,
  type SocialNetwork,
  savePersonalProfile,
  type PersonalProfile,
  type Career,
} from '../api/profile';
import '../styles/home.css';
import '../styles/personal-data.css';

export default function PersonalDataPage({ onboarding = false }: { onboarding?: boolean }) {
  const [profile, setProfile] = useState<PersonalProfile | null>(null);
  const [careers, setCareers] = useState<Career[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [saveError, setSaveError] = useState('');
  const [success, setSuccess] = useState('');
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState(false);
  const [savedNetworks, setSavedNetworks] = useState<SocialNetwork[]>([]);
  const [socialNetworks, setSocialNetworks] = useState<SocialNetwork[]>([]);

  useEffect(() => {
    let active = true;

    Promise.all([fetchPersonalProfile(), fetchCareers(), fetchSocialNetworks()])
      .then(([personalData, careersData, networksData]) => {
        if (!active) return;
        setProfile(personalData);
        setCareers(careersData);
        setSocialNetworks(networksData);
        setSavedNetworks(networksData);
      })
      .catch(() => {
        if (active) {
          setError('No se pudo cargar tu perfil. Intentá nuevamente.');
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, []);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const fields = new FormData(event.currentTarget);
    const firstName = String(fields.get('firstName') ?? '').trim();
    const lastName = String(fields.get('lastName') ?? '').trim();
    const careerCode = String(fields.get('careerCode') ?? '');
    const phone = String(fields.get('phone') ?? '').trim();
    const bio = String(fields.get('bio') ?? '').trim();

    if (firstName.length < 3 || firstName.length > 30) {
      setSaveError('El nombre debe tener entre 3 y 30 caracteres.');
      return;
    }

    if (lastName.length < 3 || lastName.length > 30) {
      setSaveError('El apellido debe tener entre 3 y 30 caracteres.');
      return;
    }

    if (!careers.some((career) => career.code === careerCode)) {
      setSaveError('Seleccioná una carrera válida.');
      return;
    }

    const networksToSave = socialNetworks
      .map((network) => ({
        name: network.name.trim(),
        link: network.link.trim(),
      }))
      .filter((network) => network.name || network.link);

    if (networksToSave.some((network) => !network.name || !network.link)) {
      setSaveError('Cada red social debe tener un nombre y un enlace.');
      return;
    }

    if (networksToSave.length > 10) {
      setSaveError('Podés agregar hasta 10 redes sociales.');
      return;
    }

    const names = networksToSave.map((network) => network.name.toLowerCase());
    if (new Set(names).size !== names.length) {
      setSaveError('No podés repetir una red social.');
      return;
    }

    for (const network of networksToSave) {
      try {
        const url = new URL(network.link);
        if (!['http:', 'https:'].includes(url.protocol) || !url.hostname) {
          throw new Error('URL inválida');
        }
      } catch {
        setSaveError('Ingresá un enlace válido para ' + network.name + '.');
        return;
      }
    }

    setSaving(true);
    setSaveError('');
    setSuccess('');

    let personalDataSaved = false;

    try {
      const result = await savePersonalProfile({
        firstName,
        lastName,
        careerCode,
        phone,
        bio,
      });

      setProfile(result.profile);
      personalDataSaved = true;
      const updatedNetworks = await saveSocialNetworks(networksToSave);
      setSocialNetworks(updatedNetworks);
      setSavedNetworks(updatedNetworks);
      setSuccess(result.message);
      if (!onboarding) setEditing(false);
    } catch (error) {
      const message =
        error instanceof Error ? error.message : 'Error al guardar el perfil.';

      setSaveError(
        personalDataSaved
          ? 'Los datos personales se guardaron, pero las redes no: ' + message
          : message
      );

      if (personalDataSaved) {
        setSuccess('');
      }
    } finally {
      setSaving(false);
    }
  }

  const content = (
    <>
          <p className="home-eyebrow">MI PERFIL</p>
          <h1 className="personal-title">Datos personales</h1>
          <p className="personal-description">
            Completá o actualizá tu información para mantener tu perfil al día.
          </p>

          {loading && <p>Cargando tus datos personales...</p>}
          {error && <p role="alert">{error}</p>}


          {!loading && !error && !onboarding && !editing && (
            <PersonalDataSummary
              profile={profile}
              socialNetworks={socialNetworks}
              onEdit={() => {
                setSaveError('');
                setSuccess('');
                setEditing(true);
              }}
            />
          )}

          {!loading && !error && success && !editing && !onboarding && (
            <p className="personal-feedback personal-feedback-success" role="status">
              {success}
            </p>
          )}

          {!loading && !error && (onboarding || editing) && (
            <PersonalDataForm
              profile={profile}
              careers={careers}
              socialNetworks={socialNetworks}
              saveError={saveError}
              success={success}
              saving={saving}
              onboarding={onboarding}
              onSubmit={handleSubmit}
              onFormChange={() => {
                setSaveError('');
                setSuccess('');
              }}
              onNetworksChange={(networks) => {
                setSocialNetworks(networks);
                setSaveError('');
                setSuccess('');
              }}
              onCancel={() => {
                setSocialNetworks(savedNetworks);
                setSaveError('');
                setSuccess('');
                setEditing(false);
              }}
            />
          )}
    </>
  );

  if (onboarding) {
    return (
      <OnboardingLayout currentStep={1} completedSteps={1} hideUpcomingSteps>
        <section className="personal-onboarding">{content}</section>
      </OnboardingLayout>
    );
  }

  return (
    <div className="home personal-page">
      <HomeSidebar />
      <div className="home-workspace">
        <header className="home-topbar">
          <nav className="home-breadcrumb" aria-label="Ubicación">
            <span>FIUBA Connect</span>
            <span>/</span>
            <strong>Datos personales</strong>
          </nav>
        </header>
        <main className="home-main">{content}</main>
      </div>
    </div>
  );
}
