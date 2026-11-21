import { useEffect, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { completeOnboarding, fetchPreferences, updatePreferences } from '../api/onboarding';
import { getCachedCurrentUser } from '../api/auth';
import { getCachedPersonalProfile } from '../api/profile';
import { markWelcomeTutorialPending } from '../components/WelcomeTutorialModal';
import { SUCCESS_TOAST_DURATION, useAutoDismiss } from '../hooks/useAutoDismiss';
import {
  ArrowRightIcon,
  BookIcon,
  BuildingIcon,
  ChatIcon,
  CheckIcon,
  ChevronDownIcon,
  GridIcon,
  PaletteIcon,
  SearchIcon,
  SparkleIcon,
  UsersIcon,
} from '../components/Icons';
import {
  CAMPUSES,
  INTERESTS,
  MIN_INTERESTS,
  SHIFTS,
  type CampusId,
  type InterestId,
  type OnboardingPreferences,
  type ShiftId,
} from '../data/onboardingOptions';
import '../styles/interests.css';

const INTEREST_ICONS: Record<InterestId, ReactNode> = {
  DEPORTES: <UsersIcon />,
  PROYECTOS: <GridIcon />,
  TUTORIAS: <BookIcon />,
  DESARROLLO: <SparkleIcon />,
  INVESTIGACION: <SearchIcon />,
  CULTURA: <PaletteIcon />,
  EMPRENDIMIENTOS: <BuildingIcon />,
  IDIOMAS: <ChatIcon />,
};

interface InterestsStepProps {
  onboarding?: boolean;
}

export default function InterestsStep({ onboarding = true }: InterestsStepProps) {
  const navigate = useNavigate();
  const [selected, setSelected] = useState<InterestId[]>([]);
  const [campus, setCampus] = useState<CampusId | ''>('');
  const [shift, setShift] = useState<ShiftId | ''>('');
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [saveSuccess, setSaveSuccess] = useAutoDismiss('', SUCCESS_TOAST_DURATION);
  // En el perfil se muestra lo elegido sin poder tocarlo hasta apretar "Editar"
  const [editing, setEditing] = useState(onboarding);
  const [loaded, setLoaded] = useState<OnboardingPreferences | null>(null);

  const restore = (current: OnboardingPreferences) => {
    setSelected(current.interests ?? []);
    setCampus(current.campus ?? '');
    setShift(current.shift ?? '');
  };

  useEffect(() => {
    if (onboarding) return;
    fetchPreferences()
      .then((current) => {
        setLoaded(current);
        restore(current);
      })
      .catch(() => setSaveError('No pudimos cargar tus intereses.'));
  }, [onboarding]);

  const getMissing = (currentSelected: InterestId[], currentCampus: string, currentShift: string) => {
    const missing: string[] = [];
    if (currentSelected.length < MIN_INTERESTS) {
      missing.push(`al menos ${MIN_INTERESTS} intereses`);
    }
    if (!currentCampus) missing.push('sede');
    if (!currentShift) missing.push('turno');
    return missing;
  };

  const toggleInterest = (id: InterestId) => {
    if (!editing) return;
    setSelected((current) => {
      const next = current.includes(id) ? current.filter((item) => item !== id) : [...current, id];
      if (saveError) {
        const missing = getMissing(next, campus, shift);
        if (missing.length === 0) {
          setSaveError('');
        } else {
          setSaveError(`Falta completar: ${missing.join(', ')}.`);
        }
      }
      return next;
    });
  };

  const handleCampusChange = (newCampus: CampusId | '') => {
    setCampus(newCampus);
    if (saveError) {
      const missing = getMissing(selected, newCampus, shift);
      if (missing.length === 0) {
        setSaveError('');
      } else {
        setSaveError(`Falta completar: ${missing.join(', ')}.`);
      }
    }
  };

  const handleShiftChange = (newShift: ShiftId | '') => {
    setShift(newShift);
    if (saveError) {
      const missing = getMissing(selected, campus, newShift);
      if (missing.length === 0) {
        setSaveError('');
      } else {
        setSaveError(`Falta completar: ${missing.join(', ')}.`);
      }
    }
  };

  const canFinish = selected.length >= MIN_INTERESTS && campus !== '' && shift !== '';

  const handleFinish = async () => {
    if (saving) return;
    const missing = getMissing(selected, campus, shift);
    if (!canFinish || !campus || !shift) {
      setSaveError(`Falta completar: ${missing.join(', ')}.`);
      return;
    }

    const preferences: OnboardingPreferences = { interests: selected, campus, shift };
    setSaving(true);
    setSaveError('');
    try {
      if (onboarding) {
        await completeOnboarding(preferences);
        const userKey = getCachedPersonalProfile()?.institutionalEmail || getCachedCurrentUser()?.email || null;
        markWelcomeTutorialPending(userKey);
        navigate('/home', { replace: true, state: { showWelcomeTutorial: true } });
      } else {
        await updatePreferences(preferences);
        setLoaded(preferences);
        setEditing(false);
        setSaving(false);
        setSaveSuccess('Tus intereses y preferencias se guardaron correctamente.');
      }
    } catch {
      setSaveError('No pudimos guardar tus datos. Intentá de nuevo.');
      setSaving(false);
    }
  };

  const counterText =
    selected.length === 1 ? '1 interés seleccionado' : `${selected.length} intereses seleccionados`;

  const footer = onboarding ? (
    <>
      <button type="button" className="btn btn--secondary" onClick={() => navigate('/onboarding/avatar')}>
        Volver
      </button>

      <button type="button" className="btn btn--primary" disabled={saving} onClick={handleFinish}>
        <ArrowRightIcon />
        {saving ? 'Guardando...' : 'Entrar a FIUBA Connect'}
      </button>
    </>
  ) : editing ? (
    <>
      <button
        type="button"
        className="btn btn--secondary"
        onClick={() => {
          if (loaded) restore(loaded);
          setSaveError('');
          setEditing(false);
        }}
      >
        Cancelar
      </button>

      <button type="button" className="btn btn--primary" disabled={saving} onClick={handleFinish}>
        {saving ? 'Guardando...' : 'Guardar cambios'}
      </button>
    </>
  ) : null;

  const content = (
    <>
      <section className="interests-section">
        <p className="eyebrow">Personalizá tu experiencia</p>
        <h2 className="title">¿Qué te interesa?</h2>
        <p className="lead lead--compact">
          Elegí al menos dos temas para recomendarte eventos, proyectos y personas afines.
        </p>

        {/* Grilla de Intereses */}
        <div className="interest-grid" role="group" aria-label="Intereses">
          {INTERESTS.map(({ id, label }) => {
            const isSelected = selected.includes(id);
            return (
              <button
                key={id}
                type="button"
                className={`interest-card${isSelected ? ' interest-card--selected' : ''}`}
                aria-pressed={isSelected}
                disabled={!editing}
                onClick={() => toggleInterest(id)}
              >
                <span className="interest-card__icon">{INTEREST_ICONS[id]}</span>
                <span className="interest-card__label">{label}</span>
                <span className="interest-card__check">{isSelected && <CheckIcon size={16} />}</span>
              </button>
            );
          })}
        </div>

        <p className={`interest-counter${selected.length < MIN_INTERESTS ? ' interest-counter--pending' : ''}`}>
          {selected.length < MIN_INTERESTS
            ? `${counterText} · elegí al menos ${MIN_INTERESTS}`
            : counterText}
        </p>
      </section>

      {/* Preferencias de Sede y Turno (Campos obligatorios con *) */}
      <section className="prefs-section">
        <h2 className="title">¿Cuáles son tus preferencias?</h2>
        <div className="prefs">
          {/* Campo Sede */}
          <label className="prefs__field">
            <span className="field-label">
              Sede {!campus && <span className="required-tag">Obligatorio</span>}
            </span>
            <span className="select">
              <select value={campus} disabled={!editing} onChange={(e) => {
                handleCampusChange(e.target.value as CampusId | '');
              }}>
                <option value="" disabled>
                  Elegí una sede
                </option>
                {CAMPUSES.map(({ id, label }) => (
                  <option key={id} value={id}>
                    {label}
                  </option>
                ))}
              </select>
              <ChevronDownIcon />
            </span>
          </label>

          {/* Campo Turno */}
          <label className="prefs__field">
            <span className="field-label">
              Turno {!shift && <span className="required-tag">Obligatorio</span>}
            </span>
            <span className="select">
              <select value={shift} disabled={!editing} onChange={(e) => {
                handleShiftChange(e.target.value as ShiftId | '');
              }}>
                <option value="" disabled>
                  Elegí un turno
                </option>
                {SHIFTS.map(({ id, label }) => (
                  <option key={id} value={id}>
                    {label}
                  </option>
                ))}
              </select>
              <ChevronDownIcon />
            </span>
          </label>
        </div>

        <div className="form-error-slot" aria-live="polite" style={{ marginTop: 8 }}>
          {saveError && (
            <p className="inline-error-message" role="alert">
              {saveError}
            </p>
          )}
        </div>
        {saveSuccess && (
          <div className="toast-notification toast-notification--success" role="status">
            {saveSuccess}
          </div>
        )}
      </section>
    </>
  );

  // En el perfil se muestra dentro del resumen, con el mismo formato que en el registro
  if (!onboarding) {
    return (
      <section className="home-panel personal-summary onboarding--interests profile-interests">
        <div className="personal-summary-top">
          <div>
            <p className="home-eyebrow">PREFERENCIAS</p>
            <h2>Intereses y preferencias</h2>
          </div>
          {!editing && (
            <button type="button" className="personal-edit-button" onClick={() => setEditing(true)}>
              Editar
            </button>
          )}
        </div>
        {content}
        {footer && (
          <div className="personal-actions" style={{ marginTop: '20px' }}>
            {footer}
          </div>
        )}
      </section>
    );
  }

  return (
    <OnboardingLayout currentStep={3} completedSteps={2} footer={footer} className="onboarding--interests" showLogout>
      {content}
    </OnboardingLayout>
  );
}