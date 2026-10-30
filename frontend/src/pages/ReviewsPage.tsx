import { Link } from 'react-router-dom';
import '../styles/connections.css';

export default function ReviewsPage() {
  return <section className="connections-page">
    <Link className="connections-back" to="/vida-universitaria">← Vida universitaria</Link>
    <p className="connections-eyebrow">Comunidad</p>
    <h1>Reviews de cátedras</h1>
    <p className="connections-intro">Experiencias de estudiantes para elegir tu próxima cursada.</p>
  </section>;
}
