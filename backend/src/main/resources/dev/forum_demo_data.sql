-- Datos de demostración de los foros (perfil dev): publicaciones, respuestas y votos sobre materias,
-- cátedras y temas reales, para ilustrar los foros, la búsqueda y el contenido relacionado.
-- Lo ejecuta ForumDemoSeed solo si no existen usuarios 'demo-foros-%'. También se puede correr a mano:
-- borra primero los usuarios 'demo-foros-%' y, en cascada, todo lo que publicaron.
-- Si una cátedra no existe se usa otra de la misma materia; si la materia no tiene cátedras,
-- las consultas se omiten (la base exige cátedra para una consulta) y los materiales quedan generales.

DELETE FROM users WHERE google_id LIKE 'demo-foros-%';

INSERT INTO users (google_id, onboarding_completed) VALUES
  ('demo-foros-sofia', true), ('demo-foros-martin', true), ('demo-foros-lucia', true), ('demo-foros-tomas', true),
  ('demo-foros-valentina', true), ('demo-foros-nicolas', true), ('demo-foros-camila', true), ('demo-foros-julian', true);

INSERT INTO personal_data (user_id, institutional_email, first_name, last_name)
SELECT u.id, x.email, x.first, x.last FROM users u
JOIN (VALUES
  ('demo-foros-sofia', 'sofia.seed@fi.uba.ar', 'Sofía', 'Fernández'),
  ('demo-foros-martin', 'martin.seed@fi.uba.ar', 'Martín', 'López'),
  ('demo-foros-lucia', 'lucia.seed@fi.uba.ar', 'Lucía', 'García'),
  ('demo-foros-tomas', 'tomas.seed@fi.uba.ar', 'Tomás', 'Romero'),
  ('demo-foros-valentina', 'valentina.seed@fi.uba.ar', 'Valentina', 'Sosa'),
  ('demo-foros-nicolas', 'nicolas.seed@fi.uba.ar', 'Nicolás', 'Díaz'),
  ('demo-foros-camila', 'camila.seed@fi.uba.ar', 'Camila', 'Torres'),
  ('demo-foros-julian', 'julian.seed@fi.uba.ar', 'Julián', 'Acosta')
) AS x(gid, email, first, last) ON x.gid = u.google_id
ON CONFLICT (institutional_email) DO NOTHING;

CREATE OR REPLACE FUNCTION pg_temp.uid(name text) RETURNS bigint LANGUAGE sql AS
$$ SELECT id FROM users WHERE google_id = 'demo-foros-' || name $$;

-- Cátedra pedida, o la primera de la materia si no existe.
CREATE OR REPLACE FUNCTION pg_temp.prof(subj text, wanted text) RETURNS bigint LANGUAGE sql AS $$
  SELECT id FROM professorships WHERE subject_code = subj
  ORDER BY (name = wanted) DESC, name LIMIT 1 $$;

-- Publica y devuelve el id; NULL si la materia no existe o si es una consulta sin cátedra posible.
CREATE OR REPLACE FUNCTION pg_temp.post(author text, kind text, subj text, prof text, topic text, title text, body text, mkind text, days int)
RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
  professorship bigint := CASE WHEN prof IS NULL THEN NULL ELSE pg_temp.prof(subj, prof) END;
  topic_id bigint := (SELECT id FROM topics WHERE subject_code = subj ORDER BY (name = topic) DESC, position LIMIT 1);
  new_id bigint;
BEGIN
  IF topic_id IS NULL OR (kind = 'QUESTION' AND professorship IS NULL) THEN
    RETURN NULL;
  END IF;
  INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
  VALUES (pg_temp.uid(author), kind, subj, professorship, topic_id, title, body, mkind, now() - make_interval(days => days))
  RETURNING id INTO new_id;
  RETURN new_id;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.cmt(post bigint, author text, body text, days int) RETURNS bigint LANGUAGE sql AS $$
  INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body,
                     created_at, parent_id, root_id, depth)
  SELECT pg_temp.uid(author), 'COMMENT', p.subject_code, p.professorship_id, p.topic_id, NULL, body,
         now() - make_interval(days => days), post, post, 1
  FROM posts p WHERE p.id = post
  RETURNING id $$;

-- Votos: los primeros `likes` usuarios demo votan LIKE y los siguientes `dislikes` votan DISLIKE.
CREATE OR REPLACE FUNCTION pg_temp.vote_post(post bigint, likes int, dislikes int) RETURNS void LANGUAGE sql AS $$
  INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
  SELECT 'POST_' || upper(p.type), p.id, s.id, CASE WHEN s.rn <= likes THEN 'LIKE' ELSE 'DISLIKE' END, now()
  FROM posts p
  CROSS JOIN LATERAL (SELECT id, row_number() OVER (ORDER BY id) rn FROM users WHERE google_id LIKE 'demo-foros-%') s
  WHERE p.id = post AND post IS NOT NULL AND s.rn <= likes + dislikes $$;

