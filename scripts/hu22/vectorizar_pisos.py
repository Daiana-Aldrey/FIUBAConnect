#!/usr/bin/env python3
"""Genera las seis plantas restantes a partir de las imágenes originales del PDF.

Los rótulos y sus regiones revisadas están en campusFloorPlans.json. Reutiliza
el trazado sin simplificación del segundo piso y nunca escribe piso-2.svg.
--floor permite generar o comprobar una sola planta sin escribir las demás.
"""

import argparse
import hashlib
import io
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

import numpy as np
import pymupdf
from PIL import Image
from scipy import ndimage, signal

sys.dont_write_bytecode = True
from vectorizar_segundo_piso import trace

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "frontend/src/data/campusFloorPlans.json"
REFINEMENTS = Path(__file__).with_name("refinamientos.json")
DESTINATION = ROOT / "frontend/public/mapas"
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


def refine_stairs(rgb: np.ndarray, mask: np.ndarray, recipe: dict) -> tuple[np.ndarray, np.ndarray]:
    """Separa peldaños usando su contraste original, sin repetir ni dibujar líneas.

    La mediana se toma a lo largo del peldaño y el contraste perpendicularmente.
    Solo puede incorporar tinta donde el píxel original es oscuro. Las paredes,
    barandas y aberturas correctas se conservan desde la máscara de entrada.
    """
    if hashlib.sha256(mask.tobytes()).hexdigest() != recipe["inputMaskSha256"]:
        raise ValueError("Cambió la base revisada de las escaleras.")
    if (recipe["window"] != 3 or recipe["alongTreadWindow"] != 3
            or not 0 < recipe["contrast"] <= 20
            or not 0 < recipe["solidMax"] < recipe["inkMax"] <= 190):
        raise ValueError("Parámetros de contraste de escaleras no válidos.")
    value = rgb.max(axis=2).astype(float)
    choices = []
    for axis in (0, 1):
        size = (1, recipe["alongTreadWindow"]) if axis == 0 else (recipe["alongTreadWindow"], 1)
        filtered = ndimage.median_filter(value, size=size, mode="nearest")
        mean = ndimage.uniform_filter1d(filtered, size=recipe["window"], axis=axis, mode="nearest")
        choices.append(((value < recipe["solidMax"]) |
                        ((value < recipe["inkMax"]) & (filtered < mean - recipe["contrast"]))).astype(np.uint8))
    result = mask.copy()
    allowed = np.zeros_like(mask, dtype=bool)
    visited = np.zeros_like(allowed)
    for item in recipe["regions"]:
        a, b, c, d = item["bounds"]
        reviewed = region_mask(mask.shape, [[a, b, c, d]])
        if (visited & reviewed).any():
            raise ValueError("Las regiones de escaleras no pueden superponerse.")
        visited |= reviewed
        if hashlib.sha256(rgb[b:d, a:c].astype(np.uint8).tobytes()).hexdigest() != item["sourceRgbSha256"]:
            raise ValueError(f"Cambió la fuente de la escalera {item['id']}.")

        def within(bounds: list) -> np.ndarray:
            x1, y1, x2, y2 = bounds
            if not (a <= x1 < x2 <= c and b <= y1 < y2 <= d):
                raise ValueError("Corrección fuera de la escalera revisada.")
            return region_mask(mask.shape, [bounds])

        for x1, y1, x2, y2, axis in item["flights"]:
            if axis not in (0, 1):
                raise ValueError("Orientación de peldaños desconocida.")
            flight = within([x1, y1, x2, y2])
            result[flight] = choices[axis][flight]
            allowed |= flight
        for bounds in item["preserveRegions"]:
            protected = within(bounds)
            result[protected] = mask[protected]
            allowed[protected] = False
        for bounds in item.get("sourceRails", []):
            rail = within(bounds)
            if (rail & ~allowed).any():
                raise ValueError("Una baranda revisada debe estar dentro de un tramo autorizado.")
            result[rail] = (value[rail] < recipe["inkMax"]).astype(np.uint8)
        if hashlib.sha256(result[b:d, a:c].tobytes()).hexdigest() != item["maskSha256"]:
            raise ValueError(f"La escalera {item['id']} no coincide con la inspección visual.")
    if not np.array_equal(result[~allowed], mask[~allowed]):
        raise ValueError("Se alteraron trazos fuera de las ventanas de escaleras.")
    added = (result != 0) & (mask == 0)
    if np.any(value[added] >= recipe["inkMax"]):
        raise ValueError("Se intentó dibujar sobre un píxel claro del plano original.")
    if hashlib.sha256(result.tobytes()).hexdigest() != recipe["outputMaskSha256"]:
        raise ValueError("Las escaleras no coinciden con el resultado revisado.")
    return result, allowed


