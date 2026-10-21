import type { FormEvent } from 'react';
import { Link } from 'react-router-dom';
import SocialNetworksFields from './SocialNetworksFields';
import type { Career, PersonalProfile, SocialNetwork } from '../api/profile';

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
  return (
    <form
      className="home-panel personal-form"
      onSubmit={onSubmit}
      onChange={onFormChange}
    >
      <h2>Información personal</h2>
      <p>Los campos marcados con * son obligatorios.</p>

      <div className="personal-fields">
        <label>
          Correo institucional
          <input
            disabled
            value={profile?.institutionalEmail ?? ''}
            readOnly
          />
        </label>

        <label>
          Padrón
          <input
            type="text"
            name="padron"
            defaultValue={profile?.padron ?? ''}
            disabled={Boolean(profile?.padron)} 
            placeholder={profile?.padron ? '' : ''}
          />
        </label>

        <label>
          Nombre *
          <input
            name="firstName"
            defaultValue={profile?.firstName ?? ''}
            minLength={3}
            maxLength={30}
            required
          />
        </label>

        <label>
          Apellido *
          <input
            name="lastName"
            defaultValue={profile?.lastName ?? ''}
            minLength={3}
            maxLength={30}
            required
          />
        </label>

        <label>
          Carrera *
          <select
            name="careerCode"
            defaultValue={profile?.career?.code ?? ''}
            required
          >
            <option value="" disabled>
              Seleccioná tu carrera
            </option>
            {careers.map((career) => (
              <option key={career.code} value={career.code}>
                {career.name}
              </option>
            ))}
          </select>
        </label>

        <label>
          Teléfono
          <input
            name="phone"
            type="tel"
            defaultValue={profile?.phone ?? ''}
            maxLength={18}
          />
        </label>

        <label className="personal-full-width">
          Descripción personal
          <textarea
            name="bio"
            rows={4}
            maxLength={300}
            defaultValue={profile?.bio ?? ''}
          />
        </label>
      </div>

      <SocialNetworksFields
        networks={socialNetworks}
        onChange={onNetworksChange}
      />

      {saveError && (
        <p className="personal-feedback personal-feedback-error" role="alert">
          {saveError}
        </p>
      )}

      {success && (
        <p className="personal-feedback personal-feedback-success" role="status">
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

        <button type="submit" disabled={saving}>
          {saving ? 'Guardando...' : 'Guardar cambios'}
        </button>

        {onboarding && success && (
          <Link to="/onboarding/avatar" className="personal-back">
            Continuar al avatar
          </Link>
        )}

        {!onboarding && (
          <Link
            to="/perfil/avatar"
            className="personal-back"
            style={{ textDecoration: 'none', textAlign: 'center' }}
          >
            Cambiar avatar
          </Link>
        )}
      </div>
    </form>
  );
}
