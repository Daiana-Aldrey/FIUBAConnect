import { Navigate, Route, Routes } from 'react-router-dom';
import LoginStep from './pages/LoginStep';
import AvatarStep from './pages/AvatarStep';
import InterestsStep from './pages/InterestsStep';
import HomePage from './pages/HomePage';
import RequireOnboarded from './components/RequireOnboarded';
import AppLayout from './layouts/AppLayout';

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<LoginStep />} />
      <Route path="/onboarding/avatar" element={<AvatarStep />} />
      <Route path="/onboarding/interests" element={<InterestsStep />} />
      <Route element={<RequireOnboarded><AppLayout /></RequireOnboarded>}>
        <Route path="/home" element={<HomePage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
