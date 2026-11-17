import basementFloor from './pisos/subsuelo.json';
import groundFloor from './pisos/planta-baja.json';
import firstFloor from './pisos/piso-1.json';
import secondFloor from './pisos/piso-2.json';
import thirdFloor from './pisos/piso-3.json';
import fourthFloor from './pisos/piso-4.json';
import fifthFloor from './pisos/piso-5.json';
import type { CampusFloorId, CampusFloorPlan, CampusMapPlace } from './campusMapTypes';

// El orden es también el orden de los botones en el mapa.
const floorData = [
  basementFloor,
  groundFloor,
  firstFloor,
  secondFloor,
  thirdFloor,
  fourthFloor,
  fifthFloor,
];

export const campusFloors: readonly CampusFloorPlan[] = floorData.map(floor => ({
  id: floor.id as CampusFloorId,
  label: floor.label,
  image: `/mapas/${floor.id}.svg`,
  sourceWidth: floor.sourceWidth,
  sourceHeight: floor.sourceHeight,
  bounds: floor.bounds,
  places: floor.places.map(place => ({
    ...place,
    floor: floor.id as CampusFloorId,
    category: place.category as CampusMapPlace['category'],
  } as CampusMapPlace)),
}));
