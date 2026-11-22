import { useState, type FormEvent } from 'react';
import SocialNetworksFields from './SocialNetworksFields';
import { isCareerEnabled, type Career, type PersonalProfile, type SocialNetwork } from '../api/profile';
import { Icon } from '../components/Icons';

const BIO_MAX_LENGTH = 300;

interface Props {
  profile: PersonalProfile | null;
  careers: Career[];
  socialNetworks: SocialNetwork[];
  saveError: string;
  success: string;
  saving: boolean;
  onboarding: boolean;
  onSubmit: (event: FormEvent<HTMLFormElement>) => void;
  onFormChange: () => void;
  onNetworksChange: (networks: SocialNetwork[]) => void;
  onCancel: () => void;
}

export default function PersonalDataForm({
  profile,
  careers,
  socialNetworks,
  saveError,
  success,
  saving,
  onboarding,
  onSubmit,
  onFormChange,
  onNetworksChange,
  onCancel,
}: Props) {
  // Estados para controlar los valores y ocultar los tags dinámicamente
  const [padron, setPadron] = useState(profile?.padron ?? '');
  const [firstName, setFirstName] = useState(profile?.firstName ?? '');
  const [lastName, setLastName] = useState(profile?.lastName ?? '');
  const [careerCode, setCareerCode] = useState(profile?.career?.code ?? '');
  const [phone, setPhone] = useState(profile?.phone ?? '');
  const [bio, setBio] = useState(profile?.bio ?? '');

  return (
    <form
      className="home-panel personal-form"
      onSubmit={onSubmit}
      onChange={onFormChange}
    >
      <h2>Información personal</h2>

      <div className="personal-fields">
        <label>
          Correo institucional
          <input
            disabled
            value={profile?.institutionalEmail ?? ''}
            readOnly
          />
        </label>

        {/* Padrón (Obligatorio) */}
        <label className="form-field">
          <div className="label-header">
            <span>Padrón</span>
            {!padron && <span className="required-tag">Obligatorio</span>}
          </div>
          <input
            type="text"
            name="padron"
            value={padron}
            onChange={(e) => setPadron(e.target.value)}
            disabled={Boolean(profile?.padron)}
            required={!profile?.padron}
            pattern=".*\S.*"
            title="Ingresá tu padrón"
          />
        </label>

        {/* Nombre (Obligatorio) */}
        <label className='form-field'>
          <div className="label-header">
            <span>Nombre</span>
            {!firstName && <span className="required-tag">Obligatorio</span>}
          </div>
          <input
            name="firstName"
            value={firstName}
            onChange={(e) => setFirstName(e.target.value)}
            minLength={3}
            maxLength={30}
            required
          />
        </label>

        {/* Apellido (Obligatorio) */}
        <label className='form-field'>
          <div className="label-header">
            <span>Apellido</span>
            {!lastName && <span className="required-tag">Obligatorio</span>}
          </div>
          <input
            name="lastName"
            value={lastName}
            onChange={(e) => setLastName(e.target.value)}
            minLength={3}
            maxLength={30}
            required
          />
        </label>

        {/* Carrera (Obligatorio) */}
        <label className='form-field'>
          <div className="label-header">
            <span>Carrera</span>
            {!careerCode && <span className="required-tag">Obligatorio</span>}
          </div>
          <select
            name="careerCode"
            value={careerCode}
            onChange={(e) => setCareerCode(e.target.value)}
            required
          >
            <option value="" disabled>
              Seleccioná tu carrera
            </option>
            {careers.map((career) => {
              const enabled = isCareerEnabled(career);
              return (
                <option key={career.code} value={career.code} disabled={!enabled}>
                  {enabled ? career.name : `${career.name} (próximamente)`}
                </option>
              );
            })}
          </select>
        </label>

        {/* Teléfono (Opcional) */}
        <label className='form-field'>
          <div className="label-header">
            <span>Teléfono</span>
            {!phone && <span className="opcional-tag">Opcional</span>}
          </div>
          <input
            name="phone"
            type="tel"
            value={phone}
            onChange={(e) => setPhone(e.target.value)}
            maxLength={18}
          />
        </label>

        {/* Descripción personal (Opcional) */}
        <label className="personal-full-width">
          <div className="label-header">
            <span>Descripción personal</span>
            {!bio && <span className="opcional-tag">Opcional</span>}
          </div>
          <textarea
            name="bio"
            rows={4}
            maxLength={BIO_MAX_LENGTH}
            value={bio}
            aria-describedby="bio-counter"
            onChange={(e) => setBio(e.target.value)}
          />
          <span id="bio-counter" className="personal-char-counter" aria-live="polite">
            {bio.length}/{BIO_MAX_LENGTH} caracteres
          </span>
        </label>
      </div>

      <SocialNetworksFields
        networks={socialNetworks}
        onChange={onNetworksChange}
      />

      <div className="form-error-slot" aria-live="polite">
        {saveError && (
          <p className="inline-error-message" role="alert">
            {saveError}
          </p>
        )}
      </div>

      {success && (
        <p className="personal-feedback personal-feedback-success toast-notification toast-notification--success" role="status">
          {success}
        </p>
      )}

      <div className="personal-actions">
        {!onboarding && (
          <button
            type="button"
            className="personal-back"
            onClick={onCancel}
          >
            Cancelar
          </button>
        )}

        <button
          type="submit"
          className="btn btn--primary"
          disabled={saving}
        >
          {saving ? 'Guardando...' : 'Guardar cambios'}
          {!saving && <Icon name="arrow" size={18} />}
        </button>

      </div>
    </form>
  );
}
