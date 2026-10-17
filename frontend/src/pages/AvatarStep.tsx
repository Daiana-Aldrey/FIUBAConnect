import { useNavigate } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';

/** Paso opcional: la personalización del avatar se implementará más adelante. */
export default function AvatarStep() {
  const navigate = useNavigate();

  const footer = (
    <>
      <button type="button" className="btn btn--secondary" onClick={() => navigate('/')}>
        Volver
      </button>
      <button
        type="button"
        className="btn btn--primary"
        onClick={() => navigate('/onboarding/interests')}
      >
        Omitir por ahora
      </button>
    </>
  );

  return (
    <OnboardingLayout currentStep={2} completedSteps={1} footer={footer}>
      <p className="eyebrow">Hacelo tuyo</p>
      <h2 className="title">Creá tu avatar</h2>
      <p className="lead">
        La personalización de tu avatar estará disponible próximamente. Por ahora, podés omitir este paso.
      </p>
    </OnboardingLayout>
  );
}
