import PageHeading from '../components/PageHeading';
import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import PersonalDataSummary from '../components/PersonalDataSummary';
import PersonalDataForm from '../components/PersonalDataForm';
import OnboardingLayout from '../components/OnboardingLayout';
import { DEFAULT_TOAST_DURATION, useAutoDismiss } from '../hooks/useAutoDismiss';
import { fetchCurrentUser, getCachedCurrentUser } from '../api/auth';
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
  const navigate = useNavigate();
  const [profile, setProfile] = useState<PersonalProfile | null>(null);
  const [careers, setCareers] = useState<Career[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [saveError, setSaveError] = useAutoDismiss('');
  const [success, setSuccess] = useAutoDismiss('');
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState(false);
  const [savedNetworks, setSavedNetworks] = useState<SocialNetwork[]>([]);
  const [socialNetworks, setSocialNetworks] = useState<SocialNetwork[]>([]);

  useEffect(() => {
    let active = true;

    setLoading(true);
    setError('');

    Promise.all([
      fetchPersonalProfile(),
      fetchCareers(),
      fetchSocialNetworks(),
      // La precarga es opcional: si falla, se pueden completar los campos a mano.
      onboarding
        ? (getCachedCurrentUser()
            ? Promise.resolve(getCachedCurrentUser())
            : fetchCurrentUser().catch(() => null))
        : Promise.resolve(null),
    ])
      .then(([personalData, careersData, networksData, googleUser]) => {
        if (!active) return;
        // Inicializar antes de montar el formulario evita pisar lo que se escriba.
        // Los datos guardados tienen prioridad sobre los valores de Google.
        setProfile(onboarding && googleUser ? {
          ...personalData,
          firstName: personalData.firstName?.trim()
            ? personalData.firstName : googleUser.givenName?.trim() || null,
          lastName: personalData.lastName?.trim()
            ? personalData.lastName : googleUser.familyName?.trim() || null,
        } : personalData);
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
  }, [onboarding]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const fields = new FormData(event.currentTarget);
    const firstName = String(fields.get('firstName') ?? '').trim();
    const lastName = String(fields.get('lastName') ?? '').trim();
    const careerCode = String(fields.get('careerCode') ?? '');
    const phone = String(fields.get('phone') ?? '').trim();
    const bio = String(fields.get('bio') ?? '').trim();
    const padron = String(fields.get('padron') ?? '').trim();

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
        padron,
        firstName,
        lastName,
        careerCode,
        phone,
        bio,
      });

      setProfile(result.profile);
      window.dispatchEvent(new Event('profileUpdated'));
      personalDataSaved = true;
      const updatedNetworks = await saveSocialNetworks(networksToSave);
      setSocialNetworks(updatedNetworks);
      setSavedNetworks(updatedNetworks);
      setSuccess(result.message);

      if (onboarding) {
        setTimeout(() => {
          navigate('/onboarding/avatar');
        }, DEFAULT_TOAST_DURATION);
      } else {
        setEditing(false);
      }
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
      <PageHeading eyebrow="MI PERFIL" title="Datos personales" description="Completá o actualizá tu información para mantener tu perfil al día." />

      {loading && <p>Cargando tus datos personales...</p>}
      {error && <p className="inline-error-message" role="alert" style={{ marginBottom: 16 }}>{error}</p>}

      {!loading && !error && !onboarding && !editing && (
        <PersonalDataSummary
          profile={profile}
          socialNetworks={socialNetworks}
          onAvatarChange={(avatarUrl) =>
            setProfile((prev) => (prev ? { ...prev, avatarUrl } : prev))
          }
          onEdit={() => {
            setSaveError('');
            setSuccess('');
            setEditing(true);
          }}
        />
      )}

      {!loading && !error && success && !editing && !onboarding && (
        <p className="personal-feedback personal-feedback-success toast-notification toast-notification--success" role="status">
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
      <OnboardingLayout currentStep={1} completedSteps={1} hideUpcomingSteps showLogout>
        <section className="personal-onboarding">{content}</section>
      </OnboardingLayout>
    );
  }

  return <section className="personal-page">{content}</section>;
}