"""Recupera la configuración de los seis pisos vectorizados desde JSON.

Durante la migración, combina los pisos restantes del manifiesto original con
los archivos por piso. El segundo piso usa su procedimiento independiente.
"""

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "frontend/src/data"
GENERATED_FLOORS = ("subsuelo", "planta-baja", "piso-1", "piso-3", "piso-4", "piso-5")


def cargar_plantas() -> dict:
    manifest = json.loads((DATA / "campusFloorPlans.json").read_text(encoding="utf-8"))
    floors = list(manifest["floors"])
    for path in sorted((DATA / "pisos").glob("*.json")):
        # Piso 2 utiliza un SVG corregido y un vectorizador independiente.
        if path.stem == "piso-2":
            continue
        floor = json.loads(path.read_text(encoding="utf-8"))
        if floor.get("id") != path.stem:
            raise ValueError(f"ID incompatible con el nombre del archivo: {path}")
        floors.append(floor)
    ids = [floor["id"] for floor in floors]
    if len(ids) != len(GENERATED_FLOORS) or set(ids) != set(GENERATED_FLOORS):
        raise ValueError("Planos faltantes, duplicados o inesperados.")
    manifest["floors"] = sorted(floors, key=lambda floor: GENERATED_FLOORS.index(floor["id"]))
    return manifest


def cargar_recetas() -> dict:
    recipes = json.loads((ROOT / "scripts/hu22/refinamientos.json").read_text(encoding="utf-8"))
    floors = dict(recipes["floors"])
    for path in sorted((ROOT / "scripts/hu22/recetas").glob("*.json")):
        if path.stem in floors:
            raise ValueError(f"Receta duplicada: {path.stem}")
        floors[path.stem] = json.loads(path.read_text(encoding="utf-8"))
    if set(floors) != set(GENERATED_FLOORS):
        raise ValueError("Recetas faltantes o inesperadas.")
    recipes["floors"] = floors
    return recipes
