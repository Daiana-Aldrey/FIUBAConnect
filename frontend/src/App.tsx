import { useEffect } from 'react';
import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import LoginStep from './pages/LoginStep';
import AvatarStep from './pages/AvatarStep';
import InterestsStep from './pages/InterestsStep';
import HomePage from './pages/HomePage';
import SituacionAcademicaPage from './pages/SituacionAcademicaPage';
import PersonalDataPage from './pages/PersonalDataPage';
import RequirePersonalData from './components/RequirePersonalData';
import RequireSession from './components/RequireSession';
import AppLayout from './layouts/AppLayout';
import AgendaPage from './pages/AgendaPage';
import WorkGroupsPage from './pages/WorkGroupsPage';
import ConnectionsPage from './pages/ConnectionsPage';
import ExchangePage from './pages/ExchangePage';
import { exchangeGateway } from './features/exchange/gateway';
import Planificador from './pages/Planificador';
import UniversityLifePage from './pages/UniversityLifePage';
import CampusMapPage from './pages/CampusMapPage';
import ReviewsPage from './pages/ReviewsPage';
import ForosPage from './pages/ForosPage';
import ForumThreadPage from './pages/ForumThreadPage';
import SubjectForumPage from './pages/SubjectForumPage';
import PostDetailPage from './pages/PostDetailPage';
import NotificationsPage from './pages/NotificationsPage';
import ActivityPage from './pages/ActivityPage';
import LibraryPage from './pages/LibraryPage';
import PublicProfilePage from './pages/PublicProfilePage';
import ChatPage from './pages/ChatPage';

export default function App() {
  const { pathname } = useLocation();

  useEffect(() => {
    window.scrollTo(0, 0);
  }, [pathname]);

  return (
    <Routes>
      <Route path="/" element={<LoginStep />} />

      <Route element={<RequireSession key="onboarding" onboarding="pending" />}>
        <Route
          path="/onboarding/datos-personales"
          element={<PersonalDataPage onboarding />}
        />
        <Route
          path="/onboarding/avatar"
          element={<RequirePersonalData><AvatarStep /></RequirePersonalData>}
        />
        <Route
          path="/onboarding/interests"
          element={<RequirePersonalData><InterestsStep /></RequirePersonalData>}
        />
      </Route>

      <Route element={<RequireSession key="app" onboarding="completed" />}>
        <Route element={<AppLayout />}>
          <Route path="/home" element={<HomePage />} />
          <Route path="/vida-universitaria" element={<UniversityLifePage />} />
          <Route path="/vida-universitaria/reviews" element={<ReviewsPage />} />
          <Route path="/vida-universitaria/mapa" element={<CampusMapPage />} />
          <Route path="/situacion-academica" element={<SituacionAcademicaPage />} />
          <Route path="/agenda" element={<AgendaPage />} />
          <Route path="/conexiones" element={<ConnectionsPage />} />
          <Route path="/conexiones/chat" element={<ChatPage />} />
          <Route path="/conexiones/chat/:conversationId" element={<ChatPage />} />
          <Route path="/chat" element={<Navigate to="/conexiones/chat" replace />} />
          <Route path="/chat/:conversationId" element={<ChatPage />} />
          <Route path="/mensajes" element={<Navigate to="/conexiones/chat" replace />} />
          <Route path="/mensajes/:conversationId" element={<ChatPage />} />
          <Route path="/conexiones/grupos-de-trabajo" element={<Navigate to="/vida-universitaria/grupos-de-trabajo" replace />} />
          <Route path="/vida-universitaria/grupos-de-trabajo" element={<WorkGroupsPage />} />
          <Route path="/perfil/:userId" element={<PublicProfilePage />} />
          <Route path="/conexiones/cambio-comision" element={<Navigate to="/vida-universitaria/cambio-comision" replace />} />
          <Route path="/vida-universitaria/cambio-comision" element={<ExchangePage gateway={exchangeGateway} />} />
          <Route path="/planificador" element={<Planificador />} />
          <Route path="/asistente" element={<Navigate to="/home" replace />} />
          <Route path="/foros" element={<ForosPage />} />
          <Route path="/foros/c/:professorshipId" element={<ForumThreadPage />} />
          <Route path="/foros/m/:subjectCode" element={<SubjectForumPage />} />
          <Route path="/foros/p/:postId" element={<PostDetailPage />} />
          <Route path="/notificaciones" element={<NotificationsPage />} />
          <Route path="/foros/notificaciones" element={<NotificationsPage />} />
          <Route path="/actividad" element={<ActivityPage />} />
          <Route path="/biblioteca" element={<LibraryPage />} />
          <Route path="/perfil/datos-personales" element={<PersonalDataPage />} />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}