def refine_mask(rgb: np.ndarray, floor: dict, source: np.ndarray,
                baseline: np.ndarray, recipe: dict, witness: int) -> tuple[np.ndarray, dict]:
    """Refina la base revisada sin erosionar, suavizar ni reconstruir paredes.

    Las cajas adicionales y los componentes de ruido se revisaron contra el
    PDF. Las huellas fijan exactamente la entrada y el resultado aceptados.
    Las adiciones son tinta original: extremos en restoreRegions o muestras
    arquitectónicas explícitas en sourceGeometryRegions. Estas últimas también
    permiten separar escalones empastados mediante un umbral local revisado.
    """
    if hashlib.sha256(baseline.tobytes()).hexdigest() != recipe["baselineMaskSha256"]:
        raise ValueError(f"Cambió la base arquitectónica de {floor['id']}; requiere revisión.")
    known = [bounds for place in floor["places"] for bounds in place["sourceBounds"]]
    extra = [box for box in floor["additionalTextRegions"]
             if box[3] - box[1] <= 14 or box[2] - box[0] <= 14]
    text = region_mask(source.shape, known + extra + recipe["textRegions"], padding=1)
    lines = np.zeros_like(text)
    # Cada segmento protegido debe entrar desde seis píxeles consecutivos de
    # tinta original fuera del texto. Termina en el primer hueco: no prolonga
    # un muro ni conserva la palabra completa porque toque un tabique.
    for transpose in (False, True):
        labels = text.T if transpose else text
        ink = source.T if transpose else source
        keep = lines.T if transpose else lines
        for row in range(labels.shape[0]):
            edges = np.diff(np.pad(labels[row].astype(np.int8), 1))
            for start, end in zip(np.flatnonzero(edges == 1), np.flatnonzero(edges == -1)):
                if start >= witness and not labels[row, start - witness:start].any() and ink[row, start - witness:start].all():
                    gaps = np.flatnonzero(ink[row, start:end] == 0)
                    stop = start + int(gaps[0]) if len(gaps) else end
                    keep[row, start:stop] = True
                if end + witness <= labels.shape[1] and not labels[row, end:end + witness].any() and ink[row, end:end + witness].all():
                    gaps = np.flatnonzero(ink[row, start:end] == 0)
                    first = start + int(gaps[-1]) + 1 if len(gaps) else start
                    keep[row, first:end] = True

    protected = region_mask(source.shape, floor["protectedRegions"] + recipe["preserveRegions"])
    cleaned = baseline.copy()
    cleaned[text & ~lines & ~protected] = 0
    allowed = text.copy()
    for a, b, c, d, expected in recipe["restoreRegions"]:
        reviewed = region_mask(source.shape, [[a, b, c, d]])
        restore = reviewed & lines & (source != 0) & (baseline == 0)
        if int(restore.sum()) != expected or (restore & protected).any():
            raise ValueError("Cambió un extremo arquitectónico revisado.")
        cleaned[restore] = 1
        allowed |= reviewed

    red, green, blue = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
    gray = .299 * red + .587 * green + .114 * blue
    route = (green > red + 12) & (green > blue + 12) & (green > 50)
    near_route = ndimage.binary_dilation(route, iterations=3)
    color_spill = (green - red >= 3) & (green - blue >= 3)
    # Listas cerradas: NO se descartan todos los componentes pequeños. Cada halo
    # de anotación y cada punto gris de fondo se contrastó visualmente con el PDF.
    for components, from_route in ((recipe["noiseComponents"], True),
                                   (recipe["backgroundComponents"], False)):
        for a, b, c, d, expected in components:
            reviewed = region_mask(source.shape, [[a, b, c, d]])
            pixels = reviewed & (cleaned != 0)
            neighborhood = cleaned[max(0, b - 1):d + 1, max(0, a - 1):c + 1]
            if (int(pixels.sum()) != expected or not 1 <= expected <= 16
                    or max(c - a, d - b) > 6 or int(neighborhood.sum()) != expected
                    or protected[pixels].any()):
                raise ValueError("Un componente de ruido no coincide con el revisado.")
            if from_route:
                if not near_route[pixels].all() or not color_spill[pixels].all() or gray[pixels].min() < 78:
                    raise ValueError("El halo revisado no corresponde a una anotación verde.")
            elif expected != 1 or gray[pixels].min() < 150 or np.ptp(rgb[pixels], axis=1).max() > 20:
                raise ValueError("El punto de fondo revisado no es ruido gris tenue.")
            cleaned[pixels] = 0
            allowed |= reviewed

    reviewed_geometry = np.zeros_like(text)
    source_evidence = source.copy()
    for item in recipe.get("reviewedTextRegions", []):
        reviewed = region_mask(source.shape, [item["bounds"]])
        cleaned[reviewed] = 0
        allowed |= reviewed
    for item in recipe.get("reviewedNoiseComponents", []):
        a, b, c, d = item["bounds"]
        reviewed = region_mask(source.shape, [[a, b, c, d]])
        patch = cleaned[b:d, a:c]
        neighborhood = cleaned[max(0, b - 1):d + 1, max(0, a - 1):c + 1]
        if (int(patch.sum()) != item["pixels"] or int(neighborhood.sum()) != item["pixels"]
                or protected[reviewed].any()
                or hashlib.sha256(patch.tobytes()).hexdigest() != item["maskSha256"]
                or hashlib.sha256(rgb[b:d, a:c].astype(np.uint8).tobytes()).hexdigest() != item["sourceRgbSha256"]):
            raise ValueError("Cambió un artefacto aislado revisado contra el PDF.")
        cleaned[reviewed] = 0
        allowed |= reviewed
    for item in recipe.get("sourceGeometryRegions", []):
        a, b, c, d = item["bounds"]
        reviewed = region_mask(source.shape, [[a, b, c, d]])
        threshold = item["maxGray"]
        if not 0 < threshold <= 190:
            raise ValueError("Umbral local fuera del rango revisado.")
        pixels = rgb[b:d, a:c].astype(np.uint8)
        if hashlib.sha256(pixels.tobytes()).hexdigest() != item["sourceRgbSha256"]:
            raise ValueError(f"Cambió la fuente de la corrección {item['id']}.")
        patch = gray[b:d, a:c] < threshold
        if not item["allowColoredInk"]:
            patch &= source[b:d, a:c] != 0
        # La tinta coloreada solo se admite en la franja arquitectónica exacta
        # revisada bajo una anotación verde, nunca en el plano completo.
        patch = patch.astype(np.uint8)
        if hashlib.sha256(patch.tobytes()).hexdigest() != item["maskSha256"]:
            raise ValueError(f"Cambió la geometría revisada de {item['id']}.")
        cleaned[b:d, a:c] = patch
        source_evidence[b:d, a:c] = patch
        reviewed_geometry |= reviewed
        allowed |= reviewed
    for item in recipe.get("sourceGeometryRegions", []):
        a, b, c, d = item["bounds"]
        if hashlib.sha256(cleaned[b:d, a:c].tobytes()).hexdigest() != item["maskSha256"]:
            raise ValueError("Dos correcciones arquitectónicas se contradicen.")

    if "stairs" in recipe:
        cleaned, stair_regions = refine_stairs(rgb, cleaned, recipe["stairs"])
        allowed |= stair_regions
        reviewed_geometry |= stair_regions
        source_evidence[stair_regions] |= (rgb.max(axis=2)[stair_regions] < recipe["stairs"]["inkMax"]).astype(np.uint8)

    if not np.array_equal(cleaned[~allowed], baseline[~allowed]):
        raise ValueError("Se alteraron trazos fuera de las regiones de refinamiento.")
    untouched_protection = protected & ~reviewed_geometry
    if not np.array_equal(cleaned[untouched_protection], baseline[untouched_protection]):
        raise ValueError("Se alteraron detalles arquitectónicos protegidos.")
    if np.any(cleaned > source_evidence):
        raise ValueError("Se agregó tinta inexistente en el PDF.")
    if hashlib.sha256(cleaned.tobytes()).hexdigest() != recipe["refinedMaskSha256"]:
        raise ValueError(f"El refinamiento de {floor['id']} no coincide con la revisión visual.")
    return cleaned, {
        "removed": int(((baseline != 0) & (cleaned == 0)).sum()),
        "restored": int(((baseline == 0) & (cleaned != 0)).sum()),
        "noise": (len(recipe["noiseComponents"]) + len(recipe["backgroundComponents"])
                  + len(recipe.get("reviewedNoiseComponents", []))),
    }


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


