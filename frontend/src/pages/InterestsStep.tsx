import { useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { completeOnboarding } from '../api/onboarding';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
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

export default function InterestsStep() {
  const navigate = useNavigate();
  const [selected, setSelected] = useState<InterestId[]>([]);
  const [campus, setCampus] = useState<CampusId | ''>('');
  const [shift, setShift] = useState<ShiftId | ''>('');
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useAutoDismiss('');

  const toggleInterest = (id: InterestId) => {
    setSaveError('');
    setSelected((current) =>
      current.includes(id) ? current.filter((item) => item !== id) : [...current, id],
    );
  };

  const canFinish = selected.length >= MIN_INTERESTS && campus !== '' && shift !== '';

  const handleFinish = async () => {
    if (saving) return;
    if (!canFinish) {
      const missing = [];
      if (selected.length < MIN_INTERESTS) missing.push(`al menos ${MIN_INTERESTS} intereses`);
      if (!campus) missing.push('una sede');
      if (!shift) missing.push('un turno');
      setSaveError(`Para continuar, elegí ${missing.join(', ')}.`);
      return;
    }

    const preferences: OnboardingPreferences = { interests: selected, campus, shift };
    setSaving(true);
    setSaveError('');
    try {
      await completeOnboarding(preferences);
      navigate('/home', { replace: true });
    } catch {
      setSaveError('No pudimos guardar tus datos. Intentá de nuevo.');
      setSaving(false);
    }
  };

  const counterText =
    selected.length === 1 ? '1 interés seleccionado' : `${selected.length} intereses seleccionados`;

  const footer = (
    <>
      <button type="button" className="btn btn--secondary" onClick={() => navigate('/onboarding/avatar')}>
        Volver
      </button>

      <button type="button" className="btn btn--primary" disabled={saving} onClick={handleFinish}>
        <ArrowRightIcon />
        {saving ? 'Guardando...' : 'Entrar a FIUBA Connect'}
      </button>
    </>
  );

  return (
    <OnboardingLayout currentStep={3} completedSteps={2} footer={footer} className="onboarding--interests" showLogout>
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
              <select value={campus} onChange={(e) => {
                setCampus(e.target.value as CampusId | '');
                setSaveError('');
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
              <select value={shift} onChange={(e) => {
                setShift(e.target.value as ShiftId | '');
                setSaveError('');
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

        {saveError && <div className="toast-notification toast-notification--error" role="alert">{saveError}</div>}
      </section>
    </OnboardingLayout>
  );
}