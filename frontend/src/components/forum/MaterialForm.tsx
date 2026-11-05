import { readCsrfToken } from '../../api/csrf';
import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';

type ForumDto = {
  id: number;
  name: string;
  subject: { code: string; name: string };
  professors: string[];
  posts_count: number;
};

type ForumsResponse = {
  mine: ForumDto[];
  others: ForumDto[];
};

type Topic = { id: number; name: string };

export default function MaterialForm({
  preselectedSubjectCode,
  preselectedProfessorshipId,
}: {
  preselectedSubjectCode?: string;
  preselectedProfessorshipId?: string | number;
}) {
  const navigate = useNavigate();
  const [forums, setForums] = useState<ForumsResponse | null>(null);
  const [loadingForums, setLoadingForums] = useState(true);
  const [subjectCode, setSubjectCode] = useState<string>(preselectedSubjectCode || '');
  const [professorshipId, setProfessorshipId] = useState<string>(preselectedProfessorshipId ? String(preselectedProfessorshipId) : '');
  const [topics, setTopics] = useState<Topic[]>([]);
  const [topicId, setTopicId] = useState<string>('');
  const [materialKind, setMaterialKind] = useState<string>('');
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [links, setLinks] = useState<string[]>(['']);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    fetch('/api/forums/professorships', { credentials: 'include' })
      .then(r => r.json())
      .then((json: ForumsResponse) => { if (!cancelled) { setForums(json); setLoadingForums(false); } })
      .catch(() => { if (!cancelled) setLoadingForums(false); });
    return () => { cancelled = true; };
  }, []);

  useEffect(() => {
    if (!subjectCode) {
      setTopics([]);
      setTopicId('');
      return;
    }
    let cancelled = false;
    fetch(`/api/forums/subjects/${encodeURIComponent(subjectCode)}/topics`, { credentials: 'include' })
      .then(r => r.json())
      .then((json: Topic[]) => { if (!cancelled) setTopics(json); })
      .catch(() => { if (!cancelled) setTopics([]); });
    return () => { cancelled = true; };
  }, [subjectCode]);

  useEffect(() => {
    if (preselectedSubjectCode && subjectCode !== preselectedSubjectCode) {
      setSubjectCode(preselectedSubjectCode);
    }
  }, [preselectedSubjectCode]);

  useEffect(() => {
    if (preselectedProfessorshipId && professorshipId !== String(preselectedProfessorshipId)) {
      setProfessorshipId(String(preselectedProfessorshipId));
    }
  }, [preselectedProfessorshipId]);

  const subjects = useMemo(() => {
    if (!forums) return [];
    const map = new Map<string, { code: string; name: string; professorships: { id: number; name: string }[] }>();
    const all = [...forums.mine, ...forums.others];
    all.forEach(f => {
      const code = f.subject.code;
      if (!map.has(code)) map.set(code, { code, name: f.subject.name, professorships: [] });
      map.get(code)!.professorships.push({ id: f.id, name: f.name });
    });
    return Array.from(map.values()).sort((a, b) => a.name.localeCompare(b.name));
  }, [forums]);

  const currentSubject = subjects.find(s => s.code === subjectCode);
  const professorshipOptions = currentSubject ? currentSubject.professorships : [];

  const addLink = () => {
    if (links.length < 5) setLinks([...links, '']);
  };
  const removeLink = (i: number) => {
    setLinks(links.filter((_, idx) => idx !== i));
  };
  const updateLink = (i: number, v: string) => {
    const next = [...links];
    next[i] = v;
    setLinks(next);
  };

  function validate() {
    const e: Record<string, string> = {};
    if (!subjectCode) e.subject_code = 'La materia es obligatoria';
    if (!topicId) e.topic_id = 'El tema es obligatorio';
    if (!materialKind) e.material_kind = 'La clasificación es obligatoria';
    const t = title.trim();
    if (!t) e.title = 'El título es obligatorio';
    else if (t.length > 200) e.title = 'El título no puede superar 200 caracteres';
    const b = body.trim();
    if (!b) e.body = 'El cuerpo es obligatorio';
    else if (b.length > 4000) e.body = 'El cuerpo no puede superar 4000 caracteres';
    const filtered = links.map(l => l.trim()).filter(l => l !== '');
    if (filtered.length === 0) e.links = 'Se requiere al menos un link';
    else if (filtered.length > 5) e.links = 'Máximo 5 links';
    else {
      const seen = new Set<string>();
      for (const url of filtered) {
        if (seen.has(url)) {
          e.links = 'No se permiten links repetidos';
          break;
        }
        seen.add(url);
      }
    }
    return e;
  }

  async function handleSubmit(ev: React.FormEvent) {
    ev.preventDefault();
    const e = validate();
    setErrors(e);
    if (Object.keys(e).length) return;
    setSubmitting(true);
    try {
      const token = readCsrfToken();
      const filteredLinks = links.map(l => l.trim()).filter(l => l !== '');
      const res = await fetch('/api/forums/posts/materials', {
        method: 'POST',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          ...(token ? { 'X-XSRF-TOKEN': token } : {}),
        },
        body: JSON.stringify({
          subject_code: subjectCode,
          professorship_id: professorshipId ? Number(professorshipId) : null,
          topic_id: Number(topicId),
          material_kind: materialKind,
          title: title.trim(),
          body: body.trim(),
          links: filteredLinks,
        }),
      });
      if (!res.ok) {
        const data = await res.json().catch(() => null);
        if (data?.errors) {
          const map: Record<string, string> = {};
          data.errors.forEach((err: { field: string; message: string }) => { map[err.field] = err.message; });
          setErrors(map);
        } else {
          setErrors({ submit: 'No se pudo crear el material' });
        }
        return;
      }
      const created = await res.json();
      navigate(`/foros/p/${created.id}`);
    } catch {
      setErrors({ submit: 'No se pudo crear el material. Revisá tu conexión e intentá nuevamente.' });
    } finally {
      setSubmitting(false);
    }
  }

  if (loadingForums) return <p className="lead">Cargando formulario…</p>;

  return (
    <section style={{ border: '1px solid var(--app-border)', borderRadius: 12, padding: 16, marginBottom: 16 }}>
      <h2 className="title">Compartir material</h2>
      <form onSubmit={handleSubmit}>
        <div style={{ display: 'grid', gap: 12, gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))' }}>
          <label>
            <span className="field-label">Materia {!subjectCode && <span className="required-tag">Obligatorio</span>}</span>
            <select value={subjectCode} onChange={e => { setSubjectCode(e.target.value); setProfessorshipId(''); setTopicId(''); setErrors({}); }}>
              <option value="">Seleccionar materia</option>
              {subjects.map(s => <option key={s.code} value={s.code}>{s.name} ({s.code})</option>)}
            </select>
            <p className="forum-field-error-slot" role={errors.subject_code ? 'alert' : undefined}>{errors.subject_code}</p>
          </label>
          <label>
            <span className="field-label">Cátedra {!professorshipId && <span className="opcional-tag">Opcional</span>}</span>
            <select value={professorshipId} onChange={e => { setProfessorshipId(e.target.value); setErrors({}); }} disabled={!subjectCode}>
              <option value="">Seleccionar cátedra (opcional)</option>
              {professorshipOptions.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}
            </select>
          </label>
          <label>
            <span className="field-label">Tema {!topicId && <span className="required-tag">Obligatorio</span>}</span>
            <select value={topicId} onChange={e => { setTopicId(e.target.value); setErrors({}); }} disabled={!subjectCode}>
              <option value="">Seleccionar tema</option>
              {topics.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
            </select>
            <p className="forum-field-error-slot" role={errors.topic_id ? 'alert' : undefined}>{errors.topic_id}</p>
          </label>
          <label>
            <span className="field-label">Clasificación {!materialKind && <span className="required-tag">Obligatorio</span>}</span>
            <select value={materialKind} onChange={e => { setMaterialKind(e.target.value); setErrors({}); }}>
              <option value="">Seleccionar clasificación</option>
              <option value="APUNTE">Apunte</option>
              <option value="EJERCICIO_RESUELTO">Ejercicio resuelto</option>
              <option value="RESUMEN">Resumen</option>
              <option value="OTRO">Otro</option>
            </select>
            <p className="forum-field-error-slot" role={errors.material_kind ? 'alert' : undefined}>{errors.material_kind}</p>
          </label>
        </div>
        <label style={{ display: 'block', marginTop: 12 }}>
          <span className="field-label">Título {!title.trim() && <span className="required-tag">Obligatorio</span>}</span>
          <input value={title} onChange={e => { setTitle(e.target.value); setErrors({}); }} maxLength={200} />
          <p className="forum-field-error-slot" role={errors.title ? 'alert' : undefined}>{errors.title}</p>
        </label>
        <label style={{ display: 'block', marginTop: 12 }}>
          <span className="field-label">Descripción {!body.trim() && <span className="required-tag">Obligatorio</span>}</span>
          <textarea value={body} onChange={e => { setBody(e.target.value); setErrors({}); }} maxLength={4000} rows={6} />
          <p className="forum-field-error-slot" role={errors.body ? 'alert' : undefined}>{errors.body}</p>
        </label>
        <div style={{ marginTop: 12 }}>
          <p className="eyebrow">Links {!links.some(link => link.trim()) && <span className="required-tag">Obligatorio</span>}</p>
          {links.map((l, i) => (
            <div key={i} style={{ display: 'flex', gap: 8, marginBottom: 8 }}>
              <input value={l} onChange={e => updateLink(i, e.target.value)} placeholder="https://" style={{ flex: 1 }} />
              <button type="button" onClick={() => removeLink(i)} disabled={links.length <= 1} style={{ padding: '4px 8px' }}>Quitar</button>
            </div>
          ))}
          <button type="button" onClick={addLink} disabled={links.length >= 5} style={{ padding: '4px 8px' }}>Agregar link</button>
          <p className="forum-field-error-slot" role={errors.links ? 'alert' : undefined}>{errors.links}</p>
        </div>
        <p className="forum-field-error-slot" role={errors.submit ? 'alert' : undefined}>{errors.submit}</p>
        <button type="submit" disabled={submitting} style={{ marginTop: 12, padding: '8px 16px', borderRadius: 8 }}>
          {submitting ? 'Publicando…' : 'Compartir material'}
        </button>
      </form>
    </section>
  );
}
