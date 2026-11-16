#!/usr/bin/env python3
"""Procesador de planta baja; ajustes en floors.planta-baja.quality."""

import sys

sys.dont_write_bytecode = True
from vectorizar_pisos import individual_main

if __name__ == "__main__":
    individual_main("planta-baja", __doc__)
