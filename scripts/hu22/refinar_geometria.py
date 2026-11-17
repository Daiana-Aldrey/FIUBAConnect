"""Refinamientos conservadores sobre máscaras arquitectónicas revisadas.

No reconstruye paredes ni utiliza información geométrica de otros pisos.
"""

import hashlib

import numpy as np
from scipy import ndimage

from fuente_y_mascaras import region_mask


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
