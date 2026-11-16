import additionalFloors from './campusFloorPlans.json';
import { secondFloorPlaces, secondFloorPlan } from './campusSecondFloor';
import type { CampusFloorId, CampusFloorPlan, CampusMapPlace } from './campusMapTypes';

const otherFloors: CampusFloorPlan[] = additionalFloors.floors.map(floor => ({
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
