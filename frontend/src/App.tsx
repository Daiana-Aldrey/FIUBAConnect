import { Navigate, Route, Routes } from 'react-router-dom';
import LoginStep from './pages/LoginStep';
import AvatarStep from './pages/AvatarStep';
import InterestsStep from './pages/InterestsStep';
import HomePage from './pages/HomePage';
import RequireOnboarded from './components/RequireOnboarded';

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<LoginStep />} />
      <Route path="/onboarding/avatar" element={<AvatarStep />} />
      <Route path="/onboarding/interests" element={<InterestsStep />} />
      <Route path="/home" element={<RequireOnboarded><HomePage /></RequireOnboarded>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