CREATE OR REPLACE FUNCTION pg_temp.vote_cmt(c bigint, likes int, dislikes int) RETURNS void LANGUAGE sql AS $$
  INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
  SELECT 'COMMENT', c, id, CASE WHEN rn <= likes THEN 'LIKE' ELSE 'DISLIKE' END, now()
  FROM (SELECT id, row_number() OVER (ORDER BY id) rn FROM users WHERE google_id LIKE 'demo-foros-%') s
  WHERE c IS NOT NULL AND rn <= likes + dislikes $$;

DO $$
DECLARE
  p bigint; c bigint;
BEGIN
  ---------------------------------------------------------------- TA044 Base de Datos
  -- Consulta principal para ver contenido relacionado (tema SQL, cátedra Merlino).
  p := pg_temp.post('sofia', 'QUESTION', 'TA044', 'Cátedra Merlino', 'SQL', '¿Cuándo usar LEFT JOIN en vez de INNER JOIN?',
       'En el TP tengo que listar todos los alumnos con sus inscripciones, incluso los que no se inscribieron a nada. Con INNER JOIN me desaparecen. ¿Es el caso típico de LEFT JOIN?', NULL, 3);
  c := pg_temp.cmt(p, 'martin', 'Sí: LEFT JOIN conserva todas las filas de la tabla de la izquierda y completa con NULL lo que no matchea. Poné alumnos a la izquierda.', 3); PERFORM pg_temp.vote_cmt(c, 5, 0);
  c := pg_temp.cmt(p, 'lucia', 'Ojo con poner condiciones de la tabla derecha en el WHERE: convierten el LEFT JOIN en INNER. Movelas al ON.', 2); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);

  p := pg_temp.post('tomas', 'QUESTION', 'TA044', 'Cátedra Merlino', 'SQL', 'Diferencia entre WHERE y HAVING',
       '¿Por qué no puedo usar COUNT(*) dentro del WHERE? En el parcial me lo marcaron mal.', NULL, 20);
  c := pg_temp.cmt(p, 'valentina', 'WHERE filtra filas antes de agrupar; HAVING filtra grupos después del GROUP BY. Los agregados solo existen después de agrupar, por eso van en HAVING.', 19); PERFORM pg_temp.vote_cmt(c, 6, 0);
  c := pg_temp.cmt(p, 'nicolas', 'Tip: si podés filtrar en WHERE, hacelo; achica lo que hay que agrupar.', 18); PERFORM pg_temp.vote_cmt(c, 2, 0);
  PERFORM pg_temp.vote_post(p, 5, 0);

  p := pg_temp.post('camila', 'QUESTION', 'TA044', 'Cátedra Merlino', 'SQL', 'Subconsulta correlacionada vs. JOIN',
       'Para "alumnos que aprobaron todas las materias del primer año" el JTP usó NOT EXISTS anidados. ¿Se puede con JOIN?', NULL, 45);
  c := pg_temp.cmt(p, 'martin', 'Es una división relacional. Con doble NOT EXISTS es lo más claro; con GROUP BY + HAVING COUNT también sale.', 44); PERFORM pg_temp.vote_cmt(c, 3, 0);
  PERFORM pg_temp.vote_post(p, 2, 0);

  p := pg_temp.post('julian', 'QUESTION', 'TA044', 'Cátedra Servetto', 'SQL', '¿Cómo funciona COALESCE con varios argumentos?',
       'Lo vi en una resolución de la cátedra para reemplazar NULL después de un LEFT JOIN.', NULL, 10);
  c := pg_temp.cmt(p, 'sofia', 'Devuelve el primer argumento que no sea NULL. Ej.: COALESCE(nota_final, nota_parcial, 0).', 9); PERFORM pg_temp.vote_cmt(c, 3, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);

  -- Mal valorada: no aparece como sugerencia.
  p := pg_temp.post('nicolas', 'QUESTION', 'TA044', 'Cátedra Merlino', 'SQL', 'Pasen las respuestas del parcial de SQL',
       'Alguien que tenga las respuestas del parcial de hoy que las pase.', NULL, 5);
  PERFORM pg_temp.vote_post(p, 0, 5);

  p := pg_temp.post('lucia', 'MATERIAL', 'TA044', 'Cátedra Merlino', 'SQL', 'Resumen de JOINs con diagramas',
       'Resumen con diagramas de Venn y ejemplos de INNER, LEFT, RIGHT y FULL JOIN sobre el modelo del TP.', 'RESUMEN', 15);
  PERFORM pg_temp.vote_post(p, 6, 0);
  p := pg_temp.post('martin', 'MATERIAL', 'TA044', NULL, 'SQL', 'Guía de ejercicios resueltos de SQL',
       'Los 20 ejercicios de la guía de SQL resueltos y comentados, incluyendo división relacional y agregaciones.', 'EJERCICIO_RESUELTO', 30);
  PERFORM pg_temp.vote_post(p, 5, 1);
  p := pg_temp.post('julian', 'MATERIAL', 'TA044', 'Cátedra Servetto', 'SQL', 'Parcial de SQL resuelto 1C 2025',
       'Parcial de SQL del primer cuatrimestre resuelto, con criterios de corrección.', 'EXAMEN_RESUELTO', 60);
  PERFORM pg_temp.vote_post(p, 3, 0);

  p := pg_temp.post('valentina', 'QUESTION', 'TA044', 'Cátedra Román', 'Índices', '¿Los índices aceleran siempre las consultas?',
       'Si agrego un índice a cada columna, ¿todo va a ser más rápido?', NULL, 1);
  c := pg_temp.cmt(p, 'tomas', 'No: aceleran lecturas selectivas pero cada INSERT/UPDATE tiene que mantenerlos. Indexá lo que filtrás o joineás seguido.', 1); PERFORM pg_temp.vote_cmt(c, 4, 0);

  p := pg_temp.post('tomas', 'QUESTION', 'TA044', 'Cátedra Merlino', 'Normalización', '¿Qué diferencia hay entre 3FN y FNBC?',
       'Tengo una tabla que está en 3FN pero el ayudante dice que no está en FNBC.', NULL, 12);
  c := pg_temp.cmt(p, 'lucia', 'FNBC exige que todo determinante sea superclave. 3FN permite excepciones si el atributo determinado es primo.', 11); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('sofia', 'MATERIAL', 'TA044', NULL, 'Normalización', 'Apunte de normalización',
       'Dependencias funcionales, claves candidatas y formas normales con ejemplos.', 'APUNTE', 25);
  PERFORM pg_temp.vote_post(p, 4, 0);

  p := pg_temp.post('nicolas', 'QUESTION', 'TA044', 'Cátedra Cabrera', 'Transacciones', '¿Qué anomalía evita el nivel SERIALIZABLE que no evita REPEATABLE READ?',
       'En la teoría de transacciones no me queda claro el ejemplo de los fantasmas.', NULL, 7);
  c := pg_temp.cmt(p, 'camila', 'Los fantasmas: filas nuevas que aparecen al repetir una consulta con rango. REPEATABLE READ (estándar) los permite; SERIALIZABLE no.', 6); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 2, 0);

  p := pg_temp.post('camila', 'QUESTION', 'TA044', 'Cátedra Merlino', 'General', '¿Cómo conviene estudiar para el final de Base de Datos?',
       'Rindo el final en diciembre. ¿Qué temas toman más? ¿Conviene arrancar por SQL o por normalización?', NULL, 2);
  c := pg_temp.cmt(p, 'valentina', 'SQL y normalización son seguros. Hacé los parciales viejos de los últimos dos años.', 2); PERFORM pg_temp.vote_cmt(c, 5, 0);

  ---------------------------------------------------------------- CB100 Algoritmos y Estructuras de Datos
  p := pg_temp.post('martin', 'QUESTION', 'CB100', 'Cátedra Buchwald', 'Recursión', '¿Cómo encuentro el caso base en una recursión?',
       'Siempre me quedo trabado definiendo cuándo cortar. Ejemplo: sumar los dígitos de un número.', NULL, 4);
  c := pg_temp.cmt(p, 'sofia', 'Preguntate cuál es la instancia más chica que sabés resolver sin recursión: un número de un dígito se devuelve tal cual.', 4); PERFORM pg_temp.vote_cmt(c, 6, 0);
  c := pg_temp.cmt(p, 'tomas', 'Y verificá que cada llamado se acerque al caso base (n // 10 achica el número).', 3); PERFORM pg_temp.vote_cmt(c, 3, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);

  p := pg_temp.post('lucia', 'QUESTION', 'CB100', 'Cátedra Buchwald', 'Recursión', 'Me da RecursionError en Fibonacci',
       'Con n = 2000 explota. ¿Está mal mi función o es un límite de Python?', NULL, 14);
  c := pg_temp.cmt(p, 'julian', 'Es el límite de profundidad de Python (~1000). Para Fibonacci usá memoización o una versión iterativa.', 13); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);

  p := pg_temp.post('nicolas', 'QUESTION', 'CB100', 'Cátedra Schmidt', 'Recursión', 'Torres de Hanoi: no entiendo la cantidad de movimientos',
       '¿Por qué son $2^n - 1$ movimientos?', NULL, 35);
  c := pg_temp.cmt(p, 'camila', 'La recurrencia es $T(n) = 2 \cdot T(n-1) + 1$ con $T(1) = 1$. Si lo desarrollás llegás a $2^n - 1$.', 34); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 2, 0);

  p := pg_temp.post('valentina', 'MATERIAL', 'CB100', NULL, 'Recursión', 'Ejercicios de recursión resueltos paso a paso',
       'Factorial, potencia, palíndromos, búsqueda binaria y Hanoi con trazas de la pila de llamadas.', 'EJERCICIO_RESUELTO', 22);
  PERFORM pg_temp.vote_post(p, 6, 0);
  p := pg_temp.post('tomas', 'MATERIAL', 'CB100', 'Cátedra Buchwald', 'Recursión', 'Resumen: recursión vs. iteración',
       'Cuándo conviene cada una, costo en memoria y ejemplos de conversión.', 'RESUMEN', 40);
  PERFORM pg_temp.vote_post(p, 3, 0);

  p := pg_temp.post('camila', 'QUESTION', 'CB100', 'Cátedra Buchwald', 'Pilas y colas', '¿Pila o cola para validar paréntesis?',
       'Tengo que validar expresiones como "(a[b]{c})". ¿Qué estructura uso?', NULL, 6);
  c := pg_temp.cmt(p, 'martin', 'Pila: apilás cada apertura y al encontrar un cierre desapilás y comparás.', 6); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('julian', 'MATERIAL', 'CB100', NULL, 'Pilas y colas', 'Apunte de pilas, colas y listas enlazadas',
       'Implementaciones en Python con sus primitivas y costos.', 'APUNTE', 28);
  PERFORM pg_temp.vote_post(p, 4, 0);

  p := pg_temp.post('sofia', 'QUESTION', 'CB100', 'Cátedra Juarez', 'Complejidad algorítmica', '¿Por qué la búsqueda binaria es O(log n)?',
       'Entiendo que parte a la mitad, pero no cómo se llega al logaritmo.', NULL, 9);
  c := pg_temp.cmt(p, 'lucia', 'Después de $k$ pasos quedan $\frac{n}{2^k}$ elementos. Termina cuando $\frac{n}{2^k} = 1$, o sea $k = \log_2(n)$.', 9); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);

  p := pg_temp.post('tomas', 'QUESTION', 'CB100', 'Cátedra Mendez', 'Hashing', '¿Qué pasa cuando dos claves caen en la misma posición del hash?',
       'En el TP de hash cerrado no sé cómo manejar las colisiones.', NULL, 16);
  c := pg_temp.cmt(p, 'nicolas', 'En hash cerrado probás la siguiente posición libre (sondeo). Ojo con los borrados: marcalos como BORRADO, no como VACÍO.', 15); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 2, 0);

  ---------------------------------------------------------------- TB023 Organización del Computador
  p := pg_temp.post('tomas', 'QUESTION', 'TB023', 'Cátedra Musso', 'Memoria caché', '¿Cómo calculo la tasa de aciertos de la caché?',
       'Tengo una secuencia de accesos y una caché de correspondencia directa con 4 líneas.', NULL, 8);
  c := pg_temp.cmt(p, 'nicolas', 'Armá una tabla con índice = dirección mod 4 y marcá hit/miss acceso por acceso.', 7); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 2, 0);
  p := pg_temp.post('lucia', 'MATERIAL', 'TB023', NULL, 'Memoria caché', 'Resumen de jerarquía de memoria',
       'Caché, memoria principal y virtual; políticas de reemplazo y escritura.', 'RESUMEN', 18);
  PERFORM pg_temp.vote_post(p, 5, 0);
  p := pg_temp.post('martin', 'QUESTION', 'TB023', 'Cátedra Volpi', 'Pipeline', '¿Qué es un riesgo de datos en el pipeline?',
       'No me queda claro cuándo hace falta forwarding y cuándo un stall.', NULL, 16);
  c := pg_temp.cmt(p, 'valentina', 'Riesgo de datos: una instrucción necesita un resultado que todavía no se escribió. Forwarding lo resuelve casi siempre; un load seguido de uso necesita un stall.', 15); PERFORM pg_temp.vote_cmt(c, 4, 0);
  p := pg_temp.post('sofia', 'QUESTION', 'TB023', 'Cátedra Musso', 'Representación de datos', '¿Cómo represento -5 en complemento a dos con 8 bits?',
       'Me confundo con el paso de invertir y sumar uno.', NULL, 11);
  c := pg_temp.cmt(p, 'julian', '5 = 00000101 → invertís: 11111010 → sumás 1: 11111011. Ese es -5.', 11); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);

  ---------------------------------------------------------------- TB021 Fundamentos de Programación
  p := pg_temp.post('camila', 'QUESTION', 'TB021', 'Cátedra Essaya', 'Diccionarios', '¿Cómo cuento cuántas veces aparece cada palabra?',
       'Tengo un texto largo y necesito la frecuencia de cada palabra.', NULL, 3);
  c := pg_temp.cmt(p, 'martin', 'Recorré las palabras y usá un diccionario: frecuencias[palabra] = frecuencias.get(palabra, 0) + 1.', 3); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('nicolas', 'QUESTION', 'TB021', 'Cátedra Guarna', 'Listas y tuplas', '¿Por qué al modificar una copia de mi lista cambia la original?',
       'Hago copia = lista y después copia.append(1) y la original también cambia.', NULL, 13);
  c := pg_temp.cmt(p, 'lucia', 'copia = lista no copia, crea otro nombre para la misma lista. Usá lista[:] o list(lista).', 12); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('valentina', 'MATERIAL', 'TB021', NULL, 'Archivos', 'Guía de manejo de archivos en Python',
       'Apertura con with, lectura línea a línea, CSV y manejo de errores.', 'APUNTE', 20);
  PERFORM pg_temp.vote_post(p, 4, 0);

  ---------------------------------------------------------------- CB002 Álgebra Lineal
  p := pg_temp.post('julian', 'QUESTION', 'CB002', 'Cátedra Vargas', 'Autovalores y autovectores', '¿Cuándo una matriz es diagonalizable?',
       'Tengo autovalores repetidos y no sé si puedo diagonalizar.', NULL, 6);
  c := pg_temp.cmt(p, 'sofia', 'Es diagonalizable si para cada autovalor la multiplicidad geométrica coincide con la algebraica.', 6); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('tomas', 'MATERIAL', 'CB002', NULL, 'Autovalores y autovectores', 'Ejercicios resueltos de autovalores y diagonalización',
       'Diez ejercicios con el cálculo del polinomio característico y la base de autovectores.', 'EJERCICIO_RESUELTO', 24);
  PERFORM pg_temp.vote_post(p, 5, 0);

  ---------------------------------------------------------------- TA043 Sistemas Operativos
  p := pg_temp.post('lucia', 'QUESTION', 'TA043', 'Cátedra Méndez', 'Sincronización', '¿Cuál es la diferencia entre mutex y semáforo?',
       'En el TP de procesos no sé cuál usar para proteger un contador compartido.', NULL, 5);
  c := pg_temp.cmt(p, 'nicolas', 'Un mutex es para exclusión mutua (lo libera quien lo tomó). Un semáforo cuenta recursos. Para un contador, mutex.', 5); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('camila', 'MATERIAL', 'TA043', NULL, 'Memoria virtual', 'Resumen de paginación y memoria virtual',
       'Tablas de páginas, TLB, fallos de página y algoritmos de reemplazo.', 'RESUMEN', 19);
  PERFORM pg_temp.vote_post(p, 4, 0);

  ---------------------------------------------------------------- TB025 Paradigmas / TA048 Redes / TC017 Gestión
  p := pg_temp.post('martin', 'QUESTION', 'TB025', 'Cátedra Essaya', 'Haskell', '¿Qué significa que Haskell sea perezoso?',
       'Vi que se puede definir una lista infinita y no se cuelga.', NULL, 8);
  c := pg_temp.cmt(p, 'julian', 'Evalúa una expresión recién cuando se necesita su valor. take 5 [1..] solo calcula los 5 primeros.', 8); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('sofia', 'QUESTION', 'TA048', 'Cátedra Álvarez Hamelin', 'TCP', '¿Por qué TCP necesita el three-way handshake?',
       'No entiendo por qué no alcanza con dos mensajes.', NULL, 10);
  c := pg_temp.cmt(p, 'tomas', 'Cada lado tiene que confirmar el número de secuencia inicial del otro: SYN, SYN-ACK y ACK.', 10); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 2, 0);
  p := pg_temp.post('valentina', 'QUESTION', 'TC017', 'Cátedra Fontela', 'Scrum', '¿Quién prioriza el backlog en Scrum?',
       'En el TP grupal no nos ponemos de acuerdo sobre el rol del Product Owner.', NULL, 9);
  c := pg_temp.cmt(p, 'camila', 'El Product Owner ordena el Product Backlog; el equipo decide cuánto toma en cada sprint.', 9); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);

  ---------------------------------------------------------------- CB003 Probabilidad y Estadística
  p := pg_temp.post('valentina', 'QUESTION', 'CB003', 'Cátedra Sosa', 'Distribuciones', '¿Cuándo uso Binomial y cuándo Poisson?',
       'En los ejercicios de llegadas de clientes a veces usan una y a veces la otra.', NULL, 4);
  c := pg_temp.cmt(p, 'tomas', 'Binomial: cantidad de éxitos en $n$ ensayos independientes. Poisson: cantidad de eventos en un intervalo de tiempo o espacio, con tasa conocida.', 4); PERFORM pg_temp.vote_cmt(c, 6, 0);
  c := pg_temp.cmt(p, 'lucia', 'Y si $n$ es grande y $p$ chico, la Binomial se aproxima con una Poisson de $\lambda = n \cdot p$.', 3); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('julian', 'QUESTION', 'CB003', 'Cátedra Bello', 'Tests de hipótesis', '¿Qué significa un p-valor de 0,03?',
       'No sé si rechazar la hipótesis nula con un nivel de significación del 5%.', NULL, 12);
  c := pg_temp.cmt(p, 'sofia', 'Es la probabilidad, bajo $H_0$, de observar algo tan extremo como tu muestra. Como $0.03 < 0.05$, rechazás $H_0$ al $5\%$.', 11); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('camila', 'QUESTION', 'CB003', 'Cátedra Sosa', 'Teoremas límite', '¿Para qué sirve el Teorema Central del Límite en los ejercicios?',
       'Me piden la probabilidad de que el promedio de 50 mediciones supere un valor.', NULL, 18);
  c := pg_temp.cmt(p, 'martin', 'El promedio de muchas variables independientes es aproximadamente normal: lo estandarizás con media $\mu$ y desvío $\frac{\sigma}{\sqrt{n}}$.', 17); PERFORM pg_temp.vote_cmt(c, 4, 0);
  p := pg_temp.post('nicolas', 'MATERIAL', 'CB003', NULL, 'Distribuciones', 'Tabla resumen de distribuciones discretas y continuas',
       'Esperanza, varianza y función de densidad de Bernoulli, Binomial, Poisson, Exponencial y Normal.', 'RESUMEN', 25);
  PERFORM pg_temp.vote_post(p, 7, 0);
  p := pg_temp.post('lucia', 'MATERIAL', 'CB003', 'Cátedra Sosa', 'Tests de hipótesis', 'Parcial resuelto de intervalos y tests',
       'Segundo parcial con intervalos de confianza y tests para la media y la proporción.', 'EXAMEN_RESUELTO', 40);
  PERFORM pg_temp.vote_post(p, 4, 0);

  ---------------------------------------------------------------- CB001 Análisis Matemático II
  p := pg_temp.post('sofia', 'QUESTION', 'CB001', 'Cátedra Zitto', 'Extremos', '¿Cómo clasifico un punto crítico con el hessiano?',
       'Encontré los puntos críticos pero no sé decidir si son máximos, mínimos o puntos silla.', NULL, 6);
  c := pg_temp.cmt(p, 'julian', 'Con el determinante del hessiano: si es positivo y $f_{xx} > 0$ es mínimo, si $f_{xx} < 0$ es máximo; si es negativo, punto silla.', 6); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('tomas', 'QUESTION', 'CB001', 'Cátedra Lopez', 'Integrales dobles y triples', '¿Cuándo conviene pasar a coordenadas polares?',
       'La región es un círculo y la integral en cartesianas me queda horrible.', NULL, 15);
  c := pg_temp.cmt(p, 'camila', 'Cuando la región o el integrando tienen simetría circular. No te olvides del jacobiano $r$.', 14); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('martin', 'MATERIAL', 'CB001', NULL, 'Integrales dobles y triples', 'Guía resuelta de integrales múltiples',
       'Cambios de variable a polares, cilíndricas y esféricas con dibujos de las regiones.', 'EJERCICIO_RESUELTO', 30);
  PERFORM pg_temp.vote_post(p, 6, 0);

  ---------------------------------------------------------------- TA047 Ciencia de Datos
  p := pg_temp.post('camila', 'QUESTION', 'TA047', 'Cátedra Martinelli', 'Preprocesamiento', '¿Cómo trato los valores faltantes del dataset?',
       'Tengo un 20% de nulos en una columna de edad.', NULL, 5);
  c := pg_temp.cmt(p, 'valentina', 'Depende del motivo de los faltantes. Para empezar, imputá con la mediana y agregá una columna indicadora de que faltaba.', 5); PERFORM pg_temp.vote_cmt(c, 4, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('julian', 'QUESTION', 'TA047', 'Cátedra Rodriguez', 'Evaluación de modelos', '¿Por qué mi accuracy es 95% pero el modelo no sirve?',
       'Tengo un dataset muy desbalanceado: 95% de una clase.', NULL, 9);
  c := pg_temp.cmt(p, 'tomas', 'Prediciendo siempre la clase mayoritaria ya tenés 95%. Mirá precision, recall y F1 de la clase minoritaria.', 9); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 5, 0);
  p := pg_temp.post('sofia', 'MATERIAL', 'TA047', NULL, 'Análisis exploratorio', 'Notebook de análisis exploratorio con pandas',
       'Notebook comentado con describe, histogramas, correlaciones y detección de outliers.', 'APUNTE', 21);
  PERFORM pg_temp.vote_post(p, 5, 0);

  ---------------------------------------------------------------- TA046 / TA049 Ingeniería de Software
  p := pg_temp.post('lucia', 'QUESTION', 'TA046', 'Cátedra Villagra', 'Historias de usuario', '¿Cómo escribo buenos criterios de aceptación?',
       'Mis historias tienen criterios muy vagos tipo "que funcione bien".', NULL, 3);
  c := pg_temp.cmt(p, 'nicolas', 'Que sean verificables: "Dado / cuando / entonces". Cada criterio tiene que poder convertirse en una prueba.', 3); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('valentina', 'MATERIAL', 'TA046', NULL, 'Historias de usuario', 'Plantilla de historias de usuario con criterios de aceptación',
       'Formato "Como / quiero / para" con ejemplos de criterios de aceptación bien escritos.', 'OTRO', 12);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('martin', 'QUESTION', 'TA049', 'Cátedra Paez', 'Patrones de diseño', '¿Strategy o State?',
       'Los diagramas de clases me parecen iguales.', NULL, 8);
  c := pg_temp.cmt(p, 'sofia', 'La estructura es parecida; cambia la intención. En Strategy el cliente elige el algoritmo; en State el objeto cambia de comportamiento solo según su estado.', 8); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);

  ---------------------------------------------------------------- TB024 Teoría de Algoritmos
  p := pg_temp.post('nicolas', 'QUESTION', 'TB024', 'Cátedra Buchwald', 'Programación dinámica', '¿Cómo identifico la ecuación de recurrencia en programación dinámica?',
       'En el problema de la mochila no sé cómo plantear el subproblema.', NULL, 4);
  c := pg_temp.cmt(p, 'julian', 'Definí OPT(i, w) = mejor valor usando los primeros i objetos con capacidad w. Para cada objeto: lo usás o no, y te quedás con el máximo.', 4); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('camila', 'QUESTION', 'TB024', 'Cátedra Podberezski', 'Algoritmos greedy', '¿Cómo demuestro que un algoritmo greedy es óptimo?',
       'Me piden justificar la elección greedy en el TP.', NULL, 14);
  c := pg_temp.cmt(p, 'lucia', 'Con un argumento de intercambio: tomás una solución óptima y mostrás que podés cambiarla por la elección greedy sin empeorarla.', 13); PERFORM pg_temp.vote_cmt(c, 5, 0);
  p := pg_temp.post('tomas', 'MATERIAL', 'TB024', NULL, 'Reducciones y NP-completitud', 'Resumen de reducciones polinomiales',
       'Problemas NP-completos clásicos y cómo se reducen entre sí, con ejemplos de parcial.', 'RESUMEN', 33);
  PERFORM pg_temp.vote_post(p, 5, 0);

  ---------------------------------------------------------------- TB026 Programación Concurrente / TA050 Sistemas Distribuidos I
  p := pg_temp.post('sofia', 'QUESTION', 'TB026', 'Cátedra Deymonnaz', 'Semáforos', '¿Cómo evito un deadlock con dos semáforos?',
       'Dos hilos toman los semáforos en distinto orden y se traban.', NULL, 7);
  c := pg_temp.cmt(p, 'martin', 'Definí un orden global y que todos los hilos tomen los recursos en ese mismo orden.', 7); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('valentina', 'MATERIAL', 'TB026', NULL, 'Actores', 'Ejemplos del modelo de actores en Rust',
       'Ejemplos con Actix comentados: mensajes, direcciones y supervisión.', 'APUNTE', 19);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('julian', 'QUESTION', 'TA050', 'Cátedra Roca', 'Colas de mensajes', '¿Cómo garantizo que un mensaje se procese una sola vez?',
       'Con RabbitMQ a veces me llega dos veces el mismo mensaje.', NULL, 10);
  c := pg_temp.cmt(p, 'nicolas', 'En general la entrega es "al menos una vez". Hacé que el procesamiento sea idempotente, por ejemplo guardando los ids ya procesados.', 10); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);

  ---------------------------------------------------------------- TB022 / TA045 / TA061
  p := pg_temp.post('tomas', 'QUESTION', 'TB022', 'Cátedra Camejo', 'Herencia y polimorfismo', '¿Cuándo usar herencia y cuándo composición?',
       'En el TP heredé de una clase solo para reutilizar un método y me lo marcaron.', NULL, 5);
  c := pg_temp.cmt(p, 'camila', 'Heredá solo si se cumple "es un". Si solo querés reutilizar comportamiento, componé: un objeto que tenga al otro.', 5); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 3, 0);
  p := pg_temp.post('lucia', 'QUESTION', 'TA045', 'Cátedra Veiga', 'Ownership y borrowing', 'Error "borrowed value does not live long enough"',
       'Devuelvo una referencia a un String creado dentro de la función.', NULL, 3);
  c := pg_temp.cmt(p, 'martin', 'El String se libera al terminar la función, así que la referencia quedaría colgando. Devolvé el String (ownership) en lugar de &str.', 3); PERFORM pg_temp.vote_cmt(c, 6, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('nicolas', 'MATERIAL', 'TA045', NULL, 'Ownership y borrowing', 'Resumen de ownership, borrowing y lifetimes',
       'Reglas del borrow checker con ejemplos de errores comunes y cómo resolverlos.', 'RESUMEN', 17);
  PERFORM pg_temp.vote_post(p, 6, 0);
  p := pg_temp.post('sofia', 'QUESTION', 'TA061', 'Cátedra Merlino', 'Evaluación de modelos', '¿Cómo detecto overfitting?',
       'Mi modelo tiene 99% en entrenamiento y 70% en validación.', NULL, 6);
  c := pg_temp.cmt(p, 'valentina', 'Esa brecha es overfitting. Probá regularización, menos complejidad o más datos, y usá validación cruzada.', 6); PERFORM pg_temp.vote_cmt(c, 5, 0);
  PERFORM pg_temp.vote_post(p, 4, 0);
  p := pg_temp.post('camila', 'MATERIAL', 'TA061', NULL, 'Árboles de decisión', 'Apunte de árboles de decisión y random forest',
       'Ganancia de información, poda e ideas de bagging, con ejemplos en scikit-learn.', 'APUNTE', 23);
  PERFORM pg_temp.vote_post(p, 5, 0);

  ---------------------------------------------------------------- CBC (sin cátedras: solo materiales generales)
  p := pg_temp.post('nicolas', 'MATERIAL', '62', NULL, 'Sistemas de ecuaciones lineales', 'Resumen de sistemas de ecuaciones y Gauss',
       'Método de Gauss, clasificación de sistemas y ejercicios de parcial.', 'RESUMEN', 30);
  PERFORM pg_temp.vote_post(p, 5, 0);
  p := pg_temp.post('lucia', 'MATERIAL', '66', NULL, 'Derivadas', 'Tabla de derivadas y reglas de derivación',
       'Derivadas inmediatas, regla de la cadena y ejemplos resueltos.', 'APUNTE', 26);
  PERFORM pg_temp.vote_post(p, 6, 0);
  p := pg_temp.post('martin', 'MATERIAL', '90', NULL, 'Ciclos', 'Ejercicios de while y for resueltos',
       'Ejercicios típicos de primer parcial con ciclos y acumuladores.', 'EJERCICIO_RESUELTO', 15);
  PERFORM pg_temp.vote_post(p, 3, 0);
END $$;

DROP FUNCTION pg_temp.vote_cmt(bigint, int, int);
DROP FUNCTION pg_temp.vote_post(bigint, int, int);
DROP FUNCTION pg_temp.cmt(bigint, text, text, int);
DROP FUNCTION pg_temp.post(text, text, text, text, text, text, text, text, int);
DROP FUNCTION pg_temp.prof(text, text);
DROP FUNCTION pg_temp.uid(text);
