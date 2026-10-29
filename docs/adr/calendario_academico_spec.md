Actúa como un Arquitecto de Software y Desarrollador Full-Stack Senior. Necesitamos implementar la feature "Calendario Académico y Agenda Personal" (pantalla "Agenda") en el proyecto.

IMPORTANTE - FLUJO DE TRABAJO OBLIGATORIO:
No escribas ni modifiques código de implementación todavía. Debes seguir estrictamente estas 3 fases:

1. FASE DE EXPLORACIÓN (Lectura):
   - Revisa el Frontend actual: analiza la estructura de carpetas, rutas, componentes, estilos minimalistas (UI/UX), paleta de colores y sistema de notificaciones (toasts/alerts).
   - Ubica en el Frontend dos puntos de entrada clave:
     b) La sección "Tu agenda" en la pantalla de Home (que deberá redirigir a esta nueva pantalla al hacer click).
   - Revisa el Backend y la Base de Datos: inspecciona la arquitectura actual, ORM/migraciones, mecanismo de seeds, controladores/servicios y el esquema existente (tablas `users`, `personal_data`, `careers`, `departments`, `preferences`, `interests`, `social_networks`).
   - Revisa el archivo `docs/API.md` para respetar el formato y estándar de documentación de endpoints del proyecto.

2. FASE DE PLANIFICACIÓN (Estilo Spec-Kit):
   - Genera un plan de especificación técnica detallado y modular siguiendo todos los lineamientos descritos más abajo.

3. FASE DE CONFIRMACIÓN (Stop Condition):
   - Detente tras presentar el plan y espera mi confirmación explícita o ajustes antes de empezar a implementar código.

---

### HISTORIA DE USUARIO (HU)
**Título:** calendario académico
**Descripción:**
Como estudiante de Ingeniería Informática
quiero consultar las fechas relevantes del calendario académico y agendar las que me interesen
para planificar inscripciones, exámenes, trámites y recordar eventos importantes de mi cursada.

**Criterios de Aceptación (CA):**
1. El sistema muestra el calendario académico con las fechas relevantes.
2. Desde el calendario, el usuario puede seleccionar una fecha o evento y agregarlo a su agenda personal.
3. Al agendar un evento, se muestran su título, fecha y descripción.
4. Una vez agendado correctamente, el sistema muestra una confirmación al usuario.

---

### ESPECIFICACIONES DE DISEÑO UI/UX Y COMPORTAMIENTO (FRONTEND)

1. **Estilo y Navegación:**
   - Diseño minimalista y 100% alineado a la estética y componentes del frontend actual.
   - La pantalla se llamará **"Agenda"**.
   - Se accede desde el botón haciendo click en la sección **"Tu agenda"** dentro del **Home** (configurar la redirección correspondiente).

2. **Layout Principal de la Pantalla "Agenda":**
   - **Vista Principal (Izquierda/Centro) - Calendario Mensual:**
     - Grilla mensual donde cada cuadrito representa un día.
     - **Marcado de rangos completos:** Un evento se pinta/marca en el calendario a lo largo de **todo el rango de días que le corresponde (`start_date` a `end_date`)**, sin importar que dure varios días o que abarque más de un mes (si cruza de mes, debe verse reflejado en todos los meses que corresponda).
     - **Selección de días:** Los días se seleccionan haciendo click sobre el cuadrito del día y se deseleccionan volviendo a hacer click en el mismo día o al cambiar de vista.
     - **Acción al seleccionar un día:** Cuando hay un día seleccionado en el calendario, se habilita/muestra un botón para **agregar un evento personal** en esa fecha (por ejemplo: parcial, entrega, defensa o simplemente un recordatorio).
     - **Creación de evento personal:** Permite definir título, descripción, fecha (inicio/fin), tipo/categoría y **elegir un color** personalizado para que se muestre en el calendario.
   - **Sidebar Derecho - Panel de Eventos:**
     - Cuenta con un selector de **3 vistas**:
       1. `Eventos del año` *(Vista predeterminada por defecto)*: muestra los eventos de todo el año.
       2. `Eventos del mes`: filtra y muestra los eventos correspondientes al mes activo.
       3. `Mis eventos`: muestra los eventos de la agenda personal del usuario (tanto los eventos académicos agregados como los eventos personales creados por el usuario).
     - **Tarjetas de Evento (Minimalistas):**
       - En la tarjeta del sidebar se muestra **únicamente: Nombre, Fecha de inicio y Fecha de fin**.
       - Cada tarjeta se caracteriza visualmente con un **color según su categoría** (o el color elegido por el usuario si es un evento personal).
       - **Botón `(+)`:** Permite agregar ese evento académico a "Mis eventos" (nuestra agenda personal). Al accionar o confirmar el agendado, debe cumplirse el CA #3 (visualizar/confirmar título, fecha y descripción) y CA #4 (mostrar notificación de confirmación al usuario).
       - **Botón `(Ojo)`:** Permite alternar la visibilidad (mostrar/ocultar) de ese evento específico dentro de la grilla del calendario mensual.