def trace_reviewed_mask(mask: np.ndarray, tolerance: float) -> tuple[str, int]:
    """Reduce microquiebres conservando todos los contornos y centros de píxel."""
    import cairosvg
    from skimage import measure
    if tolerance != .3:
        raise ValueError("Tolerancia de contorno distinta de la revisada (0.3 px).")
    contours = measure.find_contours(np.pad(mask, 1), .5, fully_connected="high")
    h, w = mask.shape
    for actual in (tolerance, .2, .1):
        paths = []
        for contour in contours:
            simplified = measure.approximate_polygon(contour, tolerance=actual)
            if len(simplified) < 4 or not np.array_equal(simplified[0], simplified[-1]):
                raise ValueError("La simplificación perdió un contorno cerrado.")
            xy = simplified[:, [1, 0]] - 1
            paths.append("M" + " L".join(f"{x:g},{y:g}" for x, y in xy) + " Z")
        path = " ".join(paths)
        check = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-.5 -.5 {w} {h}">'
                 f'<path fill="#111" fill-rule="evenodd" d="{path}"/></svg>').encode()
        raster = cairosvg.svg2png(bytestring=check, output_width=w, output_height=h, background_color="white")
        with Image.open(io.BytesIO(raster)) as image:
            occupancy = np.asarray(image.convert("L")) < 128
        if np.array_equal(occupancy, mask != 0):
            return path, len(contours)
    # Una planta que no admite simplificación conserva íntegro el trazado.
    return trace(mask)


