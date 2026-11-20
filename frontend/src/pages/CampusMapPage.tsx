import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import CampusFloorMap, { type CampusMapFocusTarget } from '../components/CampusFloorMap';
import CampusDepartmentDialog from '../components/CampusDepartmentDialog';
import CampusPlaceDetailCard from '../components/CampusPlaceDetailCard';
import { HomeIcon } from '../components/Icons';
import { campusFloors } from '../data/campusFloors';
import type { CampusFloorId, CampusFloorPlan, CampusMapPlace } from '../data/campusMapTypes';
import {
  campusDepartments,
  departmentForPlace,
  departmentLocationLabel,
  matchesDepartmentSearch,
  type CampusDepartment,
} from '../data/campusDepartments';
import {
  campusCategoryColors,
  campusCategoryLabels,
  campusFilterOptions,
  campusPlaceGroup,
  campusQuickLinks,
  isCampusBathroom,
  matchesCampusSearch,
  normalizeCampusText,
  type CampusCategoryFilter,
  type CampusFilter,
  type CampusQuickLinkId,
} from '../data/campusMapFilters';
import { compareCampusSearchNames, extractPlaceCode } from '../data/campusPlaceDetails';
import '../styles/connections.css';
import '../styles/campus-map.css';

const floorsTopToBottom = [...campusFloors].reverse();

const cleanFloorNames: Record<CampusFloorId, string> = {
  'piso-5': '5.º piso',
  'piso-4': '4.º piso',
  'piso-3': '3.º piso',
  'piso-2': '2.º piso',
  'piso-1': '1.º piso',
  'planta-baja': 'Planta baja',
  subsuelo: 'Subsuelo',
};

const allPlaces = campusFloors.flatMap(plan =>
  plan.places.map(place => ({ place, plan })),
);

type SearchResult =
  | { kind: 'department'; department: CampusDepartment }
  | { kind: 'place'; place: CampusMapPlace; plan: CampusFloorPlan };

