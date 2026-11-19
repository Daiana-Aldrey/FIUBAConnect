import PageHeading from '../components/PageHeading';
import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import RequestForm from '../features/exchange/RequestForm';
import RequestList, { type RequestCardGroup } from '../features/exchange/RequestList';
import MatchPanel from '../features/exchange/MatchPanel';
import type { ExchangeGateway } from '../features/exchange/gateway';
import type { NewExchangeRequest } from '../features/exchange/model';
import { useExchange } from '../features/exchange/useExchange';
import { useAutoDismiss } from '../hooks/useAutoDismiss';
import { findMatchingSubject } from '../utils/subjectQueryMatch';
import '../styles/connections.css';
import '../styles/exchange.css';

type ExchangeTab = 'active' | 'history';

export default function ExchangePage({ gateway }: { gateway?: ExchangeGateway }) {
  const {
    data,
    phase,
    error,
    actionError,
    publishError,
    clearPublishError,
    busy,
    publish,
    cancel,
    cancelMany,
    respond,
    retry,
  } = useExchange(gateway);
  const [searchParams] = useSearchParams();
  const appliedQueryRef = useRef<string | null>(null);
  const [activeTab, setActiveTab] = useState<ExchangeTab>('active');
  const [selectedId, setSelectedId] = useState<string>();
  const [modalOpen, setModalOpen] = useState(false);
  const [modalInitialSubjectId, setModalInitialSubjectId] = useState('');
  const [message, setMessage] = useAutoDismiss('', 3000);
  const detailRef = useRef<HTMLDivElement>(null);

  const requests = data?.requests ?? [];
  const activeRequests = requests.filter(request => ['pending', 'matched'].includes(request.status));
  const historyRequests = requests.filter(request => ['accepted', 'rejected', 'cancelled'].includes(request.status));

  const activeGroups: RequestCardGroup[] = [];
  const groupIndex = new Map<string, RequestCardGroup>();
  for (const req of activeRequests) {
    const key = `${req.subjectId}::${req.currentId}`;
    let group = groupIndex.get(key);
    if (!group) {
      group = {
        key,
        subjectId: req.subjectId,
        subjectName: req.subjectName,
        currentId: req.currentId,
        items: [],
      };
      groupIndex.set(key, group);
      activeGroups.push(group);
    }
    group.items.push(req);
  }

  const historyGroups: RequestCardGroup[] = historyRequests.map(req => ({
    key: req.id,
    subjectId: req.subjectId,
    subjectName: req.subjectName,
    currentId: req.currentId,
    items: [req],
  }));

  const visibleRequests = activeTab === 'active' ? activeRequests : historyRequests;
  const visibleGroups = activeTab === 'active' ? activeGroups : historyGroups;

  useEffect(() => {
    if (phase !== 'ready' || !data?.subjects.length) return;
    const key = searchParams.toString();
    if (!key || appliedQueryRef.current === key) return;
    const match = findMatchingSubject(data.subjects, searchParams);
    appliedQueryRef.current = key;
    if (match) {
      setModalInitialSubjectId(match.id);
      setModalOpen(true);
    }
  }, [phase, data?.subjects, searchParams]);

  const selected = visibleRequests.find(request => request.id === selectedId)
    ?? visibleRequests.find(request => request.status === 'matched')
    ?? visibleRequests[0];

  function openNewRequestModal(subjectId = '') {
    clearPublishError();
    setModalInitialSubjectId(subjectId);
    setModalOpen(true);
  }

  async function onPublish(request: NewExchangeRequest) {
    setMessage('');
    const saved = await publish(request);
    if (saved) {
      setActiveTab('active');
      setSelectedId(undefined);
      setMessage('Solicitud publicada. Podés consultar su estado en Mis solicitudes.');
    }
    return saved;
  }

  async function onCancel(id: string) {
    setMessage('');
    const saved = await cancel(id);
    if (saved) setMessage('Solicitud cancelada.');
    return saved;
  }

  async function onCancelGroup(ids: string[]) {
    setMessage('');
    const saved = await cancelMany(ids);
    if (saved) {
      setMessage(ids.length > 1 ? 'Solicitudes canceladas.' : 'Solicitud cancelada.');
    }
    return saved;
  }

  async function onRespond(id: string, decision: 'accept' | 'reject') {
    setMessage('');
    if (await respond(id, decision)) {
      if (decision === 'accept') {
        setMessage('Respuesta guardada. El estado de la solicitud está actualizado.');
      } else {
        setMessage('Match rechazado. La solicitud fue movida al historial.');
      }
    }
  }

  function onSelect(id: string) {
    setSelectedId(id);
    detailRef.current?.focus();
  }

  return (
    <div className="exchange-page">
      {message && (
        <div className="toast-notification toast-notification--success" role="status">
          {message}
        </div>
      )}
      {actionError && (
        <div className="toast-notification toast-notification--error" role="alert">
          {actionError}
        </div>
      )}

      <Link className="connections-back" to="/vida-universitaria">
        <HomeIcon name="chevron-left" size={16} />Vida universitaria
      </Link>

      <header className="exchange-heading exchange-header-row">
        <div>
          <PageHeading
            eyebrow="Intercambio 1x1"
            title="Cambio de comisión"
            description="Encontrá a alguien que busque el cambio inverso al tuyo."
          />
        </div>
        <button
          type="button"
          className="exchange-button exchange-button--primary exchange-header-cta"
          disabled={phase !== 'ready'}
          onClick={() => openNewRequestModal()}
        >
          <HomeIcon name="plus" size={16} />
          <span>Nueva solicitud</span>
        </button>
      </header>

      {phase === 'unavailable' && (
        <p className="exchange-availability">
          La publicación de solicitudes todavía no está disponible. Las materias y comisiones aparecerán acá cuando se habilite.
        </p>
      )}
      {phase === 'loading' && (
        <p role="status" className="exchange-availability">Cargando materias y solicitudes…</p>
      )}
      {error && (
        <div className="exchange-error exchange-load-error" role="alert">
          <span>{error}</span>
          {phase === 'error' && (
            <button type="button" className="exchange-button" onClick={retry}>Reintentar</button>
          )}
        </div>
      )}

      <div className="exchange-tabs-bar">
        <div className="exchange-tabs" role="tablist" aria-label="Filtrar solicitudes por estado">
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'active'}
            className={`exchange-tab${activeTab === 'active' ? ' exchange-tab--active' : ''}`}
            onClick={() => setActiveTab('active')}
          >
            <span>Activas</span>
            <span className="exchange-tab__count">{activeGroups.length}</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'history'}
            className={`exchange-tab${activeTab === 'history' ? ' exchange-tab--active' : ''}`}
            onClick={() => setActiveTab('history')}
          >
            <span>Historial</span>
            <span className="exchange-tab__count">{historyGroups.length}</span>
          </button>
        </div>

        <p className="exchange-tabs-note">
          <HomeIcon name="check-circle" size={14} />
          <span>Ambas personas deben aceptar el match para compartir contacto</span>
        </p>
      </div>

      <div className="exchange-master-detail">
        <RequestList
          groups={visibleGroups}
          tab={activeTab}
          available={phase === 'ready'}
          selectedId={selected?.id}
          busy={busy}
          onSelect={onSelect}
          onCancelGroup={onCancelGroup}
          onCreateNew={() => openNewRequestModal()}
        />

        <div ref={detailRef} tabIndex={-1} className="exchange-detail" aria-label="Detalle de la solicitud seleccionada">
          <MatchPanel
            request={selected}
            relatedRequests={requests}
            subject={data?.subjects.find(subject => subject.id === selected?.subjectId)}
            contact={selected?.status === 'accepted' && selected.myAcceptance && selected.peerAcceptance ? selected.contact : undefined}
            busy={busy}
            available={phase === 'ready'}
            onSelectRequest={onSelect}
            onRespond={onRespond}
            onCancelSingle={onCancel}
            onOpenNewRequest={() => openNewRequestModal(selected?.subjectId ?? '')}
          />
        </div>
      </div>

      {modalOpen && (
        <RequestForm
          subjects={data?.subjects ?? []}
          requests={requests}
          initialSubjectId={modalInitialSubjectId}
          available={phase === 'ready'}
          busy={busy}
          serverError={publishError}
          onClearServerError={clearPublishError}
          onPublish={onPublish}
          onClose={() => {
            clearPublishError();
            setModalOpen(false);
          }}
        />
      )}
    </div>
  );
}
