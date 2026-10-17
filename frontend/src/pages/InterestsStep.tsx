import { useNavigate } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';

/** Paso opcional: la selección de intereses se implementará más adelante. */
export default function InterestsStep() {
  const navigate = useNavigate();

  const footer = (
    <>
      <button
        type="button"
        className="btn btn--secondary"
        onClick={() => navigate('/onboarding/avatar')}
      >
        Volver
      </button>
      <button type="button" className="btn btn--primary" onClick={() => navigate('/home')}>
        Omitir por ahora
      </button>
    </>
  );

  return (
    <OnboardingLayout currentStep={3} completedSteps={1} footer={footer}>
      <p className="eyebrow">Encontrá tu comunidad</p>
      <h2 className="title">Elegí tus intereses</h2>
      <p className="lead">
        Próximamente vas a poder elegir tus materias e intereses. Por ahora, podés omitir este paso.
      </p>
    </OnboardingLayout>
  );
}