def clean_elevator_symbols(rgb: np.ndarray, mask: np.ndarray, cabins: list) -> tuple[np.ndarray, list, np.ndarray]:
    """Regulariza cabinas identificadas en su propia fuente, sin mover los huecos."""
    result = mask.copy()
    allowed = np.zeros_like(mask, dtype=bool)
    layers = []
    for cabin in cabins:
        a, b, c, d = cabin["bounds"]
        window = region_mask(mask.shape, [[a, b, c, d]])
        if (allowed & window).any() or not (7 <= c - a <= 22 and 6 <= d - b <= 18):
            raise ValueError("Cabina superpuesta o fuera de las dimensiones revisadas.")
        if hashlib.sha256(rgb[b:d, a:c].astype(np.uint8).tobytes()).hexdigest() != cabin["sourceRgbSha256"]:
            raise ValueError("Cambió la fuente revisada de una cabina.")
        result[window] = 0
        allowed |= window
        x1, y1, x2, y2 = a + .5, b + .5, c - .5, d - .5
        # Marco y diagonales de esta misma cabina: intersección en su centro.
        commands = (f'M{x1},{y1} H{x2} V{y2} H{x1} Z '
                    f'M{x1},{y1} L{x2},{y2} M{x2},{y1} L{x1},{y2}')
        layers.append(f'<path fill="none" stroke="#111" stroke-width="0.9" stroke-linecap="round" stroke-linejoin="round" d="{commands}"/>')
    if not np.array_equal(result[~allowed], mask[~allowed]):
        raise ValueError("Se alteró geometría fuera de las cabinas.")
    return result, layers, allowed


