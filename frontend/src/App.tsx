import { Navigate, Route, Routes } from 'react-router-dom';
import LoginStep from './pages/LoginStep';
import AvatarStep from './pages/AvatarStep';

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<LoginStep />} />
      <Route path="/onboarding/avatar" element={<AvatarStep />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
