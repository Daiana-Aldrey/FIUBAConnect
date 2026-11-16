#!/usr/bin/env python3
"""Comprueba los resaltados de HU22 sin escribir datos ni SVG arquitectónicos.

Usa las dependencias de requirements.txt. --output-dir genera vistas y un
informe fuera del repositorio. Las comprobaciones complementan la revisión
visual del PDF: no detectan habitaciones ni autorizan cierres automáticos.
"""

import argparse
import hashlib
import io
import json
from pathlib import Path
import re

import cairosvg
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import pymupdf
from scipy import ndimage

from configuracion import cargar_plantas

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "frontend/src/data"
SVG = ROOT / "frontend/public/mapas"

# Biblioteca y Sala Silenciosa son dos rótulos del recinto central del PDF.
# Solo Biblioteca tiene región, para no duplicar la misma superficie.
SHARED_LABELS = {"piso-3-biblioteca": {"piso-3-sala-silenciosa"}}
COLORS = {"aula": "#2563eb", "laboratorio": "#16a34a",
          "departamento": "#d97706", "oficina": "#64748b", "servicio": "#7c3aed"}


def read_floors():
    manifest = cargar_plantas()
    floors = manifest["floors"]
    source = (DATA / "campusSecondFloor.ts").read_text()
    places = []
    for line in source.splitlines():
        if "{ id:" not in line:
            continue
        def string(key):
            match = re.search(rf"\b{key}: '([^']+)'", line)
            if not match:
                raise ValueError(f"Registro de segundo piso no reconocido: {key}")
            return match[1]
        x, y = re.search(r"position: \{ x: ([\d.]+), y: ([\d.]+) \}", line).groups()
        place = {"id": string("id"), "name": string("name"),
                 "category": string("category"), "position": {"x": float(x), "y": float(y)}}
        path = re.search(r"path: '([^']+)'", line)
        if path:
            place["region"] = {"path": path[1]}
        place["queryOnly"] = "queryOnly: true" in line
        font = re.search(r"fontSize: ([\d.]+)", line)
        place["fontSize"] = float(font[1]) if font else 9
        breaks = re.search(r"lineBreaks: (\[[^\]]*\])", line)
        place["lineBreaks"] = json.loads(breaks[1]) if breaks else []
        places.append(place)
    if len(places) != len(re.findall(r"\bid: '", source)):
        raise ValueError("No se pudieron leer todos los registros del segundo piso.")
    floors.insert(3, {"id": "piso-2", "sourceWidth": 1526, "sourceHeight": 962,
                      "pdfPage": 4, "places": places})
    return manifest, floors


def raster_path(path, width, height):
    if not re.fullmatch(r"[MLZmlz\d.,\s-]+", path) or not path.rstrip().endswith("Z"):
        raise ValueError("El contorno debe contener polígonos cerrados M/L/Z.")
    coordinates = np.array([float(value) for value in re.findall(r"-?\d+(?:\.\d+)?", path)])
    if len(coordinates) % 2 or np.any(coordinates < 0) or np.any(coordinates[::2] >= width) or np.any(coordinates[1::2] >= height):
        raise ValueError("El contorno contiene coordenadas fuera del plano.")
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}">'
           f'<path d="{path}" fill="black" fill-rule="evenodd"/></svg>')
    image = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg.encode())))
    return np.asarray(image.convert("RGBA"))[:, :, 3] > 127


def inside(mask, position):
    x, y = round(position["x"]), round(position["y"])
    return 0 <= y < mask.shape[0] and 0 <= x < mask.shape[1] and bool(mask[y, x])


