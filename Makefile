SHELL := /bin/bash
COMPOSE := docker compose
GRADLE := ./gradlew
GRADLE_DIR := backend

# Carga .env y exporta las variables al entorno de los comandos.
# Sin esto, bootRun arranca sin GOOGLE_CLIENT_ID y Spring falla al validar.
ifneq (,$(wildcard .env))
include .env
export
endif

.DEFAULT_GOAL := help
.PHONY: help up down logs psql reset db-shell build boot run test test-all clean env check-env

help: ## Muestra esta ayuda
	@grep -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) \
		| awk 'BEGIN {FS = ":.*?## "}; {printf "\033[36m%-15s\033[0m %s\n", $$1, $$2}'

env: ## Crea .env a partir de .env.example si no existe
	@if [ ! -f .env ]; then cp .env.example .env && echo ".env creado desde .env.example"; else echo ".env ya existe"; fi

up: ## Levanta PostgreSQL
	$(COMPOSE) up -d --wait

down: ## Detiene los contenedores
	$(COMPOSE) down

logs: ## Sigue los logs de PostgreSQL
	$(COMPOSE) logs -f

psql: ## Abre una shell psql contra el contenedor
	$(COMPOSE) exec postgres psql -U $${POSTGRES_USER:-fiuba_connect} -d $${POSTGRES_DB:-fiuba_connect}

db-shell: psql ## Alias de psql

reset: ## Borra el volumen de PostgreSQL y lo recrea desde cero
	$(COMPOSE) down -v
	$(COMPOSE) up -d --wait
	@echo "Base de datos reiniciada."

build: ## Compila el backend
	cd $(GRADLE_DIR) && $(GRADLE) clean build

boot: ## Arranca el backend en modo dev
	@$(MAKE) check-env
	cd $(GRADLE_DIR) && $(GRADLE) bootRun --args='--spring.profiles.active=dev'

check-env:
	@if [ -z "$${GOOGLE_CLIENT_ID:-}" ] || [ -z "$${GOOGLE_CLIENT_SECRET:-}" ]; then \
		echo "Faltan GOOGLE_CLIENT_ID y/o GOOGLE_CLIENT_SECRET."; \
		echo "Configurá esas variables en .env o en el entorno antes de ejecutar make boot."; \
		echo "Podés crear la plantilla con: make env"; \
		exit 1; \
	fi

run: boot ## Alias de boot

test: ## Corre los tests
	cd $(GRADLE_DIR) && $(GRADLE) test

test-all: ## Tests + verificación completa
	cd $(GRADLE_DIR) && $(GRADLE) check

clean: ## Limpia artefactos de build
	cd $(GRADLE_DIR) && $(GRADLE) clean
