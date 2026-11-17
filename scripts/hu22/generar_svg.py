"""Trazado, símbolos y generación SVG de plantas revisadas.

La geometría se deriva de las máscaras y de las recetas de cada piso.
"""

import hashlib
import io
import xml.etree.ElementTree as ET

import numpy as np
from PIL import Image
from scipy import signal

from fuente_y_mascaras import FLOORS, architecture_mask, region_mask, validate_data
from refinar_geometria import refine_mask
from vectorizar_segundo_piso import trace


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