const searchOptions: readonly SearchResult[] = [
  ...campusDepartments.map(department => ({ kind: 'department' as const, department })),
  ...allPlaces
    .filter(({ place }) => !departmentForPlace(place.id))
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
  const [searchParams] = useSearchParams();
  const [floor, setFloor] = useState<CampusFloorId>('piso-1');
  const [activeCategory, setActiveCategory] = useState<CampusFilter>('todos');
  const [search, setSearch] = useState('');
  const [selectedPlaceId, setSelectedPlaceId] = useState<string | null>(null);
  const [popoverOpen, setPopoverOpen] = useState(false);
  const [highlightedIndex, setHighlightedIndex] = useState(-1);
  const [quickHighlight, setQuickHighlight] = useState<CampusQuickLinkId | null>(null);
  const [focusTarget, setFocusTarget] = useState<CampusMapFocusTarget | null>(null);
  const [department, setDepartment] = useState<CampusDepartment | null>(null);
  const [institute, setInstitute] = useState<InstituteId | null>(null);

  const toolbarSearchRef = useRef<HTMLDivElement>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const instituteDialog = useRef<HTMLDialogElement>(null);
  const returnFocus = useRef<Element | null>(null);

  // Permite abrir un piso o ambiente directo desde enlaces del asistente (?floor=...&place=...).
  useEffect(() => {
    const paramFloor = searchParams.get('floor') as CampusFloorId | null;
    const paramPlace = searchParams.get('place');
    if (paramPlace) {
      const target = allPlaces.find(item => item.place.id === paramPlace);
      if (target) {
        setFloor(target.plan.id);
        setSelectedPlaceId(target.place.id);
        setQuickHighlight(null);
        setFocusTarget(prev => ({
          floorId: target.plan.id,
          placeId: target.place.id,
          x: target.place.position.x,
          y: target.place.position.y,
          zoom: 2.25,
          key: (prev?.key ?? 0) + 1,
        }));
        return;
      }
    }
    if (paramFloor && campusFloors.some(item => item.id === paramFloor)) {
      setFloor(paramFloor);
      setSelectedPlaceId(null);
      setFocusTarget(null);
    }
  }, [searchParams]);

  const selectedFloor = campusFloors.find(item => item.id === floor) ?? campusFloors[2];
  const activeCategories: readonly CampusCategoryFilter[] = useMemo(
    () => (activeCategory === 'todos' ? [] : [activeCategory]),
    [activeCategory],
  );

  // Qué pisos contienen espacios coincidentes con el filtro activo (para el indicador HUD).
  const floorsMatchingCategory = useMemo(() => {
    const matched = new Set<CampusFloorId>();
    if (activeCategory === 'todos') return matched;
    for (const plan of campusFloors) {
      if (plan.places.some(place => campusPlaceGroup(place) === activeCategory)) {
        matched.add(plan.id);
      }
    }
    return matched;
  }, [activeCategory]);

  const normalizedSearch = normalizeCampusText(search);
  const isSearching = normalizedSearch.length >= 2;

  const suggestions = useMemo(() => {
    if (!isSearching) return [];

    const matched = searchOptions
      .map(option => {
        if (option.kind === 'department') {
          const directMatch = matchesDepartmentSearch(option.department, normalizedSearch);
          const floorText = option.department.piso ? cleanFloorNames[option.department.piso] : '';
          const floorMatch = normalizeCampusText(floorText).includes(normalizedSearch);
          if (!directMatch && !floorMatch) return null;
          return { option, name: option.department.name, directMatch };
        }
        const code = extractPlaceCode(option.place.name);
        const directMatch =
          matchesCampusSearch(option.place, normalizedSearch) ||
          (code ? normalizeCampusText(code).includes(normalizedSearch) : false);
        const floorMatch =
          normalizeCampusText(option.plan.label).includes(normalizedSearch) ||
          normalizeCampusText(cleanFloorNames[option.plan.id]).includes(normalizedSearch);
        if (!directMatch && !floorMatch) return null;
        return { option, name: option.place.name, directMatch };
      })
      .filter((entry): entry is NonNullable<typeof entry> => entry !== null);

    matched.sort((a, b) =>
      compareCampusSearchNames(a.name, b.name, normalizedSearch, a.directMatch, b.directMatch),
    );

    return matched.slice(0, 25).map(entry => entry.option);
  }, [isSearching, normalizedSearch]);

  const selectedEntry = selectedPlaceId
    ? allPlaces.find(item => item.place.id === selectedPlaceId) ?? null
    : null;

  // Cerrar popover unificado al hacer clic fuera del bloque izquierdo.
  useEffect(() => {
    function handleOutsidePointer(event: MouseEvent) {
      if (toolbarSearchRef.current && !toolbarSearchRef.current.contains(event.target as Node)) {
        setPopoverOpen(false);
        setHighlightedIndex(-1);
      }
    }
    document.addEventListener('mousedown', handleOutsidePointer);
    return () => document.removeEventListener('mousedown', handleOutsidePointer);
  }, []);

  useEffect(() => {
    const dialog = instituteDialog.current;
    if (!dialog) return;
    if (institute && !dialog.open) dialog.showModal();
    if (!institute && dialog.open) dialog.close();
  }, [institute]);

  function focusPlace(place: CampusMapPlace, targetFloor: CampusFloorId, zoom = 2.25) {
    setFocusTarget(prev => ({
      floorId: targetFloor,
      placeId: place.id,
      x: place.position.x,
      y: place.position.y,
      zoom,
      key: (prev?.key ?? 0) + 1,
    }));
  }

  function handleSelectFloor(targetFloor: CampusFloorId) {
    setFloor(targetFloor);
    setFocusTarget(null);
    setQuickHighlight(null);
    if (selectedEntry && selectedEntry.plan.id !== targetFloor) {
      setSelectedPlaceId(null);
    }
  }

  function selectPlace(placeId: string, nextFloor: CampusFloorId, shouldCenter = false) {
    const target = allPlaces.find(item => item.place.id === placeId);
    setFloor(nextFloor);
    setSelectedPlaceId(placeId);
    setQuickHighlight(null);
    setPopoverOpen(false);
    setHighlightedIndex(-1);
    if (shouldCenter && target) {
      focusPlace(target.place, target.plan.id);
    }
  }

  function selectSearchResult(result: SearchResult) {
    if (result.kind === 'department') {
      const targetPlaceId = result.department.placeId;
      const targetFloor = result.department.piso ?? floor;
      const targetPlace = targetPlaceId
        ? allPlaces.find(item => item.place.id === targetPlaceId)
        : null;
      if (targetPlace) {
        selectPlace(targetPlace.place.id, targetPlace.plan.id, true);
      } else {
        setFloor(targetFloor);
        setSelectedPlaceId(null);
        setPopoverOpen(false);
        openDepartment(result.department);
      }
      return;
    }
    selectPlace(result.place.id, result.plan.id, true);
  }

  function selectQuickLink(id: CampusQuickLinkId) {
    setPopoverOpen(false);
    setHighlightedIndex(-1);
    setActiveCategory('todos');

    if (id === 'banos') {
      const firstBathroom = selectedFloor.places.find(isCampusBathroom) ?? null;
      setSelectedPlaceId(null);
      setQuickHighlight('banos');
      if (firstBathroom) {
        focusPlace(firstBathroom, selectedFloor.id, 1.35);
      }
      return;
    }

    const link = campusQuickLinks.find(item => item.id === id);
    const target = link?.placeId ? allPlaces.find(item => item.place.id === link.placeId) : null;
    if (!target) return;

    setFloor(target.plan.id);
    setSelectedPlaceId(target.place.id);
    setQuickHighlight(id);
    focusPlace(target.place, target.plan.id, 2.25);
  }

  function openDepartment(item: CampusDepartment) {
    returnFocus.current = document.activeElement;
    setInstitute(null);
    setDepartment(item);
  }

  function closeDepartment() {
    setDepartment(null);
    const target = returnFocus.current;
    if (target instanceof HTMLElement && document.contains(target)) {
      target.focus();
    }
  }

  function handleSearchKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Escape') {
      setPopoverOpen(false);
      setHighlightedIndex(-1);
      return;
    }
    if (!isSearching || suggestions.length === 0) return;

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      setPopoverOpen(true);
      setHighlightedIndex(prev => (prev + 1) % suggestions.length);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setPopoverOpen(true);
      setHighlightedIndex(prev => (prev <= 0 ? suggestions.length - 1 : prev - 1));
    } else if (event.key === 'Enter' && highlightedIndex >= 0 && suggestions[highlightedIndex]) {
      event.preventDefault();
      selectSearchResult(suggestions[highlightedIndex]);
    }
  }

  function openOfficialSheetForSelected() {
    if (!selectedEntry) return;
    const dept = departmentForPlace(selectedEntry.place.id);
    if (dept) {
      openDepartment(dept);
      return;
    }
    const inst = instituteForPlace[selectedEntry.place.id];
    if (inst) {
      setInstitute(inst);
    }
  }

  const selectedHasOfficialSheet = Boolean(
    selectedEntry &&
      (departmentForPlace(selectedEntry.place.id) || instituteForPlace[selectedEntry.place.id]),
  );

  const quickTargetFloorLabel = (id: CampusQuickLinkId, placeId?: string): string => {
    if (id === 'banos') return 'Piso actual';
    const match = placeId ? allPlaces.find(item => item.place.id === placeId) : null;
    return match ? cleanFloorNames[match.plan.id] : 'Sede Paseo Colón';
  };

  return (
    <section className="campus-map-page" aria-labelledby="campus-map-heading">
      <header className="campus-map-header">
        <Link className="connections-back campus-map-back" to="/vida-universitaria">
          <HomeIcon name="chevron-left" />
          <span>Vida universitaria</span>
        </Link>
        <div className="campus-map-heading-row">
          <h1 id="campus-map-heading">Mapa de la facultad</h1>
          <span className="campus-map-subtitle-pill">
            Sede Paseo Colón · {cleanFloorNames[selectedFloor.id]}
          </span>
        </div>
      </header>

      <div className="campus-map-card">
        <div className="campus-map-toolbar" role="region" aria-label="Herramientas y filtros del mapa">
          <div className="campus-map-toolbar-left" ref={toolbarSearchRef}>
            <div className="campus-map-search-box">
              <span className="campus-map-search-icon" aria-hidden="true">
                <HomeIcon name="search" />
              </span>
              <input
                ref={searchInputRef}
                id="campus-map-search"
                type="search"
                value={search}
                aria-label="Buscar aula, laboratorio o espacio"
                placeholder="Buscar aula, laboratorio o espacio..."
                aria-expanded={popoverOpen}
                aria-controls="campus-map-popover"
                onFocus={() => setPopoverOpen(true)}
                onChange={event => {
                  setSearch(event.target.value);
                  setPopoverOpen(true);
                  setHighlightedIndex(-1);
                }}
                onKeyDown={handleSearchKeyDown}
              />
              {search.length > 0 && (
                <button
                  type="button"
                  className="campus-map-search-clear"
                  aria-label="Limpiar búsqueda"
                  onClick={() => {
                    setSearch('');
                    setHighlightedIndex(-1);
                    setPopoverOpen(true);
                    searchInputRef.current?.focus();
                  }}
                >
                  ✕
                </button>
              )}
            </div>

            <button
              type="button"
              className={`campus-map-quick-trigger${popoverOpen && !isSearching ? ' is-open' : ''}`}
              aria-expanded={popoverOpen && !isSearching}
              aria-controls="campus-map-popover"
              onClick={() => {
                if (isSearching) {
                  setSearch('');
                  setPopoverOpen(true);
                } else {
                  setPopoverOpen(prev => !prev);
                }
                setHighlightedIndex(-1);
              }}
            >
              <span>Accesos rápidos</span>
              <span className="campus-map-caret" aria-hidden="true">▾</span>
            </button>

            {popoverOpen && (
              <div
                id="campus-map-popover"
                className="campus-map-popover"
                role="region"
                aria-label={isSearching ? 'Resultados de búsqueda' : 'Accesos rápidos'}
              >
                {!isSearching ? (
                  <>
                    <div className="campus-map-popover-heading">Accesos rápidos</div>
                    <ul className="campus-map-popover-list">
                      {campusQuickLinks.map(link => (
                        <li key={link.id}>
                          <button
                            type="button"
                            className={`campus-map-popover-item${quickHighlight === link.id ? ' is-active' : ''}`}
                            onClick={() => selectQuickLink(link.id)}
                          >
                            <span className="campus-map-popover-main">
                              <span
                                className="campus-map-popover-dot"
                                style={{
                                  backgroundColor:
                                    link.id === 'banos'
                                      ? '#06B6D4'
                                      : campusCategoryColors.servicio,
                                }}
                                aria-hidden="true"
                              />
                              <span>{link.label}</span>
                            </span>
                            <span className="campus-map-popover-badge">
                              {quickTargetFloorLabel(link.id, link.placeId)}
                            </span>
                          </button>
                        </li>
                      ))}
                    </ul>
                  </>
                ) : suggestions.length > 0 ? (
                  <ul className="campus-map-popover-list" role="listbox" aria-label="Espacios encontrados">
                    {suggestions.map((option, index) => {
                      const isActive = index === highlightedIndex;
                      if (option.kind === 'department') {
                        const floorLabel = option.department.piso
                          ? cleanFloorNames[option.department.piso]
                          : departmentLocationLabel(option.department);
                        return (
                          <li key={option.department.id}>
                            <button
                              type="button"
                              role="option"
                              aria-selected={isActive}
                              className={`campus-map-popover-item${isActive ? ' is-highlighted' : ''}`}
                              onClick={() => selectSearchResult(option)}
                            >
                              <span className="campus-map-popover-main">
                                <span
                                  className="campus-map-popover-dot"
                                  style={{ backgroundColor: campusCategoryColors.departamento }}
                                  aria-hidden="true"
                                />
                                <span>{option.department.name}</span>
                              </span>
                              <span className="campus-map-popover-badge">{floorLabel}</span>
                            </button>
                          </li>
                        );
                      }
                      const group = campusPlaceGroup(option.place);
                      return (
                        <li key={option.place.id}>
                          <button
                            type="button"
                            role="option"
                            aria-selected={isActive}
                            className={`campus-map-popover-item${isActive ? ' is-highlighted' : ''}`}
                            onClick={() => selectSearchResult(option)}
                          >
                            <span className="campus-map-popover-main">
                              <span
                                className="campus-map-popover-dot"
                                style={{ backgroundColor: campusCategoryColors[group] }}
                                aria-hidden="true"
                              />
                              <span>{option.place.name}</span>
                            </span>
                            <span className="campus-map-popover-badge">
                              {cleanFloorNames[option.plan.id]}
                            </span>
                          </button>
                        </li>
                      );
                    })}
                  </ul>
                ) : (
                  <p className="campus-map-popover-empty">
                    No se encontraron espacios para &ldquo;{search}&rdquo;.
                  </p>
                )}
              </div>
            )}
          </div>

          <div
            className="campus-map-segmented"
            role="tablist"
            aria-label="Filtrar por categoría de ambiente"
          >
            {campusFilterOptions.map(option => {
              const isSelected = activeCategory === option.id;
              return (
                <button
                  key={option.id}
                  type="button"
                  role="tab"
                  aria-selected={isSelected}
                  className={`campus-map-segment-btn${isSelected ? ' is-active' : ''}`}
                  onClick={() => {
                    setQuickHighlight(null);
                    setActiveCategory(current =>
                      current === option.id && option.id !== 'todos' ? 'todos' : option.id,
                    );
                  }}
                >
                  {option.id !== 'todos' && (
                    <span
                      className="campus-map-segment-dot"
                      style={{ backgroundColor: option.color }}
                      aria-hidden="true"
                    />
                  )}
                  <span>{option.label}</span>
                </button>
              );
            })}
          </div>
        </div>

        <div
          id="campus-map-plan"
          role="region"
          aria-label={`Plano de ${cleanFloorNames[selectedFloor.id]}`}
          className="campus-map-canvas-wrap"
        >
          {/* Selector vertical de niveles (HUD izquierdo) */}
          <nav className="campus-map-level-hud" aria-label="Selector vertical de pisos">
            <span className="campus-map-level-title">NIVEL</span>
            <div className="campus-map-level-list">
              {floorsTopToBottom.map(plan => {
                const isActive = plan.id === selectedFloor.id;
                const hasMatch =
                  activeCategory !== 'todos' && floorsMatchingCategory.has(plan.id);
                return (
                  <button
                    key={plan.id}
                    type="button"
                    aria-current={isActive ? 'true' : undefined}
                    className={`campus-map-level-btn${isActive ? ' is-active' : ''}`}
                    onClick={() => handleSelectFloor(plan.id)}
                  >
                    <span>{cleanFloorNames[plan.id]}</span>
                    {hasMatch && (
                      <span
                        className="campus-map-level-dot"
                        style={{
                          backgroundColor:
                            campusCategoryColors[activeCategory as CampusCategoryFilter],
                        }}
                        aria-label={`Contiene ${campusCategoryLabels[activeCategory as CampusCategoryFilter]}`}
                      />
                    )}
                  </button>
                );
              })}
            </div>
          </nav>

          {/* Rótulos perimetrales de calles */}
          <span className="campus-map-street campus-map-street--top" aria-hidden="true">
            Azopardo
          </span>
          <span className="campus-map-street campus-map-street--bottom" aria-hidden="true">
            Av. Paseo Colón
          </span>
          <span className="campus-map-street campus-map-street--left" aria-hidden="true">
            Av. Independencia
          </span>
          <span className="campus-map-street campus-map-street--right" aria-hidden="true">
            Chile
          </span>

          {/* Lienzo SVG real interactivo + Cápsula de Zoom */}
          <CampusFloorMap
            floor={selectedFloor}
            activeCategories={activeCategories}
            selectedPlaceId={selectedPlaceId}
            quickHighlight={quickHighlight}
            focusTarget={focusTarget}
            onSelectPlace={placeId => selectPlace(placeId, floor)}
            onResetFocus={() => setFocusTarget(null)}
          />

          {/* Ficha flotante contextual de detalle */}
          {selectedEntry && selectedEntry.plan.id === selectedFloor.id && (
            <CampusPlaceDetailCard
              place={selectedEntry.place}
              floor={selectedEntry.plan}
              hasOfficialSheet={selectedHasOfficialSheet}
              onOpenOfficialSheet={openOfficialSheetForSelected}
              onClose={() => {
                setSelectedPlaceId(null);
                setQuickHighlight(null);
              }}
            />
          )}
        </div>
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
              <h2 id="campus-institute-title">{instituteDetails[institute].name}</h2>
              <button
                type="button"
                aria-label="Cerrar información"
                onClick={() => setInstitute(null)}
              >
                ×
              </button>
            </div>

            <p>
              <strong>Sede institucional:</strong> Av. Paseo Colón 850, 4.º piso, CABA
            </p>

            {selectedEntry && (
              <p>
                <strong>Espacio del plano:</strong> {selectedEntry.place.name} ·{' '}
                {selectedEntry.plan.label}
              </p>
            )}

            {selectedEntry?.plan.id === 'piso-5' && (
              <p>
                El plano también identifica un sector del instituto en el quinto piso. La sede de
                contacto publicada corresponde al cuarto piso.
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
                <strong>Secretaría:</strong> {instituteDetails[institute].secretary}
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
        <CampusDepartmentDialog
          department={department}
          onClose={closeDepartment}
          onViewFloor={() => {
            if (department.sede === 'paseo-colon' && department.piso) {
              setFloor(department.piso);
            }
            closeDepartment();
          }}
        />
      )}
    </section>
  );
}
