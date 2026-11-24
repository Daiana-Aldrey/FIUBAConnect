-- ============================================================================
-- V42__seed_more_life.sql
-- Más vida para la demo: conversaciones anidadas en publicaciones que todavía
-- no tenían respuestas, 8 reseñas nuevas y 5 grupos de trabajo adicionales.
-- Idempotente: marcador invisible en activity_log.metadata (demo_seed='v38').
-- ============================================================================

CREATE OR REPLACE FUNCTION pg_temp.v38_reply(
    p_root bigint, p_parent bigint, p_depth integer, p_author text, p_body text,
    p_days numeric, p_likes integer, p_dislikes integer
) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
    v_author bigint;
    v_parent_author bigint;
    v_subject text;
    v_title text;
    v_created timestamptz := now() - (p_days || ' days')::interval;
BEGIN
    IF p_root IS NULL OR p_parent IS NULL THEN
        RETURN NULL;
    END IF;
    SELECT id INTO v_author FROM users
     WHERE google_id = p_author OR google_id = 'demo-final-' || p_author
     ORDER BY CASE WHEN google_id = p_author THEN 0 ELSE 1 END LIMIT 1;
    IF v_author IS NULL THEN
        RETURN NULL;
    END IF;
    SELECT author_id INTO v_parent_author FROM posts WHERE id = p_parent;
    SELECT subject_code INTO v_subject FROM posts WHERE id = p_root;
    SELECT title INTO v_title FROM posts WHERE id = p_root;

    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body,
                       created_at, parent_id, root_id, depth, accepted, descendants_count)
    SELECT v_author, 'COMMENT', p.subject_code, p.professorship_id, p.topic_id, NULL, p_body,
           v_created, p_parent, p_root, p_depth, false, 0
      FROM posts p WHERE p.id = p_root
    RETURNING id INTO v_id;

    INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
    SELECT 'COMMENT', v_id, u.id, 'LIKE'
      FROM users u
     WHERE u.id <> v_author
       AND (u.google_id LIKE 'seed-u%' OR u.google_id LIKE 'seed-voter-%' OR u.google_id LIKE 'demo-final-%')
     ORDER BY u.id LIMIT p_likes
    ON CONFLICT DO NOTHING;
    INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
    SELECT 'COMMENT', v_id, u.id, 'DISLIKE'
      FROM users u
     WHERE u.id <> v_author
       AND (u.google_id LIKE 'seed-u%' OR u.google_id LIKE 'seed-voter-%' OR u.google_id LIKE 'demo-final-%')
     ORDER BY u.id OFFSET p_likes LIMIT p_dislikes
    ON CONFLICT DO NOTHING;

    WITH RECURSIVE ancestors AS (
        SELECT id, parent_id FROM posts WHERE id = p_parent
        UNION ALL
        SELECT p.id, p.parent_id FROM posts p JOIN ancestors a ON p.id = a.parent_id
    )
    UPDATE posts SET descendants_count = descendants_count + 1 WHERE id IN (SELECT id FROM ancestors);

    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
    VALUES (v_author, 'COMMENT_CREATED', 'COMMENT', v_id, v_subject,
            jsonb_build_object('target_title', v_title, 'post_id', p_root, 'post_title', v_title,
                               'parent_id', p_parent, 'quote_preview', left(p_body, 200), 'demo_seed', 'v38'),
            v_created);

    IF v_parent_author IS NOT NULL AND v_parent_author <> v_author THEN
        INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at,
                                   title, message, link_url, reference_id)
        VALUES (v_parent_author, 'CONTENT_COMMENTED', v_author, p_root, v_id, v_created,
                CASE WHEN p_depth = 1 THEN 'Nuevo comentario en tu publicación'
                     ELSE 'Nueva respuesta a tu comentario' END,
                left(p_body, 220), '/foros/p/' || v_id, 'demo_v38_' || v_id);
    END IF;
    RETURN v_id;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.v38_review(
    p_section bigint, p_author text, p_rating integer, p_explanations integer,
    p_workload integer, p_material integer, p_organization integer,
    p_comment text, p_days numeric, p_likes integer
) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
    v_author bigint;
    v_subject text;
    v_created timestamptz := now() - (p_days || ' days')::interval;
