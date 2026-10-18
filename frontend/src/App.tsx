import { Navigate, Route, Routes } from 'react-router-dom';
import LoginStep from './pages/LoginStep';
import AvatarStep from './pages/AvatarStep';
import InterestsStep from './pages/InterestsStep';
import HomePage from './pages/HomePage';
import RequireSession from './components/RequireSession';
import AppLayout from './layouts/AppLayout';

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<LoginStep />} />
      <Route element={<RequireSession key="onboarding" onboarding="pending" />}>
        <Route path="/onboarding/avatar" element={<AvatarStep />} />
        <Route path="/onboarding/interests" element={<InterestsStep />} />
      </Route>
      <Route element={<RequireSession key="app" onboarding="completed" />}>
        <Route element={<AppLayout />}>
          <Route path="/home" element={<HomePage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
