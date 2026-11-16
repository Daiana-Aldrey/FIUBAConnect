"""Lectura del PDF, máscaras arquitectónicas y validación de datos de HU22.

No genera ni escribe SVG: deja las máscaras y las fuentes listas para refinar.
"""

import hashlib
import io

import numpy as np
from PIL import Image
from scipy import ndimage

FLOORS = {"subsuelo", "planta-baja", "piso-1", "piso-3", "piso-4", "piso-5"}


def read_source(document, floor: dict) -> np.ndarray:
    page = document[floor["pdfPage"] - 1]
    # Cada página incluye además un logo superpuesto. Solo se toma el plano
    # original, la imagen de mayor resolución; no una captura de la página.
    images = page.get_images(full=True)
    xref = max(images, key=lambda item: item[2] * item[3])[0]
    with Image.open(io.BytesIO(document.extract_image(xref)["image"])) as image:
        image = image.convert("RGB")
        if image.size != (floor["sourceWidth"], floor["sourceHeight"]):
            raise ValueError(f"Dimensiones inesperadas: {floor['id']}")
        if hashlib.sha256(image.tobytes()).hexdigest() != floor["sourceImageSha256"]:
            raise ValueError(f"La imagen de {floor['id']} no coincide con la revisada.")
        return np.asarray(image).astype(np.int16)


def architecture_mask(rgb: np.ndarray, floor: dict) -> tuple[np.ndarray, np.ndarray]:
    red, green, blue = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
    gray = .299 * red + .587 * green + .114 * blue
    chroma = rgb.max(axis=2) - rgb.min(axis=2)
    # Los recorridos verdes son anotaciones del PDF. Los símbolos azules de
    # ascensores del quinto piso sí son arquitectura y se conservan en negro.
    blue_symbols = (blue > green + 10) & (blue > red + 10)
    ink = ((gray < 190) & ((chroma < 20) | blue_symbols)).astype(np.uint8)
    x1, y1, x2, y2 = floor["architectureBounds"]
    cropped = np.zeros_like(ink)
    cropped[y1:y2, x1:x2] = ink[y1:y2, x1:x2]

    known = [bounds for place in floor["places"] for bounds in place["sourceBounds"]]
    # Las regiones desconocidas grandes pueden contener detalles arquitectónicos.
    # Solo se limpian sus líneas de texto pequeñas; las demás se documentan.
    extra = [box for box in floor["additionalTextRegions"] if box[3] - box[1] <= 14 or box[2] - box[0] <= 14]
    text = np.zeros_like(ink, dtype=bool)
    for a, b, c, d in known + extra:
        text[max(0, b - 1):d + 1, max(0, a - 1):c + 1] = True

    labels, count = ndimage.label(cropped, structure=np.ones((3, 3)))
    outside = np.bincount(labels[~text].ravel(), minlength=count + 1) > 0
    removable = ~outside
    removable[0] = False
    for index, box in enumerate(ndimage.find_objects(labels), 1):
        if box:
            height, width = box[0].stop - box[0].start, box[1].stop - box[1].start
            if max(height, width) >= 8 * max(1, min(height, width)):
                removable[index] = False
    cleaned = cropped.copy()
    cleaned[removable[labels]] = 0

    # Protege píxeles de líneas originales que continúan fuera de los rótulos.
    # No agrega, extiende ni rellena paredes; tampoco descarta trazos pequeños
    # fuera de las regiones de texto revisadas.
    straight = ndimage.binary_opening(cropped, structure=np.ones((12, 1))) | ndimage.binary_opening(cropped, structure=np.ones((1, 12)))
    line_labels, line_count = ndimage.label(straight, structure=np.ones((3, 3)))
    connected_outside = np.bincount(line_labels[~text].ravel(), minlength=line_count + 1) > 0
    connected_outside[0] = False
    protected = ndimage.binary_dilation(connected_outside[line_labels], structure=np.ones((3, 3))) & (cropped != 0)
    cleaned[protected] = cropped[protected]
    cleaned[text & ~protected] = 0

    # Núcleos y accesos revisados por planta: conserva incluso sus trazos
    # pequeños o diagonales si un rótulo cercano se superpone a ellos.
    for a, b, c, d in floor["protectedRegions"]:
        cleaned[b:d, a:c] = cropped[b:d, a:c]
        protected[b:d, a:c] = cropped[b:d, a:c] != 0

    allowed = text.copy()
    for a, b, c, d in floor.get("clearRegions", []):
        # Regiones exteriores explícitas: por ejemplo, el nombre de la calle
        # bajo el tercer piso, lejos de los salientes reales del edificio.
        cleaned[b:d, a:c] = 0
        allowed[b:d, a:c] = True
    if not np.array_equal(cleaned[~allowed], cropped[~allowed]):
        raise ValueError("Se alteraron trazos fuera de las regiones revisadas.")
    if np.any(cleaned > cropped):
        raise ValueError("Se agregó geometría inexistente.")
    if not np.array_equal(cleaned[protected], cropped[protected]):
        raise ValueError("Se alteraron líneas arquitectónicas protegidas.")
    return cropped, cleaned


def region_mask(shape: tuple, regions: list, padding: int = 0) -> np.ndarray:
    mask = np.zeros(shape, dtype=bool)
    height, width = shape
    for a, b, c, d in regions:
        if not (0 <= a < c <= width and 0 <= b < d <= height):
            raise ValueError("Región de revisión fuera de la imagen.")
        mask[max(0, b - padding):min(height, d + padding),
             max(0, a - padding):min(width, c + padding)] = True
    return mask


def validate_data(floor: dict) -> None:
    if floor["id"] not in FLOORS:
        raise ValueError("Este script no puede generar ni reemplazar el segundo piso.")
    identifiers = [place["id"] for place in floor["places"]]
    if len(identifiers) != len(set(identifiers)):
        raise ValueError(f"Identificadores duplicados: {floor['id']}")
    for place in floor["places"]:
        if not place["id"].startswith(floor["id"] + "-"):
            raise ValueError("El identificador debe ser único entre pisos.")
        if place["category"] not in {"aula", "departamento", "laboratorio", "servicio", "oficina"}:
            raise ValueError("Categoría desconocida.")
        if not place["name"].strip() or "verificar" in place["name"].lower():
            raise ValueError("No se admiten nombres vacíos o inventados como pendientes.")
        if not place.get("queryOnly") and place.get("fontSize", 12) < 7:
            raise ValueError("Las etiquetas visibles no deben volverse ilegibles.")
        if not 0 <= place["position"]["x"] < floor["sourceWidth"] or not 0 <= place["position"]["y"] < floor["sourceHeight"]:
            raise ValueError("Etiqueta fuera del sistema de coordenadas del plano.")