def locally_measured_treads(value: np.ndarray, bounds: list, axis: int,
                            settings: dict) -> tuple[list, float, list]:
    """Mide el espesor contra los valles vecinos, sin confundir una serie con un muro.

    En un JPEG gris, la prominencia global puede abarcar varios peldaños aunque
    cada cresta esté separada en la fuente. Solo cambia la medida del espesor;
    posiciones, interrupciones y extremos siguen medidos en la imagen original.
    """
    from vectorizar_subsuelo import tread_lines
    a, b, c, d = bounds
    profile = np.median(value[b:d, a:c], axis=0 if axis == 1 else 1)
    padded = np.pad(profile, 1, constant_values=max(220.0, float(profile.max())))
    peaks, _ = signal.find_peaks(-padded, prominence=settings["prominence"])
    if not len(peaks):
        return [], 0.0, []
    global_widths = signal.peak_widths(-padded, peaks, rel_height=.5)[0]
    prominence = signal.peak_prominences(-padded, peaks, wlen=settings["widthWindow"])
    # Una meseta sin contraste local no se interpreta como un peldaño fino.
    measurable = prominence[0] >= settings["prominence"]
    widths = np.zeros(len(peaks))
    if measurable.any():
        local = tuple(np.ascontiguousarray(part[measurable]) for part in prominence)
        widths[measurable] = signal.peak_widths(-padded, peaks[measurable], rel_height=.5,
                                               prominence_data=local)[0]
    accepted, broad = {}, []
    for peak, width, reliable, original_width in zip(peaks, widths, measurable, global_widths):
        index = int(peak - 1)
        if not 0 <= index < len(profile) or profile[index] >= settings["inkMax"]:
            continue
        if not reliable or width > settings["maxWidth"]:
            extent = width if reliable else original_width
            first, last = max(0, int(np.floor(index - extent / 2))), min(len(profile), int(np.ceil(index + extent / 2)) + 1)
            broad.append([a + first, b, a + last, d] if axis == 1 else [a, b + first, c, b + last])
        elif width >= settings["minWidth"]:
            left, center, right = padded[peak - 1:peak + 2]
            curvature = left - 2 * center + right
            offset = float(np.clip(.5 * (left - right) / curvature, -.5, .5)) if curvature > 0 else 0.0
            accepted[round(index + offset + (a if axis == 1 else b), 3)] = float(width)
    # Reutiliza la evidencia y el cálculo de extremos del procesador existente.
    lines, _, _ = tread_lines(value, bounds, axis, settings | {"maxWidth": float("inf")})
    lines = [line for line in lines if line[0 if axis == 1 else 1] in accepted]
    width = float(np.median([accepted[line[0 if axis == 1 else 1]] for line in lines])) if lines else 0.0
    return lines, round(width, 3), broad


