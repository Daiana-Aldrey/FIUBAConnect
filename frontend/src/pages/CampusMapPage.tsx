import { useEffect, useRef, useState } from 'react';
import CampusFloorMap from '../components/CampusFloorMap';
import CampusDepartmentDialog from '../components/CampusDepartmentDialog';
import { campusFloors } from '../data/campusFloors';
import type { CampusFloorId, CampusFloorPlan, CampusMapPlace } from '../data/campusMapTypes';
import { campusDepartments, departmentForPlace, departmentLocationLabel, matchesDepartmentSearch, type CampusDepartment } from '../data/campusDepartments';
import {
  campusFilterOptions,
  campusCategoryLabels,
  campusPlaceGroup,
  campusQuickLinks,
  isCampusBathroom,
  matchesCampusSearch,
  normalizeCampusText,
  type CampusCategoryFilter,
  type CampusQuickLinkId,
} from '../data/campusMapFilters';
import '../styles/connections.css';
import '../styles/campus-map.css';

const allPlaces = campusFloors.flatMap(plan =>
  plan.places.map(place => ({ place, plan }))
);

type SearchResult = { kind: 'department'; department: CampusDepartment }
  | { kind: 'place'; place: CampusMapPlace; plan: CampusFloorPlan };

// El catálogo incluye también sedes sin planos y departamentos sin oficina localizada.
const searchOptions: readonly SearchResult[] = [
  ...campusDepartments.map(department => ({ kind: 'department' as const, department })),
  ...allPlaces.filter(({ place }) => !departmentForPlace(place.id))
    .map(item => ({ kind: 'place' as const, ...item })),
];


type InstituteId = 'sanitaria' | 'biomedica';

const instituteForPlace: Record<string, InstituteId> = {
  'piso-4-departamento-de-ingenieria-sanitaria': 'sanitaria',
  'piso-4-instituto-de-ingenieria-biomedica': 'biomedica',
  'piso-4-instituto-de-ingenieria-biomedica-2': 'biomedica',
  'piso-5-instituto-de-ingenieria-biomedica': 'biomedica',
  'piso-5-ingenieria-biomedica': 'biomedica',
};

const instituteDetails = {
  sanitaria: {
    name: 'Instituto de Ingeniería Sanitaria',
    phone: '(011) 528-50930',
    email: 'ingsanitam@fi.uba.ar',
    director: 'Mg. Ing. Marcela De Luca',
    secretary: 'Ing. César Ricardo Rueda Serrano (interino)',
    description: 'Instituto creado en 1957, dedicado a la ingeniería sanitaria y ambiental.',
    url: 'https://www.fi.uba.ar/institucional/institutos-centros-y-escuelas/instituto-de-ingenieria-sanitaria',
  },
  biomedica: {
    name: 'Instituto de Ingeniería Biomédica (IIBM)',
    phone: '(011) 528-50927',
    email: 'iibm@fi.uba.ar',
    director: 'Dr. Sergio E. Lew',
    secretary: null,
    description: 'Investigación y desarrollo en biomateriales, neuroingeniería, fotónica y tecnologías de asistencia.',
    url: 'https://www.fi.uba.ar/institucional/institutos-centros-y-escuelas/instituto-de-ingenieria-biomedica',
  },
};