BEGIN
    IF p_section IS NULL THEN RETURN NULL; END IF;
    SELECT id INTO v_author FROM users
     WHERE google_id = p_author OR google_id = 'demo-final-' || p_author
     ORDER BY CASE WHEN google_id = p_author THEN 0 ELSE 1 END LIMIT 1;
    IF v_author IS NULL THEN RETURN NULL; END IF;
    SELECT a.code INTO v_subject FROM course_sections cs
    JOIN academic_subjects a ON a.id = cs.subject_id WHERE cs.id = p_section;

    INSERT INTO section_reviews (section_id, author_id, rating, explanations, workload,
                                 material, organization, comment, created_at)
    VALUES (p_section, v_author, p_rating, p_explanations, p_workload, p_material, p_organization, p_comment, v_created)
    ON CONFLICT (section_id, author_id) DO NOTHING
    RETURNING id INTO v_id;

    IF v_id IS NOT NULL THEN
        INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
        SELECT 'SECTION_REVIEW', v_id, u.id, 'LIKE'
          FROM users u
         WHERE u.id <> v_author
           AND (u.google_id LIKE 'seed-u%' OR u.google_id LIKE 'seed-voter-%' OR u.google_id LIKE 'demo-final-%')
         ORDER BY u.id LIMIT p_likes
        ON CONFLICT DO NOTHING;
        INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
        VALUES (v_author, 'REVIEW_PUBLISHED', 'SECTION_REVIEW', v_id, v_subject,
                jsonb_build_object('target_title', 'Reseña de comisión', 'demo_seed', 'v38'), v_created);
    END IF;
    RETURN v_id;
END $$;

DO $$
DECLARE
    v_p28 bigint; v_p32 bigint; v_p37 bigint; v_p40 bigint; v_p42 bigint;
    v_p54 bigint; v_p55 bigint; v_p59 bigint; v_p65 bigint; v_p68 bigint;
    v_p72 bigint; v_p79 bigint; v_p88 bigint; v_p95 bigint; v_p97 bigint;
    v_p103 bigint; v_p107 bigint;
    v_a bigint;
    v_s1 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id=cs.subject_id WHERE a.code='CB001' AND cs.course_code='01A' LIMIT 1);
    v_s2 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id=cs.subject_id WHERE a.code='CB003' AND cs.course_code='02' LIMIT 1);
    v_s3 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id=cs.subject_id WHERE a.code='CB024' AND cs.course_code='01' LIMIT 1);
    v_s4 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id=cs.subject_id WHERE a.code='CB051' AND cs.course_code='01' LIMIT 1);
    v_s5 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id=cs.subject_id WHERE a.code='CB005' AND cs.course_code='02' LIMIT 1);
    v_s6 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id=cs.subject_id WHERE a.code='CB051' AND cs.course_code='02' LIMIT 1);
    v_g1 bigint; v_g2 bigint;
