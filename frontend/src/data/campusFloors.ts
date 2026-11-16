import additionalFloors from './campusFloorPlans.json';
import basementFloor from './pisos/subsuelo.json';
import groundFloor from './pisos/planta-baja.json';
import firstFloor from './pisos/piso-1.json';
import thirdFloor from './pisos/piso-3.json';
import fourthFloor from './pisos/piso-4.json';
import fifthFloor from './pisos/piso-5.json';
import { secondFloorPlaces, secondFloorPlan } from './campusSecondFloor';
import type { CampusFloorId, CampusFloorPlan, CampusMapPlace } from './campusMapTypes';

const floorOrder: readonly CampusFloorId[] = ['subsuelo', 'planta-baja', 'piso-1', 'piso-3', 'piso-4', 'piso-5'];
const otherFloors: CampusFloorPlan[] = [...additionalFloors.floors, basementFloor, groundFloor, firstFloor, thirdFloor, fourthFloor, fifthFloor]
  .sort((a, b) => floorOrder.indexOf(a.id as CampusFloorId) - floorOrder.indexOf(b.id as CampusFloorId))
  .map(floor => ({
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
  })),
}));

export const campusFloors: readonly CampusFloorPlan[] = [
  ...otherFloors.slice(0, 3),
  { id: 'piso-2', label: '2.º piso', image: '/mapas/piso-2.svg', ...secondFloorPlan, places: secondFloorPlaces },
  ...otherFloors.slice(3),
];