def generate_reviewed_floor(rgb: np.ndarray, floor: dict, recipe: dict, witness: int,
                            *, reviewed: bool = True) -> tuple[bytes, dict]:
    """Refina solo ventanas verificadas; cada planta conserva su propia receta."""
    if floor["id"] not in FLOORS - {"subsuelo"}:
        raise ValueError("Esta etapa solo admite planta baja y pisos 1, 3, 4 y 5.")
    # Reutiliza la medición pura ya probada, sin ejecutar ni modificar el
    # procesador del subsuelo y sin compartir su configuración arquitectónica.
    from vectorizar_subsuelo import tread_lines
    validate_data(floor)
    source, baseline = architecture_mask(rgb, floor)
    before, base_stats = refine_mask(rgb, floor, source, baseline, recipe, witness)
    quality = recipe.get("quality")
    if not quality or hashlib.sha256(before.tobytes()).hexdigest() != quality["inputMaskSha256"]:
        raise ValueError("Cambió la base de la mejora revisada.")
    mask = before.copy()
    value = rgb.max(axis=2).astype(float)
    allowed = np.zeros_like(mask, dtype=bool)
    visited = np.zeros_like(allowed)
    layers, flights = [], []

    def source_region(item: dict) -> np.ndarray:
        window = region_mask(mask.shape, [item["bounds"]])
        a, b, c, d = item["bounds"]
        if hashlib.sha256(rgb[b:d, a:c].astype(np.uint8).tobytes()).hexdigest() != item["sourceRgbSha256"]:
            raise ValueError(f"Cambió la fuente revisada de {item['id']}.")
        return window

    for group in quality["stairs"]:
        window = source_region(group)
        protected = region_mask(mask.shape, group.get("preserveRegions", []))
        if (protected & ~window).any():
            raise ValueError("Protección fuera de su escalera.")
        settings = quality["treads"] | group.get("treads", {})
        if (not 0 < settings["prominence"] <= 100
                or not 0 < settings["inkMax"] <= settings["supportMax"] <= 220
                or not 0 < settings["minWidth"] <= settings["maxWidth"] <= 3
                or not .5 <= settings["minSupport"] <= 1 or settings["minLength"] < 2):
            raise ValueError("Parámetros de medición fuera del rango revisado.")
        if "widthWindow" in settings and settings["widthWindow"] not in (3, 5, 7):
            raise ValueError("La ventana de contraste local debe ser 3, 5 o 7.")
        for index, flight in enumerate(group["flights"]):
            a, b, c, d, axis = flight
            region = region_mask(mask.shape, [[a, b, c, d]])
            if axis not in (0, 1) or (region & ~window).any():
                raise ValueError("Tramo fuera de su escalera u orientación inválida.")
            if (region & visited).any():
                raise ValueError("Las ventanas de tramos no pueden superponerse.")
            visited |= region
            if index in group.get("preserveFlights", []):
                flights.append({"id": group["id"], "flight": index, "preserved": True})
                continue
            measure = locally_measured_treads if "widthWindow" in settings else tread_lines
            lines, width, broad = measure(value, flight[:4], axis, settings)
            if len(lines) < 2:
                flights.append({"id": group["id"], "flight": index, "preserved": True})
                continue
            region &= ~protected & ~region_mask(mask.shape, broad)
            mask[region] = 0
            allowed |= region
            commands = " ".join(f'M{x1:g},{y1:g} L{x2:g},{y2:g}' for x1, y1, x2, y2 in lines)
            layers.append(f'<path fill="none" stroke="#111" stroke-width="{width:g}" stroke-linecap="butt" d="{commands}"/>')
            flights.append({"id": group["id"], "flight": index, "lines": lines, "width": width})
    corrections = []
    for kind in ("clearRegions", "wallRegions"):
        for item in quality.get(kind, []):
            window = source_region(item)
            a, b, c, d = item["bounds"]
            previous = mask[window].copy()
            if kind == "clearRegions":
                mask[window] = 0
            else:
                if not 0 < item["inkMax"] <= 210:
                    raise ValueError("Umbral de recuperación fuera del rango revisado.")
                # Solo tinta observada: no cierra puertas ni completa huecos.
                mask[b:d, a:c] |= (value[b:d, a:c] < item["inkMax"]).astype(np.uint8)
            allowed |= window
            corrections.append({"id": item["id"], "kind": kind,
                                "restored": int(((previous == 0) & (mask[window] != 0)).sum()),
                                "removed": int(((previous != 0) & (mask[window] == 0)).sum())})
    if not np.array_equal(mask[~allowed], before[~allowed]):
        raise ValueError("Cambió arquitectura fuera de las ventanas revisadas.")
    mask, symbols, _ = clean_elevator_symbols(rgb, mask, quality.get("elevators", []))
    layers.extend(symbols)
    path, count = (trace_reviewed_mask(mask, quality["contourTolerance"])
                   if "contourTolerance" in quality else trace(mask))
    content = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {floor["sourceWidth"]} {floor["sourceHeight"]}">\n'
               f'<path fill="#111" fill-rule="evenodd" d="{path}"/>\n' + "\n".join(layers) + '\n</svg>\n').encode()
    root = ET.fromstring(content)
    if any(child.tag != "{http://www.w3.org/2000/svg}path" for child in root):
        raise ValueError("Solo se admite geometría vectorial.")
    digest = hashlib.sha256(content).hexdigest()
    if reviewed and digest != quality.get("svgSha256"):
        raise ValueError("La salida no coincide con el candidato inspeccionado.")
    return content, {"floor": floor["id"], "contours": count, "flights": flights,
                     "corrections": corrections, "elevators": len(symbols), "base": base_stats, "svgSha256": digest}