BEGIN
    IF EXISTS (SELECT 1 FROM activity_log WHERE metadata->>'demo_seed' = 'v38') THEN
        RETURN;
    END IF;

    SELECT id INTO v_p28  FROM posts WHERE title = 'Finales y coloquios resueltos de Catedra Perez + Resumen de Propiedades de Esperanza y Varianza' LIMIT 1;
    SELECT id INTO v_p32  FROM posts WHERE title = 'Guia de SQL + Algebra Relacional resuelta en Docker Postgres con dataset de prueba' LIMIT 1;
    SELECT id INTO v_p37  FROM posts WHERE title = 'cuando una EDO es stiff (rigida) por que conviene Euler implicito en vez de Runge-Kutta de orden 4?' LIMIT 1;
    SELECT id INTO v_p40  FROM posts WHERE title = 'Ejercicios resueltos de Memoria Cache (correspondencia directa, asociativa por conjuntos, Write-Back vs Write-Through)' LIMIT 1;
    SELECT id INTO v_p42  FROM posts WHERE title = 'al armar subredes con VLSM conviene ordenar las subredes de mayor a menor cantidad de hosts siempre?' LIMIT 1;
    SELECT id INTO v_p54  FROM posts WHERE title = 'Resumen de JOINs con diagramas' LIMIT 1;
    SELECT id INTO v_p55  FROM posts WHERE title = 'Guía de ejercicios resueltos de SQL' LIMIT 1;
    SELECT id INTO v_p59  FROM posts WHERE title = 'Apunte de normalización' LIMIT 1;
    SELECT id INTO v_p65  FROM posts WHERE title = 'Ejercicios de recursión resueltos paso a paso' LIMIT 1;
    SELECT id INTO v_p68  FROM posts WHERE title = 'Apunte de pilas, colas y listas enlazadas' LIMIT 1;
    SELECT id INTO v_p72  FROM posts WHERE title = 'Resumen de jerarquía de memoria' LIMIT 1;
    SELECT id INTO v_p79  FROM posts WHERE title = 'Ejercicios resueltos de autovalores y diagonalización' LIMIT 1;
    SELECT id INTO v_p88  FROM posts WHERE title = 'Tabla resumen de distribuciones discretas y continuas' LIMIT 1;
    SELECT id INTO v_p95  FROM posts WHERE title = 'Notebook de análisis exploratorio con pandas' LIMIT 1;
    SELECT id INTO v_p97  FROM posts WHERE title = 'Plantilla de historias de usuario con criterios de aceptación' LIMIT 1;
    SELECT id INTO v_p103 FROM posts WHERE title = 'Ejemplos del modelo de actores en Rust' LIMIT 1;
    SELECT id INTO v_p107 FROM posts WHERE title = 'Resumen de ownership, borrowing y lifetimes' LIMIT 1;

    -- Conversaciones nuevas
    v_a := pg_temp.v38_reply(v_p28, v_p28, 1, 'seed-u2-vcorrea',
        'El resumen de esperanza y varianza está impecable. Les paso el truco para los coloquios: si te piden E[Y^2] no lo confundan con (E[Y])^2, siempre sale en la primera pregunta.', 8, 16, 0);
    PERFORM pg_temp.v38_reply(v_p28, v_a, 2, 'melina',
        '¿Y en los ejercicios donde piden la varianza de una suma de Variables independientes, se puede usar directamente la suma de varianzas?', 7.5, 6, 0);
    PERFORM pg_temp.v38_reply(v_p28, v_a, 2, 'seed-u2-vcorrea',
        'Sí si son independientes. Si no lo son, aparece el término 2*Cov(X,Y) y ahí es donde la mayoría se equivoca.', 7.2, 13, 0);

    v_a := pg_temp.v38_reply(v_p32, v_p32, 1, 'seed-u11-nzulaica',
        'Para levantar el container con el dataset: docker compose up -d y después psql -h localhost -p 5433 -U demo. El script carga 500 filas de prueba.', 4.4, 12, 0);
    PERFORM pg_temp.v38_reply(v_p32, v_a, 2, 'valentina',
        'Me sirvió un montón para practicar las consultas de álgebra relacional. ¿Incluye ejemplos de división con doble NOT EXISTS?', 4.1, 5, 0);
    PERFORM pg_temp.v38_reply(v_p32, v_a, 2, 'seed-u11-nzulaica',
        'Sí, está en el archivo 06_division.sql con tres ejemplos y sus versiones con GROUP BY + HAVING.', 3.8, 10, 0);

    v_a := pg_temp.v38_reply(v_p37, v_p37, 1, 'seed-u6-sklinger',
        'La idea es que RK4 paga 4 evaluaciones por paso con un h chico, mientras que Euler implícito es A-estable y te deja dar pasos grandes aunque haya modos muy rápidos. Para stiff conviene el implícito.', 2.7, 18, 0);
    PERFORM pg_temp.v38_reply(v_p37, v_a, 2, 'matias',
        '¿Y el costo de resolver el sistema lineal en cada paso no termina compensando?', 2.4, 7, 0);
    PERFORM pg_temp.v38_reply(v_p37, v_a, 2, 'seed-u6-sklinger',
        'Si la matriz es constante podés factorizar una vez y reutilizar la LU. Ahí el implícito gana por goleada.', 2.1, 15, 0);

    v_a := pg_temp.v38_reply(v_p40, v_p40, 1, 'seed-u17-rberruezo',
        'El cuadro comparando write-back vs write-through me ahorró el ejercicio del parcial. En write-back hay que escribir a memoria recién cuando se expulsa la línea.', 3.2, 14, 0);
    PERFORM pg_temp.v38_reply(v_p40, v_a, 2, 'raul',
        '¿Y con correspondencia totalmente asociativa cómo se calcula el conjunto si no hay índice?', 2.9, 5, 0);
    PERFORM pg_temp.v38_reply(v_p40, v_a, 2, 'seed-u17-rberruezo',
        'No hay índice: se compara la etiqueta contra todas las líneas en paralelo. Por eso es más caro el hardware pero tiene menos conflictos.', 2.6, 11, 0);

    v_a := pg_temp.v38_reply(v_p42, v_p42, 1, 'seed-u11-nzulaica',
        'Sí, ordenar de mayor a menor cantidad de hosts es la forma estándar: evita fragmentación y facilita agregar bloques contiguos. Después asignás las subredes desde la más grande.', 2.5, 13, 0);
    PERFORM pg_temp.v38_reply(v_p42, v_a, 2, 'lucas',
        '¿Y si una subred pide 130 hosts? ¿192.168.1.0/25 y la otra /26?', 2.2, 6, 0);
    PERFORM pg_temp.v38_reply(v_p42, v_a, 2, 'seed-u11-nzulaica',
        'Exacto, /25 para 126 hosts útiles y /26 para 62. Siempre recordá descontar red y broadcast.', 2, 12, 0);

    v_a := pg_temp.v38_reply(v_p54, v_p54, 1, 'martin',
        'Los diagramas de Venn son mentirosos con NULL: un FULL JOIN no es la unión de conjuntos porque las filas no coincidentes tienen NULL del otro lado. Pero para visualizar sirven igual.', 1.8, 11, 0);
    PERFORM pg_temp.v38_reply(v_p54, v_a, 2, 'diana',
        'Justo por eso me confundí en el parcial con el FULL OUTER. Gracias por el aviso.', 1.5, 5, 0);

    v_a := pg_temp.v38_reply(v_p55, v_p55, 1, 'florencia',
        'Les paso la hoja de cálculo donde armé los ejercicios del 1 al 10 con la solución comentada. Está en el drive que compartí en el foro de Base de Datos.', 3.4, 9, 0);
    PERFORM pg_temp.v38_reply(v_p55, v_a, 2, 'geronimo',
        '¿El ejercicio 7 usa GROUP BY con HAVING o lo resolvés con subconsulta?', 3.1, 4, 0);
    PERFORM pg_temp.v38_reply(v_p55, v_a, 2, 'florencia',
        'Con HAVING, y abajo dejé la versión equivalente con subconsulta para que comparemos las dos.', 2.8, 8, 0);

    v_a := pg_temp.v38_reply(v_p59, v_p59, 1, 'seed-u14-surbano',
        'El esquema de formas normales es claro. Agregaría un recordatorio: 3FN permite excepciones cuando el atributo determinado es primo; FNBC no.', 2.9, 12, 0);
    PERFORM pg_temp.v38_reply(v_p59, v_a, 2, 'nicolas',
        'O sea que si tengo una dependencia no superclave pero el determinado es parte de la clave, en 3FN está bien y en FNBC no.', 2.6, 7, 0);

    v_a := pg_temp.v38_reply(v_p65, v_p65, 1, 'seed-u2-vcorrea',
        'El truco que más ayuda: dibujar el árbol de llamadas antes de escribir la función. Si cada llamada achica el problema, el caso base aparece solo.', 2.4, 15, 0);
    PERFORM pg_temp.v38_reply(v_p65, v_a, 2, 'lucas',
        '¿Y para el ejercicio de la torre de Hanoi? Me cuesta ver el subproblema.', 2.1, 6, 0);
    PERFORM pg_temp.v38_reply(v_p65, v_a, 2, 'seed-u2-vcorrea',
        'Mové n-1 discos al auxiliar, mové el disco grande al destino, mové los n-1 del auxiliar al destino. La recurrencia sale sola: T(n)=2T(n-1)+1.', 1.8, 13, 0);

    v_a := pg_temp.v38_reply(v_p68, v_p68, 1, 'seed-u11-nzulaica',
        'La tabla de complejidades es oro. Recordatorio: push/pop en lista enlazada es O(1) si mantenés el puntero al tope, pero pop en cola con lista simple es O(n) si no guardás el frente.', 2.2, 12, 0);
    PERFORM pg_temp.v38_reply(v_p68, v_a, 2, 'celeste',
        '¿Y con lista doblemente enlazada? ¿Ahí sí se puede O(1) en ambos extremos?', 1.9, 5, 0);

    v_a := pg_temp.v38_reply(v_p72, v_p72, 1, 'seed-u17-rberruezo',
        'Falta una nota sobre el costo de un fallo de página: no es solo el acceso a disco, está el tiempo de swaps y la recarga de la TLB.', 4.1, 10, 0);
    PERFORM pg_temp.v38_reply(v_p72, v_a, 2, 'raul',
        '¿Y si el reemplazo es FIFO puede aparecer la anomalía de Belady, no?', 3.8, 6, 0);

    v_a := pg_temp.v38_reply(v_p79, v_p79, 1, 'seed-u7-fbarreneche',
        'En el ejercicio 4 les conviene ordenar autovalores por valor absoluto antes de armar la matriz S, sino se les mezclan los signos al calcular V.', 3.6, 11, 0);
    PERFORM pg_temp.v38_reply(v_p79, v_a, 2, 'julia',
        'Confirmo, a mí me pasó y por eso me daba una S con valores negativos. Gracias!', 3.3, 5, 0);

    v_a := pg_temp.v38_reply(v_p88, v_p88, 1, 'seed-u2-vcorrea',
        'La tabla mezcla Bernoulli y Binomial: Bernoulli es Binomial con n=1. Si lo ponés así se te simplifica media tabla.', 5.2, 14, 0);
    PERFORM pg_temp.v38_reply(v_p88, v_a, 2, 'sofia',
        '¿Y la Poisson como límite de Binomial con n grande y p chico? Está en la hoja?', 4.9, 6, 0);

    v_a := pg_temp.v38_reply(v_p95, v_p95, 1, 'valentina',
        'El notebook tiene una celda con value_counts(normalize=True) que sirve para ver rápido si una clase está desbalanceada. Muy útil antes de pensar en accuracy.', 4.4, 12, 0);
    PERFORM pg_temp.v38_reply(v_p95, v_a, 2, 'diana',
        '¿Incluye ejemplo de boxplot por categoría? Estoy comparando edades entre comisiones.', 4.1, 5, 0);
    PERFORM pg_temp.v38_reply(v_p95, v_a, 2, 'valentina',
        'Sí, está en la sección 3 con seaborn y una versión en matplotlib por si no querés instalarlo.', 3.8, 9, 0);

    v_a := pg_temp.v38_reply(v_p97, v_p97, 1, 'florencia',
        'El formato Dado/Cuando/Entonces es el que mejor les va en las correcciones. Escriban el criterio como una frase verificable, no como un adjetivo.', 2.8, 13, 0);
    PERFORM pg_temp.v38_reply(v_p97, v_a, 2, 'bruno',
        '¿Y si el criterio depende de un dato que todavía no existe en el sprint?', 2.5, 5, 0);
    PERFORM pg_temp.v38_reply(v_p97, v_a, 2, 'florencia',
        'Lo dejás para la historia siguiente. Un criterio que no se puede demostrar en la review es carry-over, no Done.', 2.2, 10, 0);

    v_a := pg_temp.v38_reply(v_p103, v_p103, 1, 'seed-u11-nzulaica',
        'En el ejemplo del supervisor, fíjense que el actor hijo no comparte memoria: si necesitan estado, pasen mensajes con el estado explícito.', 3.2, 11, 0);
    PERFORM pg_temp.v38_reply(v_p103, v_a, 2, 'emanuel',
        '¿Y para probar los actores sin levantar todo el sistema?', 2.9, 5, 0);

    v_a := pg_temp.v38_reply(v_p107, v_p107, 1, 'seed-u14-surbano',
        'La regla que me destrabó: un &str no puede vivir más que el String dueño. Si la función crea el String adentro, devolvé el String por ownership.', 2.6, 14, 0);
    PERFORM pg_temp.v38_reply(v_p107, v_a, 2, 'raul',
        '¿Y si quiero devolver una rebanada del vector que recibí por parámetro?', 2.3, 6, 0);
    PERFORM pg_temp.v38_reply(v_p107, v_a, 2, 'seed-u14-surbano',
        'Ahí sí podés: agregá un parámetro de lifetime explícito para decir que la rebanada vive lo que vive el vector.', 2, 12, 0);

    -- Reseñas nuevas (8 en 4 comisiones, evitando las que ya existen)
    PERFORM pg_temp.v38_review(v_s1, 'sofia', 4, 4, 3, 4, 4,
        'AN2 en 01A es intensa pero muy ordenada: cada semana tenés guía, práctica y parcialito. Los ayudantes son claros y suben resoluciones antes del examen. La carga es alta, no lo niego.', 9, 13);
    PERFORM pg_temp.v38_review(v_s1, 'leandro', 5, 5, 4, 5, 5,
        'De lo mejor que cursé en la facu. La forma de encarar integrales de línea con el teorema de Green quedó clarísima y el final fue muy parecido a los parciales. Recomiendo ir a todas las consultas.', 6, 11);
    PERFORM pg_temp.v38_review(v_s2, 'melina', 4, 5, 4, 4, 3,
        'Probabilidad 02 tiene una Didáctica excelente, sobre todo en cadenas de Markov. Le bajo organización porque el cronograma de parciales se comunicó tarde.', 7, 9);
    PERFORM pg_temp.v38_review(v_s2, 'raul', 4, 4, 4, 5, 4,
        'Los ejercicios resueltos que pasan son muy buenos y el uso de la calculadora en el parcial ayuda un montón. Carga media, se puede cursar con otras materias.', 4, 7);
    PERFORM pg_temp.v38_review(v_s3, 'lucia', 5, 4, 3, 5, 4,
        'Física para Informática 01: los laboratorios de circuitos son la mejor parte, se entiende de verdad lo que pasa. Ojo con la carga, es de las materias más pesadas del cuatri.', 8, 12);
    PERFORM pg_temp.v38_review(v_s3, 'ivan', 3, 3, 5, 4, 3,
        'El contenido está bien pero la cursada se hizo larga: demasiados parcialitos y la consigna de los informes no era muy clara. Igual aprendí un montón con el TP de Maxwell.', 5, 6);
    PERFORM pg_temp.v38_review(v_s4, 'florencia', 5, 5, 4, 5, 5,
        'Modelación Numérica 01 es difícil pero re gratificante. Aprender a elegir el esquema numérico correcto según el problema te cambia la forma de plantear todo. Los TPs con Python y scipy son excelentes.', 10, 15);
    PERFORM pg_temp.v38_review(v_s4, 'geronimo', 4, 4, 5, 4, 4,
        'Muy buena cátedra, aunque la carga es alta: entre el tp de fluidos y el de interpolación se te junta todo. El material de diferencias finitas que suben es de lo mejor que hay en el foro.', 3, 8);

    -- Grupos de trabajo adicionales (solo si hay comisiones cargadas)
    IF v_s1 IS NOT NULL AND v_s2 IS NOT NULL AND v_s3 IS NOT NULL AND v_s5 IS NOT NULL AND v_s6 IS NOT NULL THEN
        INSERT INTO work_groups (section_id, owner_id, member_count, capacity, proposal, availability, accepting_requests, created_at)
        VALUES
            (v_s1, (SELECT id FROM users WHERE google_id='demo-final-ana'), 2, 5, 'Grupo para los parcialitos de Análisis II: hacemos la guía de integrales de línea y nos corregimos entre todos.', 'Martes 19:00, Paseo Colón', true, now() - interval '4 days'),
            (v_s2, (SELECT id FROM users WHERE google_id='demo-final-valentina'), 3, 6, 'Repaso de cadenas de Markov y TCL antes del parcial. Traemos ejercicios de los finales viejos.', 'Jueves 18:30, remoto', true, now() - interval '3 days'),
            (v_s3, (SELECT id FROM users WHERE google_id='demo-final-federico'), 2, 4, 'Armamos el informe de laboratorio de circuitos RL/RC en grupo y lo pasamos en limpio en LaTex.', 'Viernes 17:00, laboratorio', true, now() - interval '2 days'),
            (v_s5, (SELECT id FROM users WHERE google_id='demo-final-bruno'), 3, 5, 'Grupo de estudio de Análisis III: resolvemos los ejercicios de residuos y pasamos a Limpieza la hoja de fórmulas.', 'Sábado 11:00, remoto', true, now() - interval '5 days'),
            (v_s6, (SELECT id FROM users WHERE google_id='demo-final-constanza'), 2, 5, 'Compartimos códigos de Runge-Kutta y Euler implícito para el tp de EDOs rígidas.', 'Domingo 16:00, remoto', false, now() - interval '1 day');

        SELECT id INTO v_g1 FROM work_groups WHERE owner_id = (SELECT id FROM users WHERE google_id='demo-final-ana') LIMIT 1;
        SELECT id INTO v_g2 FROM work_groups WHERE owner_id = (SELECT id FROM users WHERE google_id='demo-final-valentina') LIMIT 1;

        INSERT INTO work_group_join_requests (group_id, applicant_id, status, created_at, decided_at)
        SELECT v_g1, id, 'PENDING', now() - interval '2 days', NULL
          FROM users WHERE google_id IN ('demo-final-camila','demo-final-lucas')
        ON CONFLICT (group_id, applicant_id) DO NOTHING;
        INSERT INTO work_group_join_requests (group_id, applicant_id, status, created_at, decided_at)
        SELECT v_g2, id, 'ACCEPTED', now() - interval '2 days', now() - interval '1.8 days'
          FROM users WHERE google_id IN ('demo-final-julia','demo-final-martin')
        ON CONFLICT (group_id, applicant_id) DO NOTHING;
    END IF;
END $$;

DROP FUNCTION pg_temp.v38_review(bigint, text, integer, integer, integer, integer, integer, text, numeric, integer);
DROP FUNCTION pg_temp.v38_reply(bigint, bigint, integer, text, text, numeric, integer, integer);
