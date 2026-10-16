import { useNavigate } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { ArrowRightIcon } from '../components/Icons';

/** Paso 2: avatar. Por ahora es un marcador; se implementa en la HU "Personalizar avatar". */
export default function AvatarStep() {
  const navigate = useNavigate();

  const footer = (
    <>
      <button type="button" className="btn btn--secondary" onClick={() => navigate('/')}>
        Volver
      </button>
      <button type="button" className="btn btn--primary" disabled>
        <ArrowRightIcon />
        Continuar
      </button>
    </>
  );

  return (
    <OnboardingLayout currentStep={2} completedSteps={1} footer={footer}>
      <p className="eyebrow">Hacélo tuyo</p>
      <h2 className="title">Creá tu avatar</h2>
      <p className="lead">Próximamente.</p>
    </OnboardingLayout>
  );
}