def individual_main(floor_id: str, description: str) -> None:
    """CLI común; el módulo individual fija la única planta que puede escribir."""
    from vectorizar_subsuelo import in_repository
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("pdf", nargs="?", type=Path,
                        default=Path("/mnt/c/Users/solyo/Downloads/Plano facultad de ingenieria PC color.pdf"))
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--candidate", type=Path, help="Propuesta fuera del repositorio; no cambia el SVG activo.")
    mode.add_argument("--install", action="store_true", help="Instala únicamente el candidato inspeccionado de este piso.")
    mode.add_argument("--check", action="store_true", help="Comprueba sin escribir (predeterminado).")
    parser.add_argument("--preview", type=Path, help="Vista previa PNG 4× fuera del repositorio.")
    parser.add_argument("--report", type=Path, help="Mediciones JSON fuera del repositorio.")
    args = parser.parse_args()
    try:
        if floor_id not in FLOORS - {"subsuelo"}:
            raise ValueError("Planta no permitida en este procesador.")
        outputs = [p for p in (args.candidate, args.preview, args.report) if p]
        for p in outputs:
            if in_repository(p):
                raise ValueError("Las propuestas, informes y vistas previas deben quedar fuera del repositorio.")
            if p.resolve() == args.pdf.resolve() or (p.exists() and args.pdf.exists() and p.samefile(args.pdf)):
                raise ValueError("Una salida no puede sobrescribir el PDF original.")
        if len({str(p.resolve()) for p in outputs}) != len(outputs):
            raise ValueError("Las salidas deben usar destinos distintos.")
        manifest = json.loads(MANIFEST.read_text())
        recipes = json.loads(REFINEMENTS.read_text())
        pdf = args.pdf.read_bytes()
        if (hashlib.sha256(pdf).hexdigest() != manifest["sourcePdfSha256"]
                or recipes["sourcePdfSha256"] != manifest["sourcePdfSha256"]
                or recipes["version"] != 1 or recipes["lineWitnessPixels"] != 6):
            raise ValueError("PDF o receta distintos de la referencia revisada.")
        floor = next(f for f in manifest["floors"] if f["id"] == floor_id)
        with pymupdf.open(stream=pdf, filetype="pdf") as document:
            if len(document) != 7:
                raise ValueError("Correspondencia de páginas inesperada.")
            rgb = read_source(document, floor)
        content, report = generate_reviewed_floor(rgb, floor, recipes["floors"][floor_id],
                                                  recipes["lineWitnessPixels"], reviewed=not bool(args.candidate))
        preview = None
        if args.preview:
            import cairosvg
            preview = cairosvg.svg2png(bytestring=content, scale=4, background_color="white")
        destination = DESTINATION / f"{floor_id}.svg"
        if not args.candidate and not args.install and destination.read_bytes() != content:
            raise ValueError("El SVG activo difiere de la generación reproducible.")
        if args.candidate:
            args.candidate.write_bytes(content)
        if args.preview:
            args.preview.write_bytes(preview)
        if args.report:
            args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
        if args.install:
            destination.write_bytes(content)
        print(f'{floor_id}: {sum(not r.get("preserved", False) for r in report["flights"])} tramos vectoriales, '
              f'{sum(len(r.get("lines", [])) for r in report["flights"])} segmentos; SHA-256 {report["svgSha256"]}.')
        print("Candidato generado; activo intacto." if args.candidate else "SVG instalado solo para esta planta." if args.install
              else "OK: SVG idéntico; sin escritura del plano.")
    except (OSError, ValueError, KeyError, StopIteration, ET.ParseError) as error:
        parser.exit(1, f"Error: {error}\n")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pdf", type=Path)
    parser.add_argument("--floor", choices=sorted(FLOORS), help="Procesa únicamente esta planta.")
    parser.add_argument("--check", action="store_true", help="Comprueba sin escribir.")
    args = parser.parse_args()
    try:
        manifest = json.loads(MANIFEST.read_text())
        refinements = json.loads(REFINEMENTS.read_text())
        if (refinements["version"] != 1 or refinements["lineWitnessPixels"] != 6
                or refinements["sourcePdfSha256"] != manifest["sourcePdfSha256"]
                or set(refinements["floors"]) != FLOORS):
            raise ValueError("Receta de refinamiento incompatible con la fuente revisada.")
        pdf = args.pdf.read_bytes()
        if hashlib.sha256(pdf).hexdigest() != manifest["sourcePdfSha256"]:
            raise ValueError("El PDF es distinto de la fuente revisada; no se escribirá ningún SVG.")
        pending = []
        with pymupdf.open(stream=pdf, filetype="pdf") as document:
            if len(document) != 7 or [floor["id"] for floor in manifest["floors"]] != ["subsuelo", "planta-baja", "piso-1", "piso-3", "piso-4", "piso-5"]:
                raise ValueError("Correspondencia de páginas o pisos inesperada.")
            for floor in manifest["floors"]:
                if args.floor and floor["id"] != args.floor:
                    continue
                validate_data(floor)
                rgb = read_source(document, floor)
                if floor["id"] == "subsuelo":
                    # Un único procesador definitivo, incluso al usar esta CLI.
                    from vectorizar_subsuelo import generate_floor
                    content, report = generate_floor(rgb, floor, refinements["floors"]["subsuelo"],
                                                     refinements["lineWitnessPixels"])
                    count, changes = report["contours"], report["base"]
                elif "quality" in refinements["floors"][floor["id"]]:
                    content, report = generate_reviewed_floor(rgb, floor, refinements["floors"][floor["id"]],
                                                              refinements["lineWitnessPixels"])
                    count, changes = report["contours"], report["base"]
                else:
                    original, baseline = architecture_mask(rgb, floor)
                    cleaned, changes = refine_mask(rgb, floor, original, baseline,
                                                   refinements["floors"][floor["id"]],
                                                   refinements["lineWitnessPixels"])
                    path, count = trace(cleaned)
                    content = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {floor["sourceWidth"]} {floor["sourceHeight"]}">\n'
                               f'<path fill="#111" fill-rule="evenodd" d="{path}"/>\n</svg>\n').encode()
                    root = ET.fromstring(content)
                    if len(root) != 1 or root[0].tag != "{http://www.w3.org/2000/svg}path":
                        raise ValueError("El SVG debe contener solamente geometría.")
                destination = DESTINATION / f'{floor["id"]}.svg'
                if args.check and destination.read_bytes() != content:
                    raise ValueError(f"El SVG no coincide con la generación reproducible: {destination.name}")
                pending.append((destination, content))
                print(f'{floor["id"]}: página {floor["pdfPage"]}, {count} contornos, '
                      f'refinamiento -{changes["removed"]}/+{changes["restored"]} píxeles, '
                      f'{changes["noise"]} artefactos retirados, {len(floor["places"])} nombres conservados.')
        # Valida todas las plantas solicitadas antes de reemplazar sus salidas.
        if not args.check:
            for destination, content in pending:
                destination.write_bytes(content)
        print(f"OK: {len(pending)} SVG coinciden byte por byte." if args.check
              else f"OK: {len(pending)} SVG generados; plantas no solicitadas intactas.")
    except (OSError, ValueError, KeyError, ET.ParseError) as error:
        parser.exit(1, f"Error: {error}\n")


if __name__ == "__main__":
    main()