---

### LINEAMIENTOS TÉCNICOS PARA EL BACKEND Y BASE DE DATOS

1. **Modelo de Datos, Migraciones y Carga vía JSON Seed:**
   - **Tabla `academic_events`:** Almacena tanto los períodos del calendario académico general como eventos académicos puntuales (charlas, actividades, etc.). Campos sugeridos: `id`, `title`, `description`, `start_date`, `end_date`, `category` (con mapeo de color por categoría), `created_at`.
    - **Tabla de Agenda Personal (ej. `user_events`):** Vinculada por FK a `users.id`. Debe soportar dos orígenes:
     a) Eventos académicos guardados desde el calendario general (referenciando `academic_event_id` opcional/nullable, evitando duplicados para un mismo usuario).
     b) Eventos personales creados por el estudiante al seleccionar un día (parcial, entrega, defensa, recordatorio), guardando `title`, `description`, `start_date`, `end_date`, `category`/`type` y `color` (el color elegido por el usuario para el calendario).
   - **Estrategia de Carga (Seed JSON):** El calendario académico oficial FIUBA 2026-2027 (sección ESTUDIANTES) se cargará mediante un archivo estático JSON (`academic_events_2026.json`) leído por un script de seed idempotente en el backend.

2. **Contratos de API (Backend):**
   - `GET /academic-events`: obtiene los eventos del calendario académico general (con soporte opcional de filtros por año, mes o categoría).
   - `POST /academic-events`: endpoint para agregar nuevos eventos académicos puntuales (charlas, actividades, etc.) validando `title`, `description`, `start_date`, `end_date` y `category`.
     *Nota de alcance:* Todavía no se decidió desde dónde se utilizará este endpoint (probablemente desde un usuario moderador a futuro). Por ahora NO implementes lógica de roles/moderación ni interfaz en el frontend para este endpoint; solo construye el endpoint en el backend.
   - `GET /agenda`: obtiene todos los eventos de la agenda personal del usuario autenticado (tanto los académicos vinculados como los personales creados con su color).
   - `POST /agenda`: permite al usuario autenticado agregar un evento académico existente a su agenda o crear un nuevo evento personal (parcial, entrega, defensa, recordatorio) indicando título, descripción, fecha(s) y color.
   - `DELETE /agenda/:id`: elimina un evento de la agenda personal del usuario autenticado.

3. **Documentación (`docs/API.md`):**
   - Documentar todos los nuevos endpoints (`GET /academic-events`, `POST /academic-events`, `GET /agenda`, `POST /agenda`, `DELETE /agenda/:id`) en `docs/API.md` respetando el formato del archivo.

4. **Plan de Ejecución Paso a Paso:**
   - Lista ordenada de archivos a crear y modificar en Base de Datos (migraciones y seed JSON), Backend, `docs/API.md` y Frontend (componentes de Agenda, calendario mensual, sidebar derecho de 3 vistas, modal de detalle/creación y redirección en Home).

Comienza ahora ejecutando únicamente la Fase 1 (Exploración del repo) y entrégame el resultado de la Fase 2 (Plan Spec-Kit completo).