export default function CampusMapPage() {
  const [floor, setFloor] = useState<CampusFloorId>('piso-1');
  const [categories, setCategories] = useState<CampusCategoryFilter[]>([]);
  const [search, setSearch] = useState('');
  const [selectedPlaceId, setSelectedPlaceId] = useState<string | null>(null);
  const [suggestionsOpen, setSuggestionsOpen] = useState(false);
  const [quickHighlight, setQuickHighlight] = useState<CampusQuickLinkId | null>(null);
  const [department, setDepartment] = useState<CampusDepartment | null>(null);
  const [institute, setInstitute] = useState<InstituteId | null>(null);
  const instituteDialog = useRef<HTMLDialogElement>(null);
  const searchInput = useRef<HTMLInputElement>(null);
  const returnFocus = useRef<Element | null>(null);
  const selectedFloor = campusFloors.find(item => item.id === floor) ?? campusFloors[2];

  const normalizedSearch = normalizeCampusText(search);
  const suggestions = normalizedSearch.length >= 3
    ? searchOptions.filter(result => result.kind === 'department'
        ? matchesDepartmentSearch(result.department, normalizedSearch)
        : matchesCampusSearch(result.place, normalizedSearch))
    : [];
  const selected = allPlaces.find(item => item.place.id === selectedPlaceId);

  useEffect(() => {
    const element = instituteDialog.current;
    if (institute && element && !element.open) element.showModal();
    if (!institute && element?.open) element.close();
  }, [institute]);

  function openDepartment(entry: CampusDepartment) {
    returnFocus.current = document.activeElement;
    if (entry.sede === 'paseo-colon' && entry.piso) setFloor(entry.piso);
    setSelectedPlaceId(entry.sede === 'paseo-colon' && entry.ubicacionExactaConocida
      ? entry.placeId ?? null : null);
    setCategories([]);
    setQuickHighlight(null);
    setSuggestionsOpen(false);
    setDepartment(entry);
  }

  function closeDepartment() {
    setDepartment(null);
    requestAnimationFrame(() => {
      const target = returnFocus.current;
      if (target?.isConnected && (target instanceof HTMLElement || target instanceof SVGElement)) target.focus();
      else searchInput.current?.focus();
    });
  }

  function selectResult(result: SearchResult) {
    if (result.kind === 'department') openDepartment(result.department);
    else selectPlace(result.place.id, result.plan.id);
  }

  function selectPlace(placeId: string, floorId: CampusFloorId) {
    const institutionId = instituteForPlace[placeId];
    if (institutionId) {
      setFloor(floorId);
      setSelectedPlaceId(placeId);
      setQuickHighlight(null);
      setCategories([]);
      setSuggestionsOpen(false);
      setInstitute(institutionId);
      return;
    }

    const entry = departmentForPlace(placeId);
    if (entry) { openDepartment(entry); return; }
    setFloor(floorId);
    setSelectedPlaceId(placeId);
    setCategories([]);
    setQuickHighlight(null);
    setSuggestionsOpen(false);
  }

  function selectQuickLink(id: CampusQuickLinkId) {
    setSearch('');
    setSuggestionsOpen(false);
    setCategories([]);
    if (id === 'banos') {
      // Baños: iluminar todos los del piso visible, sin navegación ni zoom.
      setSelectedPlaceId(null);
      setQuickHighlight(current => current === 'banos' ? null : 'banos');
      return;
    }

    const link = campusQuickLinks.find(item => item.id === id);
    const target = allPlaces.find(({ place }) => place.id === link?.placeId);
    if (!target) return;
    setFloor(target.plan.id);
    setSelectedPlaceId(target.place.id);
    setQuickHighlight(id);
  }

  return (
    <section className="connections-page" aria-labelledby="campus-map-title">
      <h1 id="campus-map-title">Mapa de la facultad</h1>

      <p className="connections-intro">
        Sede Paseo Colón · {selectedFloor.label}
      </p>

      <div
        role="group"
        aria-label="Seleccionar piso"
        className="campus-map-floors"
      >
        {campusFloors.map(item => (
          <button
            key={item.id}
            type="button"
            className={`btn ${floor === item.id ? 'btn--primary' : 'btn--secondary'}`}
            aria-pressed={floor === item.id}
            aria-controls="campus-map-plan"
            onClick={() => {
              setFloor(item.id);
              setSelectedPlaceId(null);
              setQuickHighlight(null);
              setSuggestionsOpen(false);
            }}
          >
            {item.label}
          </button>
        ))}
      </div>

      <div className="campus-map-filter-controls">
        <div className="campus-map-filter-row" role="group" aria-label="Filtrar por categoría">
          {campusFilterOptions.map(option => (
            <button
              key={option.id}
              type="button"
              className={`btn ${(option.id === 'todos' ? categories.length === 0 : categories.includes(option.id)) ? 'btn--primary' : 'btn--secondary'}`}
              aria-pressed={option.id === 'todos' ? categories.length === 0 : categories.includes(option.id)}
              aria-controls="campus-map-plan"
              onClick={() => {
                const id = option.id;
                setCategories(current => id === 'todos' ? []
                  : current.includes(id) ? current.filter(item => item !== id) : [...current, id]);
                setQuickHighlight(null);
                setSearch('');
                setSuggestionsOpen(false);
                setSelectedPlaceId(null);
              }}
            >
              <span className="campus-map-filter-dot"
                    style={{ backgroundColor: option.color }} aria-hidden="true" />
              {option.label}
            </button>
          ))}
        </div>

        <div className="campus-map-search-area">
          <label htmlFor="campus-map-search">Buscar un ambiente</label>
          <input
            ref={searchInput}
            id="campus-map-search"
            type="search"
            value={search}
            placeholder="Escribí al menos 3 caracteres"
            autoComplete="off"
            aria-controls="campus-map-search-suggestions"
            aria-expanded={suggestionsOpen && normalizedSearch.length >= 3}
            onChange={event => {
              setSearch(event.target.value);
              setSuggestionsOpen(true);
            }}
            onFocus={() => setSuggestionsOpen(true)}
            onKeyDown={event => {
              if (event.key === 'Escape') setSuggestionsOpen(false);
              if (event.key === 'Enter' && suggestionsOpen && suggestions.length > 0) {
                event.preventDefault();
                const first = suggestions[0];
                selectResult(first);
              }
            }}
          />
          {suggestionsOpen && normalizedSearch.length >= 3 && (
            <ul id="campus-map-search-suggestions"
                className="campus-map-search-suggestions"
                aria-label="Sugerencias de ambientes">
              {suggestions.length === 0 ? (
                <li className="campus-map-search-empty">No encontramos ese ambiente.</li>
              ) : suggestions.map(result => (
                <li key={result.kind === 'department' ? `department-${result.department.id}` : result.place.id}>
                  <button type="button"
                          onClick={() => selectResult(result)}>
                    <span>{result.kind === 'department' ? result.department.name : result.place.name}</span>
                    <small>{result.kind === 'department' ? departmentLocationLabel(result.department) : `Sede Paseo Colón · ${result.plan.label}`}</small>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="campus-map-quick-links"
             role="group" aria-label="Accesos rápidos">
          {campusQuickLinks.map(link => {
            const available = link.id === 'banos' || allPlaces.some(({ place }) => place.id === link.placeId);
            return (
              <button
                key={link.id}
                type="button"
                className={`btn ${quickHighlight === link.id ? 'btn--primary' : 'btn--secondary'}`}
                aria-pressed={quickHighlight === link.id}
                aria-controls="campus-map-plan"
                disabled={!available}
                title={available ? `Resaltar ${link.label}` : 'Sin ubicación confirmada en este piso'}
                onClick={() => selectQuickLink(link.id)}
              >{link.label}</button>
            );
          })}
        </div>

        {selected && !departmentForPlace(selected.place.id) && (
          <div className="campus-map-selection" role="status">
            <strong>{selected.place.name}</strong>
            <span>{selected.plan.label} · {
              campusCategoryLabels[campusPlaceGroup(selected.place)]
            }</span>
          </div>
        )}
        {quickHighlight === 'banos' && (
          <p className="campus-map-selection" role="status">
            {selectedFloor.places.some(isCampusBathroom)
              ? `Baños: ${selectedFloor.places.filter(isCampusBathroom).length} ubicaciones registradas en ${selectedFloor.label}.`
              : `No hay baños principales identificados en ${selectedFloor.label}.`}
          </p>
        )}
      </div>

      <div
        id="campus-map-plan"
        role="region"
        aria-label={`Plano de ${selectedFloor.label}`}
        className="campus-map-viewport"
      >
        <CampusFloorMap
          floor={selectedFloor}
          activeCategories={categories}
          selectedPlaceId={selectedPlaceId}
          quickHighlight={quickHighlight}
          onSelectPlace={placeId => selectPlace(placeId, floor)}
        />
      </div>
      <dialog
        ref={instituteDialog}
        className="campus-institute-dialog"
        aria-labelledby="campus-institute-title"
        onCancel={event => {
          event.preventDefault();
          setInstitute(null);
        }}
      >
        {institute && (
          <>
            <div className="campus-institute-header">
              <h2 id="campus-institute-title">
                {instituteDetails[institute].name}
              </h2>
              <button
                type="button"
                aria-label="Cerrar información"
                onClick={() => setInstitute(null)}
              >×</button>
            </div>

            <p>
              <strong>Sede institucional:</strong> Av. Paseo Colón 850,
              4.º piso, CABA
            </p>

            {selected && (
              <p>
                <strong>Espacio del plano:</strong> {selected.place.name}
                {' · '}{selected.plan.label}
              </p>
            )}

            {selected?.plan.id === 'piso-5' && (
              <p>
                El plano también identifica un sector del instituto
                en el quinto piso. La sede de contacto publicada
                corresponde al cuarto piso.
              </p>
            )}

            <p>
              <strong>Teléfono:</strong> {instituteDetails[institute].phone}
            </p>
            <p>
              <strong>Correo:</strong>{' '}
              <a href={`mailto:${instituteDetails[institute].email}`}>
                {instituteDetails[institute].email}
              </a>
            </p>
            <p>
              <strong>Dirección:</strong> {instituteDetails[institute].director}
            </p>
            {instituteDetails[institute].secretary && (
              <p>
                <strong>Secretaría:</strong>{' '}
                {instituteDetails[institute].secretary}
              </p>
            )}
            <p>{instituteDetails[institute].description}</p>

            <a
              href={instituteDetails[institute].url}
              target="_blank"
              rel="noopener noreferrer"
            >
              Ver información oficial de FIUBA
            </a>
          </>
        )}
      </dialog>

      {department && (
        <CampusDepartmentDialog department={department} onClose={closeDepartment}
          onViewFloor={() => {
            if (department.sede === 'paseo-colon' && department.piso) setFloor(department.piso);
            closeDepartment();
          }} />
      )}
    </section>
  );
}
