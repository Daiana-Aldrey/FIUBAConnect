import { useEffect } from 'react';
import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import LoginStep from './pages/LoginStep';
import AvatarStep from './pages/AvatarStep';
import InterestsStep from './pages/InterestsStep';
import HomePage from './pages/HomePage';
import PersonalDataPage from './pages/PersonalDataPage';
import RequireOnboarded from './components/RequireOnboarded';
import RequirePersonalData from './components/RequirePersonalData';

export default function App() {
  const { pathname } = useLocation();

  useEffect(() => {
    window.scrollTo(0, 0);
  }, [pathname]);

  return (
    <Routes>
      <Route path="/" element={<LoginStep />} />
      <Route path="/onboarding/datos-personales" element={<PersonalDataPage onboarding />} />
      <Route path="/onboarding/avatar" element={<RequirePersonalData><AvatarStep /></RequirePersonalData>} />
      <Route path="/onboarding/interests" element={<RequirePersonalData><InterestsStep /></RequirePersonalData>} />
      <Route path="/home" element={<RequireOnboarded><HomePage /></RequireOnboarded>} />
        <Route path="/perfil/datos-personales" element={<RequireOnboarded><PersonalDataPage /></RequireOnboarded>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
