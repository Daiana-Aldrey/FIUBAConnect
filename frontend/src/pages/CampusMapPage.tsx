import { useState } from 'react';
import CampusFloorMap from '../components/CampusFloorMap';
import { campusFloors } from '../data/campusFloors';
import type { CampusFloorId } from '../data/campusMapTypes';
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

export default function CampusMapPage() {
  const [floor, setFloor] = useState<CampusFloorId>('piso-1');
  const [categories, setCategories] = useState<CampusCategoryFilter[]>([]);
  const [search, setSearch] = useState('');
  const [selectedPlaceId, setSelectedPlaceId] = useState<string | null>(null);
  const [suggestionsOpen, setSuggestionsOpen] = useState(false);
  const [quickHighlight, setQuickHighlight] = useState<CampusQuickLinkId | null>(null);
  const selectedFloor = campusFloors.find(item => item.id === floor) ?? campusFloors[2];

  const normalizedSearch = normalizeCampusText(search);
  const suggestions = normalizedSearch.length >= 3
    ? allPlaces.filter(({ place }) =>
        matchesCampusSearch(place, normalizedSearch)
      ).slice(0, 8)
    : [];
  const selected = allPlaces.find(item => item.place.id === selectedPlaceId);

  function selectPlace(placeId: string, floorId: CampusFloorId) {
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
                selectPlace(first.place.id, first.plan.id);
              }
            }}
          />
          {suggestionsOpen && normalizedSearch.length >= 3 && (
            <ul id="campus-map-search-suggestions"
                className="campus-map-search-suggestions"
                aria-label="Sugerencias de ambientes">
              {suggestions.length === 0 ? (
                <li className="campus-map-search-empty">No encontramos ese ambiente.</li>
              ) : suggestions.map(({ place, plan }) => (
                <li key={place.id}>
                  <button type="button"
                          onClick={() => selectPlace(place.id, plan.id)}>
                    <span>{place.name}</span>
                    <small>{plan.label}</small>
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

        {selected && (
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
    </section>
  );
}