def add_labels(image, places):
    draw = ImageDraw.Draw(image)
    for place in places:
        if place.get("queryOnly"):
            continue
        size = place.get("fontSize", 9)
        try:
            font = ImageFont.truetype("DejaVuSans.ttf", max(4, round(size)))
        except OSError:
            font = ImageFont.load_default(size=max(4, round(size)))
        lines = []
        for index, word in enumerate(place["name"].split()):
            if not index or index in place.get("lineBreaks", []):
                lines.append(word)
            else:
                lines[-1] += " " + word
        x, y = place["position"]["x"], place["position"]["y"]
        for index, line in enumerate(lines):
            target_y = y + (index - (len(lines) - 1) / 2) * size * place.get("lineHeight", 1.2)
            widths = place.get("lineWidths", [])
            if index < len(widths):
                # Equivalente visual de textLength/spacingAndGlyphs de React.
                line_image = Image.new("RGBA", (round(font.getlength(line)) + 4, round(size * 2)))
                ImageDraw.Draw(line_image).text((2, 0), line, fill="#171717", font=font)
                box = line_image.getbbox()
                if box:
                    line_image = line_image.crop(box).resize((round(widths[index]), box[3] - box[1]))
                    image.alpha_composite(line_image, (round(x - line_image.width / 2), round(target_y - line_image.height / 2)))
            else:
                draw.text((x, target_y), line, fill="#171717", font=font, anchor="mm")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pdf", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path)
    args = parser.parse_args()
    if args.output_dir and args.output_dir.resolve().is_relative_to(ROOT):
        parser.error("Las vistas previas deben generarse fuera del repositorio.")
    manifest, floors = read_floors()
    if hashlib.sha256(args.pdf.read_bytes()).hexdigest() != manifest["sourcePdfSha256"]:
        print("AVISO: el hash del PDF contenedor cambió; se validan imágenes embebidas de los seis pisos antes de generar resultados.")
    document = pymupdf.open(args.pdf)
    if len(document) != 7:
        parser.error("El PDF debe contener los siete planos originales.")
    errors, report, ids = [], [], set()
    if args.output_dir:
        args.output_dir.mkdir(parents=True, exist_ok=True)
    for floor in floors:
        width, height = floor["sourceWidth"], floor["sourceHeight"]
        png = cairosvg.svg2png(url=str(SVG / (floor["id"] + ".svg")), background_color="white")
        architecture = Image.open(io.BytesIO(png)).convert("RGBA")
        ink = np.asarray(architecture.convert("L")) < 150
        occupied = np.zeros((height, width), dtype=bool)
        overlay = np.zeros((height, width, 4), dtype=np.uint8)
        page = document[floor["pdfPage"] - 1]
        xref = max(page.get_images(full=True), key=lambda item: item[2] * item[3])[0]
        original = Image.open(io.BytesIO(document.extract_image(xref)["image"])).convert("RGB")
        if floor["id"] != "piso-2":
            if original.size != (width, height) or hashlib.sha256(original.tobytes()).hexdigest() != floor["sourceImageSha256"]:
                errors.append(f"{floor['id']}: cambió la fuente del PDF.")
        regions, pending = [], []
        for place in floor["places"]:
            key = place["id"]
            if key in ids:
                errors.append(f"ID duplicado: {key}")
            ids.add(key)
            path = place.get("region", {}).get("path", "").strip()
            if not path:
                pending.append({"id": key, "name": place["name"]})
                continue
            mask = raster_path(path, width, height)
            area = int(mask.sum())
            if area < 40 or not inside(mask, place["position"]):
                errors.append(f"{key}: área insuficiente o etiqueta fuera del interior.")
            if (occupied & mask).any():
                errors.append(f"{key}: comparte píxeles de relleno con otra región.")
            occupied |= mask
            intruders = [p["id"] for p in floor["places"] if p["id"] != key
                         and p["id"] not in SHARED_LABELS.get(key, set()) and inside(mask, p["position"])]
            if intruders:
                errors.append(f"{key}: contiene otras ubicaciones: {intruders}")
            walls = float((mask & ink).sum() / max(1, area))
            core = ndimage.binary_erosion(mask)
            inner_walls = float((core & ink).sum() / max(1, core.sum()))
            # Marching squares previo tiene contacto de un píxel con muros.
            # El núcleo erosionado distingue ese borde de una invasión interior.
            if walls > .05 or inner_walls > .015:
                errors.append(f"{key}: contacto significativo con arquitectura ({walls:.1%}/{inner_walls:.1%}).")
            regions.append({"id": key, "name": place["name"], "area": area,
                            "wallFraction": walls, "interiorWallFraction": inner_walls})
            color = COLORS[place["category"]].lstrip("#")
            overlay[mask] = [int(color[i:i + 2], 16) for i in (0, 2, 4)] + [82]
        bathrooms = [p for p in floor["places"] if re.match(r"^Baños?\b", p["name"], re.I)]
        expected = 0 if floor["id"] == "subsuelo" else 2
        if len(bathrooms) != expected or any(p.get("queryOnly") or not p.get("region") for p in bathrooms):
            errors.append(f"{floor['id']}: baños incompletos, sin contorno u ocultos.")
        report.append({"floor": floor["id"], "regions": regions, "pending": pending,
                       "bathrooms": [p["id"] for p in bathrooms]})
        if args.output_dir:
            colored = Image.fromarray(overlay)
            preview = Image.new("RGBA", (width, height), "white")
            preview.alpha_composite(colored)
            architecture.putalpha(Image.eval(architecture.convert("L"), lambda v: 255 - v))
            preview.alpha_composite(architecture)
            add_labels(preview, floor["places"])
            preview.convert("RGB").save(args.output_dir / f"{floor['id']}-resaltados.png")
            original.save(args.output_dir / f"{floor['id']}-pdf.png")
            if floor["id"] != "piso-2":
                source_overlay = original.convert("RGBA")
                source_overlay.alpha_composite(colored)
                source_overlay.convert("RGB").save(args.output_dir / f"{floor['id']}-contraste-pdf.png")
            for place in bathrooms:
                x, y = place["position"]["x"], place["position"]["y"]
                detail = preview.crop((int(x - 65), int(y - 60), int(x + 65), int(y + 60)))
                detail.resize((650, 600)).convert("RGB").save(args.output_dir / f"{place['id']}-detalle.png")
        print(f"{floor['id']}: {len(regions)} contornos; {len(pending)} sin contorno; {len(bathrooms)} baños visibles.")
    component = (ROOT / "frontend/src/components/CampusFloorMap.tsx").read_text()
    match = re.search(r'<g className="campus-map-highlights"[^>]*>(.*?)</g>', component, re.S)
    if not match:
        errors.append("Falta el grupo de resaltados del mapa.")
    elif re.search(r'<(?:circle|rect)\b|data-highlight-kind="point"', match.group(1)):
        errors.append("El componente todavía dibuja marcadores o rectángulos aproximados.")
    if args.output_dir:
        (args.output_dir / "informe.json").write_text(json.dumps({"floors": report, "errors": errors}, indent=2, ensure_ascii=False))
    if errors:
        parser.exit(1, "\n".join(errors) + "\n")
    print(f"OK: {len(ids)} registros conservados; regiones sin solapamientos ni invasiones detectadas. Revisión visual complementaria requerida.")


if __name__ == "__main__":
    main()
