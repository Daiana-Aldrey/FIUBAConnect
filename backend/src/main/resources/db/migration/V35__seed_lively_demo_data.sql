-- ============================================================================
-- V35__seed_lively_demo_data.sql
-- Demostración final: 30 estudiantes nuevos, conversaciones anidadas en los
-- foros, grupos de estudio, solicitudes de cambio de cátedra y chat, con
-- votos, notificaciones y actividad para que la plataforma parezca en uso.
-- Idempotente: si ya existen usuarios 'demo-final-%' no inserta nada.
-- ============================================================================

CREATE OR REPLACE FUNCTION pg_temp.demo_uid(p_name text) RETURNS bigint LANGUAGE sql AS $$
    SELECT id FROM users WHERE google_id = 'demo-final-' || p_name
$$;

CREATE OR REPLACE FUNCTION pg_temp.demo_prof(p_subject text, p_name text) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
BEGIN
    SELECT id INTO v_id FROM professorships WHERE subject_code = p_subject AND name = p_name LIMIT 1;
    IF v_id IS NULL THEN
        SELECT id INTO v_id FROM professorships WHERE subject_code = p_subject ORDER BY name LIMIT 1;
    END IF;
    RETURN v_id;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.demo_topic(p_subject text, p_name text) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
BEGIN
    SELECT id INTO v_id FROM topics WHERE subject_code = p_subject AND name = p_name LIMIT 1;
    IF v_id IS NULL THEN
        SELECT id INTO v_id FROM topics WHERE subject_code = p_subject AND name = 'General' LIMIT 1;
    END IF;
    RETURN v_id;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.demo_votes(
    p_type text, p_id bigint, p_author bigint, p_likes integer, p_dislikes integer
) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
    SELECT p_type, p_id, u.id, 'LIKE'
      FROM users u
     WHERE u.id <> p_author
       AND (u.google_id LIKE 'demo-final-%' OR u.google_id LIKE 'seed-voter-%')
     ORDER BY u.id LIMIT p_likes
    ON CONFLICT DO NOTHING;

    INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
    SELECT p_type, p_id, u.id, 'DISLIKE'
      FROM users u
     WHERE u.id <> p_author
       AND (u.google_id LIKE 'demo-final-%' OR u.google_id LIKE 'seed-voter-%')
     ORDER BY u.id OFFSET p_likes LIMIT p_dislikes
    ON CONFLICT DO NOTHING;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.demo_root(
    p_author text, p_subject text, p_prof text, p_topic text, p_type text,
    p_title text, p_body text, p_kind text, p_days numeric, p_likes integer, p_dislikes integer
) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
    v_author bigint := pg_temp.demo_uid(p_author);
    v_created timestamptz := now() - (p_days || ' days')::interval;
BEGIN
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body,
                       material_kind, created_at, parent_id, root_id, depth, descendants_count)
    VALUES (v_author, p_type, p_subject, pg_temp.demo_prof(p_subject, p_prof),
            pg_temp.demo_topic(p_subject, p_topic), p_title, p_body, p_kind, v_created,
            NULL, NULL, 0, 0)
    RETURNING id INTO v_id;

    PERFORM pg_temp.demo_votes(
        CASE WHEN p_type = 'MATERIAL' THEN 'POST_MATERIAL' ELSE 'POST_QUESTION' END,
        v_id, v_author, p_likes, p_dislikes);

    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
    VALUES (v_author, 'POST_CREATED', 'POST', v_id, p_subject,
            jsonb_build_object('target_title', p_title), v_created);
    RETURN v_id;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.demo_reply(
    p_root bigint, p_parent bigint, p_depth integer, p_author text, p_body text,
    p_days numeric, p_likes integer, p_dislikes integer, p_accepted boolean
) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
    v_author bigint := pg_temp.demo_uid(p_author);
    v_parent_author bigint;
    v_subject text;
    v_title text;
    v_created timestamptz := now() - (p_days || ' days')::interval;
BEGIN
    SELECT author_id INTO v_parent_author FROM posts WHERE id = p_parent;
    SELECT subject_code INTO v_subject FROM posts WHERE id = p_root;
    SELECT title INTO v_title FROM posts WHERE id = p_root;

    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body,
                       created_at, parent_id, root_id, depth, accepted, descendants_count)
    SELECT v_author, 'COMMENT', p.subject_code, p.professorship_id, p.topic_id, NULL, p_body,
           v_created, p_parent, p_root, p_depth, false, 0
      FROM posts p WHERE p.id = p_root
    RETURNING id INTO v_id;

    PERFORM pg_temp.demo_votes('COMMENT', v_id, v_author, p_likes, p_dislikes);

    WITH RECURSIVE ancestors AS (
        SELECT id, parent_id FROM posts WHERE id = p_parent
        UNION ALL
        SELECT p.id, p.parent_id FROM posts p JOIN ancestors a ON p.id = a.parent_id
    )
    UPDATE posts SET descendants_count = descendants_count + 1 WHERE id IN (SELECT id FROM ancestors);

    IF p_accepted THEN
        UPDATE posts SET accepted = true WHERE id = v_id;
    END IF;

    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
    VALUES (v_author, 'COMMENT_CREATED', 'COMMENT', v_id, v_subject,
            jsonb_build_object('target_title', v_title, 'post_id', p_root,
                               'post_title', v_title, 'parent_id', p_parent,
                               'quote_preview', left(p_body, 200)), v_created);

    IF v_parent_author IS NOT NULL AND v_parent_author <> v_author THEN
        INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at,
                                   title, message, link_url, reference_id)
        VALUES (v_parent_author, 'CONTENT_COMMENTED', v_author, p_root, v_id, v_created,
                CASE WHEN p_depth = 1 THEN 'Nuevo comentario en tu publicación'
                     ELSE 'Nueva respuesta a tu comentario' END,
                left(p_body, 220), '/foros/p/' || v_id, 'demo_reply_' || v_id);
    END IF;
    RETURN v_id;
END $$;

CREATE OR REPLACE FUNCTION pg_temp.demo_chat(p_a text, p_b text) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_a bigint := pg_temp.demo_uid(p_a);
    v_b bigint := pg_temp.demo_uid(p_b);
    v_first bigint := LEAST(v_a, v_b);
    v_second bigint := GREATEST(v_a, v_b);
    v_conv bigint;
BEGIN
    INSERT INTO conversations (user_a_id, user_b_id, created_at, updated_at)
    VALUES (v_first, v_second, now() - interval '6 days', now() - interval '1 day')
    ON CONFLICT (user_a_id, user_b_id) DO UPDATE SET updated_at = EXCLUDED.updated_at
    RETURNING id INTO v_conv;

    INSERT INTO messages (conversation_id, sender_id, content, read_at, created_at)
    VALUES (v_conv, v_first, 'Hola! Vi tu post en el foro, ¿todavía buscás grupo para el TP?', now() - interval '1 day', now() - interval '6 days'),
           (v_conv, v_second, 'Sí! Justo estábamos armando el grupo el fin de semana. ¿Te sumás?', now() - interval '1 day', now() - interval '5 days'),
           (v_conv, v_first, 'Dale, me re sirve. ¿Ya eligieron la comisión?', now() - interval '1 day', now() - interval '4 days'),
           (v_conv, v_second, 'Estamos entre 01A y 02B, mañana lo cerramos en la clase.', now() - interval '1 day', now() - interval '3 days'),
           (v_conv, v_first, 'Perfecto, les paso mi mail por acá y vemos el finde.', NULL, now() - interval '1 day');

    UPDATE conversations
       SET last_message_at = now() - interval '1 day',
           last_message_text = 'Perfecto, les paso mi mail por acá y vemos el finde.'
     WHERE id = v_conv;
    RETURN v_conv;
END $$;

DO $$
DECLARE
    v_p1 bigint; v_p2 bigint; v_p3 bigint; v_p4 bigint; v_p5 bigint;
    v_p6 bigint; v_p7 bigint; v_p8 bigint; v_p9 bigint; v_p10 bigint;
    v_c1 bigint; v_c2 bigint; v_c3 bigint;
    v_group1 bigint; v_group2 bigint; v_group3 bigint;
    v_req1 bigint; v_req2 bigint; v_req3 bigint; v_req4 bigint;
    v_subject_bd bigint := (SELECT id FROM academic_subjects WHERE code = 'TA044');
    v_subject_al bigint := (SELECT id FROM academic_subjects WHERE code = 'CB002');
    v_period bigint := (SELECT id FROM academic_periods ORDER BY year DESC, semester DESC LIMIT 1);
    v_sec_al_01a bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB002' AND cs.course_code = '01A' LIMIT 1);
    v_sec_al_01b bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB002' AND cs.course_code = '01B' LIMIT 1);
    v_sec_al_02a bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB002' AND cs.course_code = '02A' LIMIT 1);
    v_sec_al_04a bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB002' AND cs.course_code = '04A' LIMIT 1);
    v_sec_bd_01 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA044' AND cs.course_code = '01' LIMIT 1);
    v_sec_bd_02 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA044' AND cs.course_code = '02' LIMIT 1);
    v_sec_bd_03 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA044' AND cs.course_code = '03' LIMIT 1);
    v_sec_cb100_01 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB100' AND cs.course_code = '01' LIMIT 1);
    v_sec_cb051_01 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB051' AND cs.course_code = '01' LIMIT 1);
    v_sec_ta046_01 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA046' AND cs.course_code = '01' LIMIT 1);
    v_sec_ta046_02 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA046' AND cs.course_code = '02' LIMIT 1);
BEGIN
    IF EXISTS (SELECT 1 FROM users WHERE google_id LIKE 'demo-final-%') THEN
        RETURN;
    END IF;

    -- ---------------------------------------------------------------- usuarios
    INSERT INTO users (google_id, onboarding_completed, account_status, created_at, updated_at)
    SELECT 'demo-final-' || v.name, true, 'ACTIVE',
           now() - (v.days || ' days')::interval, now() - interval '1 day'
      FROM (VALUES
        ('camila','Camila','Ferreyra',28), ('lucas','Lucas','Bringas',27),
        ('julia','Julia','Almada',26), ('martin','Martín','Pereyra',25),
        ('ana','Ana','Bazan',25), ('pedro','Pedro','Ibarra',24),
        ('sofia','Sofia','Torres',24), ('federico','Federico','Nunez',23),
        ('delfina','Delfina','Acosta',23), ('nicolas','Nicolas','Vidal',22),
        ('valentina','Valentina','Rios',22), ('agustin','Agustin','Cardozo',21),
        ('milagros','Milagros','Duarte',21), ('tomas','Tomas','Herrera',20),
        ('lucia','Lucia','Ponce',20), ('emanuel','Emanuel','Sosa',19),
        ('julieta','Julieta','Aranda',19), ('bruno','Bruno','Medina',18),
        ('constanza','Constanza','Vega',18), ('lautaro','Lautaro','Miranda',17),
        ('celeste','Celeste','Rivas',17), ('ivan','Ivan','Lugo',16),
        ('melina','Melina','Franco',16), ('matias','Matias','Ocampo',15),
        ('carolina','Carolina','Loyola',15), ('geronimo','Geronimo','Pardo',14),
        ('diana','Diana','Salas',14), ('raul','Raul','Caceres',13),
        ('florencia','Florencia','Bustos',13), ('leandro','Leandro','Villalba',12)
    ) AS v(name, first_name, last_name, days)
    ON CONFLICT (google_id) DO NOTHING;

    INSERT INTO personal_data (user_id, institutional_email, padron, first_name, last_name, career_code, bio)
    SELECT pg_temp.demo_uid(v.name),
           lower(v.first_name) || '.' || lower(v.last_name) || '@fi.uba.ar',
           (112001 + row_number() OVER (ORDER BY v.name))::text,
           v.first_name, v.last_name, '036',
           CASE v.name
               WHEN 'camila' THEN 'Cuarto año de Informática. Siempre con un apunte compartido en el foro.'
               WHEN 'martin' THEN 'Cambié de comisión dos veces y ahora ayudo a quienes están en la misma.'
               WHEN 'julia' THEN 'Grupo de estudio permanente: prefiero explicar antes que memorizar.'
               ELSE 'Estudiante de la Facultad, armando grupo para los TPs del cuatrimestre.'
           END
      FROM (VALUES
        ('camila','Camila','Ferreyra'), ('lucas','Lucas','Bringas'),
        ('julia','Julia','Almada'), ('martin','Martín','Pereyra'),
        ('ana','Ana','Bazan'), ('pedro','Pedro','Ibarra'),
        ('sofia','Sofia','Torres'), ('federico','Federico','Nunez'),
        ('delfina','Delfina','Acosta'), ('nicolas','Nicolas','Vidal'),
        ('valentina','Valentina','Rios'), ('agustin','Agustin','Cardozo'),
        ('milagros','Milagros','Duarte'), ('tomas','Tomas','Herrera'),
        ('lucia','Lucia','Ponce'), ('emanuel','Emanuel','Sosa'),
        ('julieta','Julieta','Aranda'), ('bruno','Bruno','Medina'),
        ('constanza','Constanza','Vega'), ('lautaro','Lautaro','Miranda'),
        ('celeste','Celeste','Rivas'), ('ivan','Ivan','Lugo'),
        ('melina','Melina','Franco'), ('matias','Matias','Ocampo'),
        ('carolina','Carolina','Loyola'), ('geronimo','Geronimo','Pardo'),
        ('diana','Diana','Salas'), ('raul','Raul','Caceres'),
        ('florencia','Florencia','Bustos'), ('leandro','Leandro','Villalba')
    ) AS v(name, first_name, last_name)
    ON CONFLICT (user_id) DO NOTHING;

    INSERT INTO academic_profiles (user_id, career_code, plan_code, history_loaded)
    SELECT pg_temp.demo_uid(v.name), '036', '2023', true
      FROM (VALUES ('camila'),('lucas'),('julia'),('martin'),('ana'),('pedro'),('sofia'),('federico'),
                   ('delfina'),('nicolas'),('valentina'),('agustin'),('milagros'),('tomas'),('lucia'),
                   ('emanuel'),('julieta'),('bruno'),('constanza'),('lautaro'),('celeste'),('ivan'),
                   ('melina'),('matias'),('carolina'),('geronimo'),('diana'),('raul'),('florencia'),('leandro')) v(name)
    ON CONFLICT (user_id) DO NOTHING;

    WITH names AS (
        SELECT v.name, row_number() OVER (ORDER BY v.name) AS rn
          FROM (VALUES ('camila'),('lucas'),('julia'),('martin'),('ana'),('pedro'),('sofia'),('federico'),
                       ('delfina'),('nicolas'),('valentina'),('agustin'),('milagros'),('tomas'),('lucia'),
                       ('emanuel'),('julieta'),('bruno'),('constanza'),('lautaro'),('celeste'),('ivan'),
                       ('melina'),('matias'),('carolina'),('geronimo'),('diana'),('raul'),('florencia'),('leandro')) v(name)
    )
    INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state)
    SELECT pg_temp.demo_uid(n.name), '036', '2023', s.sub, 'IN_PROGRESS'
      FROM names n
      CROSS JOIN LATERAL (
          SELECT unnest(ARRAY['CB002','TA044','CB100']) AS sub
          UNION ALL SELECT CASE WHEN n.rn % 2 = 0 THEN 'CB001' ELSE 'TA046' END
      ) s
     WHERE EXISTS (SELECT 1 FROM academic_subjects a
                    WHERE a.code = s.sub AND a.career_code = '036' AND a.plan_code = '2023')
    ON CONFLICT DO NOTHING;

    INSERT INTO followed_subjects (user_id, subject_code)
    SELECT pg_temp.demo_uid(v.name), v.code
      FROM (VALUES ('camila','CB002'),('lucas','TA044'),('julia','CB100'),('martin','TA044'),
                   ('ana','CB001'),('pedro','TA046'),('sofia','CB002'),('federico','CB051')) v(name, code)
    ON CONFLICT DO NOTHING;

    INSERT INTO followed_professorships (user_id, professorship_id)
    SELECT pg_temp.demo_uid(v.name), pg_temp.demo_prof(v.sub, v.prof)
      FROM (VALUES ('camila','TA044','Cátedra Román'),('lucas','CB002','Cátedra Vargas'),
                   ('martin','TA044','Cátedra Merlino'),('julia','CB100','Cátedra Buchwald')) v(name, sub, prof)
    ON CONFLICT DO NOTHING;

    -- ------------------------------------------------------ foros con conversaciones
    v_p1 := pg_temp.demo_root('martin','TA044','Cátedra Román','Modelo entidad-relación','QUESTION',
        '¿Cómo modelan la herencia en el DER del TP de facturación?',
        E'Estamos cerrando el DER del TP y en el grupo no nos ponemos de acuerdo: tenemos ClientePersona y ClienteEmpresa y queremos que ambas hereden de Cliente.\n¿En el modelo relacional conviene una tabla única con un discriminator o dos tablas con FK compartida? ¿Cómo lo corrigen en Román?',
        NULL, 4, 24, 1);

    v_c1 := pg_temp.demo_reply(v_p1, v_p1, 1, 'julia',
        'Nos pasó lo mismo el cuatri pasado. La forma que nos aceptaron fue una tabla Cliente con los campos comunes y dos tablas hijas con la PK compartida como FK. El discriminator funciona pero se les complica al querer poner restricciones distintas por subtipo.', 3.8, 16, 0, false);
    v_c2 := pg_temp.demo_reply(v_p1, v_c1, 2, 'martin',
        E'¿Y para el ejercicio 2 donde piden listar todos los clientes con su saldo? ¿Se hace un UNION de las dos tablas hijas o se consulta directo la tabla padre?',
        3.6, 7, 0, false);
    PERFORM pg_temp.demo_reply(v_p1, v_c2, 3, 'julia',
        E'Consulta directo a Cliente y dejá los joins opcionales con las hijas para traer el campo específico. Si ponés UNION te duplicás el filtro y además perdes el orden por fecha de alta.\nEl truco: SELECT c.id, c.nombre, COALESCE(p.cuit, e.razon_social), c.saldo FROM cliente c LEFT JOIN cliente_persona p ... LEFT JOIN cliente_empresa e ...',
        3.4, 21, 0, false);
    PERFORM pg_temp.demo_reply(v_p1, v_p1, 1, 'ana',
        'Les paso el link del apunte de Román donde explican justo este caso, está en la sección de generalización.', 3.2, 9, 0, true);

    v_p2 := pg_temp.demo_root('camila','CB002','Foro General · Álgebra Lineal','Diagonalización, Autovalores y SVD',
        'MATERIAL','Machete de diagonalización y SVD con 12 ejercicios resueltos',
        E'Les comparto el resumen que armé para el parcial: cuándo una matriz es diagonalizable, cómo chequear multiplicidades y el paso a paso de la descomposición en valores singulares con el ejemplo clásico de la matriz 2x2.\nAl final dejé los 12 ejercicios que más cayeron en los últimos parciales.',
        'RESUMEN', 5, 31, 2);
    PERFORM pg_temp.demo_reply(v_p2, v_p2, 1, 'nicolas',
        'El cuadrito de multiplicidad algebraica vs geométrica me salvó, gracias!', 4.5, 11, 0, false);
    PERFORM pg_temp.demo_reply(v_p2, v_p2, 1, 'delfina',
        '¿Incluiste el caso de matriz simétrica donde SVD y diagonalización coinciden?', 4.2, 5, 0, false);
    PERFORM pg_temp.demo_reply(v_p2, v_p2, 1, 'camila',
        'Sí, está en la página 6 con el ejemplo de la matriz de covarianza.', 4, 8, 0, true);

    -- Publicaciones de grupos de estudio (también se reflejan en work_groups más abajo).
    v_p3 := pg_temp.demo_root('julia','CB100','Cátedra Buchwald','Recursión',
        'QUESTION','Armamos grupo de estudio de recursión para el parcial del sábado',
        E'Somos 3 de la comisión 01 y nos juntamos a hacer los ejercicios de recursión y complejidad el viernes a las 18 en la biblioteca. Si alguien quiere sumarse, escriban por acá. Traemos los ejercicios de la guía resueltos hasta el tema 4.',
        NULL, 2, 18, 0);
    PERFORM pg_temp.demo_reply(v_p3, v_p3, 1, 'lucas', 'Me sumo, estoy con dudas justo en el caso base de Fibonacci.', 1.8, 6, 0, false);
    PERFORM pg_temp.demo_reply(v_p3, v_p3, 1, 'valentina', '¿Se puede por Zoom también? Estoy en el turno tarde.', 1.6, 4, 0, false);

    v_p4 := pg_temp.demo_root('pedro','TA046','Cátedra Villagra','Historias de usuario',
        'QUESTION','Grupo de estudio para el modelo de dominio (entrega 1)',
        E'Nos juntamos el miércoles a revisar los diagramas antes de la entrega. El foco es modelo de dominio conceptual sin id_xxx ni métodos, que es donde más nos están rebotando. Buscamos una o dos personas más para que nos corrijan el Diagrama de clases.',
        NULL, 3, 14, 0);
    PERFORM pg_temp.demo_reply(v_p4, v_p4, 1, 'constanza', 'Me sumo, llevo el diagrama de la historia de alta de usuarios.', 2.7, 7, 0, false);

    v_p5 := pg_temp.demo_root('matias','CB051','Cátedra Re / Otero','Diferencias Finitas, Navier-Stokes y Sistemas Ralos',
        'QUESTION','¿ Grupo de estudio de diferencias finitas para el TP de flujo 2D?',
        E'Venimos trabajando en la cavidad con Reynolds 1000 y nos cuesta entender el esquema upwind. Nos juntamos a comparar códigos en Python si a alguien le sirve.',
        NULL, 2.5, 12, 0);
    PERFORM pg_temp.demo_reply(v_p5, v_p5, 1, 'bruno', 'Yo pasé por lo mismo, les puedo mostrar cómo armamos la matriz en scipy.sparse.', 2.2, 9, 0, false);

    v_p6 := pg_temp.demo_root('emanuel','TB026','Cátedra Deymonnaz','Modelos de Concurrencia en Rust',
        'QUESTION','Grupo para el TP de Rust: ¿cómo están manejando el Arc<Mutex<Receiver>>?',
        E'Armamos un grupo chico para avanzar con el pool de workers. Comparimos el patrón del libro con lo que pide la cátedra y hacemos una preentrega entre todos.',
        NULL, 1.5, 16, 0);
    PERFORM pg_temp.demo_reply(v_p6, v_p6, 1, 'raul', 'Les paso mi implementación con la guarda del mutex suelta antes de procesar.', 1.2, 8, 0, false);

    v_p7 := pg_temp.demo_root('diana','CB003','Foro General · Probabilidad y Estadística','TCL, Estimación y Cadenas de Markov',
        'MATERIAL','Planilla para practicar cadenas de Markov con el vector estacionario',
        E'Subo una planilla donde armo la matriz de transición y resuelvo el vector estacionario paso a paso con el método de potencias. Tiene tres ejemplos de los parciales viejos.',
        'APUNTE', 6, 27, 0);
    PERFORM pg_temp.demo_reply(v_p7, v_p7, 1, 'melina', 'La hoja de potencias es oro, te ahorra resolver el sistema lineal a mano.', 5.5, 10, 0, false);

    v_p8 := pg_temp.demo_root('geronimo','TC017','Cátedra Fontela','Metodologías Ágiles',
        'QUESTION','¿Cómo contabilizan las historias partidas en la velocity de la demo?',
        E'Estamos cerrando el informe del sprint y no sabemos si la historia que partimos para llegar con datos dummy cuenta como Done o como carry-over.',
        NULL, 2, 13, 0);
    PERFORM pg_temp.demo_reply(v_p8, v_p8, 1, 'florencia',
        'Si hicieron split con Definition of Done propia, la primera suma puntos. Explíquen el recorte de alcance en las slides.',
        1.7, 12, 0, true);

    v_p9 := pg_temp.demo_root('celeste','CB001','Foro General · Análisis Matemático II','Integrales de línea',
        'QUESTION','¿Alguien tiene un resumen de integrales de línea para el recuperatorio?',
        E'Perdí los apuntes de la parte de campos conservativos y tengo el recu el lunes. Si alguien tiene algo para compartir se lo agradezco un montón.',
        NULL, 1, 10, 0);
    PERFORM pg_temp.demo_reply(v_p9, v_p9, 1, 'leandro',
        'Tengo uno escaneado de Mancilla, lo subo esta noche al foro general.', 0.8, 7, 0, false);

    v_p10 := pg_temp.demo_root('ivan','TA047','Cátedra Martinelli','Validación Cruzada, Feature Engineering y Modelos de Ensamble',
        'QUESTION','¿Armamos grupo para la competencia de Kaggle del tp2?',
        E'Estamos tres trabajando el target encoding y el pipeline de sklearn. Si alguien más quiere sumarse para comparar modelos, nos juntamos el domingo.',
        NULL, 3.5, 15, 0);
    PERFORM pg_temp.demo_reply(v_p10, v_p10, 1, 'sofia',
        'Me sumo, justo estuve peleando con el leakage del target encoding.', 3.1, 6, 0, false);

    -- Links y tags para que el feed y la búsqueda tengan variedad.
    INSERT INTO post_links (post_id, url, created_at)
    VALUES (v_p2, 'https://github.com/fiuba-demo/apunte-algebra-svd', now() - interval '5 days'),
           (v_p7, 'https://docs.google.com/spreadsheets/d/demo-markov-fiuba', now() - interval '6 days')
    ON CONFLICT DO NOTHING;

    INSERT INTO tags (slug, display_name, usage_count)
    VALUES ('parcial', 'Parcial', 1)
    ON CONFLICT (slug) DO UPDATE SET usage_count = tags.usage_count + 1;

    INSERT INTO post_tags (post_id, tag_id)
    SELECT p.id, t.id FROM tags t JOIN posts p ON p.id IN (v_p1, v_p2, v_p7)
     WHERE t.slug = 'parcial'
    ON CONFLICT DO NOTHING;

    -- ------------------------------------------- grupos de estudio (work_groups)
    -- course_sections lo siembra la app después de Flyway; en bases nuevas se omite.
    IF v_sec_cb100_01 IS NOT NULL AND v_sec_ta046_01 IS NOT NULL
       AND v_sec_cb051_01 IS NOT NULL AND v_sec_bd_01 IS NOT NULL AND v_sec_ta046_02 IS NOT NULL THEN
    INSERT INTO work_groups (section_id, owner_id, member_count, capacity, proposal, availability, accepting_requests, created_at)
    VALUES
        (v_sec_cb100_01, pg_temp.demo_uid('julia'), 3, 6, 'Grupo de estudio de recursión y complejidad para el parcial de Algoritmos. Hacemos los ejercicios de la guía y los corregimos entre todos.', 'Viernes 18:00, biblioteca central', true, now() - interval '2 days'),
        (v_sec_ta046_01, pg_temp.demo_uid('pedro'), 2, 5, 'Revisión del modelo de dominio antes de la entrega 1 de Ingeniería de Software. Traemos los diagramas y nos corregimos en parejas.', 'Miércoles 19:00, Paseo Colón', true, now() - interval '3 days'),
        (v_sec_cb051_01, pg_temp.demo_uid('matias'), 3, 5, 'Comparación de códigos de diferencias finitas para el TP de flujo 2D. Usamos scipy.sparse.', 'Sábados 10:00, remoto', true, now() - interval '2 days'),
        (v_sec_bd_01, pg_temp.demo_uid('martin'), 4, 6, 'Repaso de SQL y álgebra relacional para el parcialito de Base de Datos, con ejercicios del cuatri pasado.', 'Domingos 17:00, remoto', false, now() - interval '5 days'),
        (v_sec_ta046_02, pg_temp.demo_uid('camila'), 2, 4, 'Armamos el modelo entidad-relación del TP de facturación y lo pasamos a tablas.', 'Jueves 20:00, Paseo Colón', true, now() - interval '1 day');

    SELECT id INTO v_group1 FROM work_groups WHERE owner_id = pg_temp.demo_uid('julia') LIMIT 1;
    SELECT id INTO v_group2 FROM work_groups WHERE owner_id = pg_temp.demo_uid('pedro') LIMIT 1;
    SELECT id INTO v_group3 FROM work_groups WHERE owner_id = pg_temp.demo_uid('matias') LIMIT 1;

    INSERT INTO work_group_join_requests (group_id, applicant_id, status, created_at, decided_at)
    VALUES
        (v_group1, pg_temp.demo_uid('lucas'), 'ACCEPTED', now() - interval '1.8 days', now() - interval '1.7 days'),
        (v_group1, pg_temp.demo_uid('valentina'), 'PENDING', now() - interval '1.6 days', NULL),
        (v_group2, pg_temp.demo_uid('constanza'), 'ACCEPTED', now() - interval '2.7 days', now() - interval '2.6 days'),
        (v_group2, pg_temp.demo_uid('bruno'), 'PENDING', now() - interval '2 days', NULL),
        (v_group3, pg_temp.demo_uid('federico'), 'ACCEPTED', now() - interval '2.2 days', now() - interval '2.1 days'),
        (v_group3, pg_temp.demo_uid('diana'), 'REJECTED', now() - interval '2 days', now() - interval '1.9 days')
    ON CONFLICT (group_id, applicant_id) DO NOTHING;
    END IF;

    -- -------------------------------------- cambios de cátedra (exchange + match)
    -- Igual que arriba: depende de academic_subjects y course_sections.
    IF v_subject_bd IS NOT NULL AND v_subject_al IS NOT NULL
       AND v_sec_al_01a IS NOT NULL AND v_sec_al_01b IS NOT NULL AND v_sec_al_02a IS NOT NULL
       AND v_sec_al_04a IS NOT NULL AND v_sec_bd_01 IS NOT NULL AND v_sec_bd_02 IS NOT NULL
       AND v_sec_bd_03 IS NOT NULL THEN
    INSERT INTO exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id, status, created_at)
    VALUES
        (pg_temp.demo_uid('lucas'), v_subject_al, v_period, v_sec_al_01a, v_sec_al_02a, 'PENDING', now() - interval '3 days'),
        (pg_temp.demo_uid('nicolas'), v_subject_bd, v_period, v_sec_bd_01, v_sec_bd_03, 'PENDING', now() - interval '2 days'),
        (pg_temp.demo_uid('ana'), v_subject_al, v_period, v_sec_al_01b, v_sec_al_04a, 'PENDING', now() - interval '1 day')
    ON CONFLICT DO NOTHING;

    INSERT INTO exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id, status, created_at)
    VALUES (pg_temp.demo_uid('martin'), v_subject_bd, v_period, v_sec_bd_01, v_sec_bd_02, 'MATCHED', now() - interval '4 days')
    RETURNING id INTO v_req1;
    INSERT INTO exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id, status, created_at)
    VALUES (pg_temp.demo_uid('delfina'), v_subject_bd, v_period, v_sec_bd_02, v_sec_bd_01, 'MATCHED', now() - interval '4 days')
    RETURNING id INTO v_req2;
    INSERT INTO exchange_matches (request_a_id, request_b_id, created_at)
    VALUES (v_req1, v_req2, now() - interval '3.5 days')
    ON CONFLICT (request_a_id) DO NOTHING;

    INSERT INTO notifications (user_id, type, actor_id, created_at, title, message, link_url, reference_id)
    VALUES (pg_temp.demo_uid('martin'), 'MATCH_FOUND', pg_temp.demo_uid('delfina'), now() - interval '3.5 days',
            '¡Encontramos un match para tu cambio de comisión!', 'Base de Datos: 01 → 02', '/vida-universitaria/cambio-comision', 'demo_match_' || v_req1),
           (pg_temp.demo_uid('delfina'), 'MATCH_FOUND', pg_temp.demo_uid('martin'), now() - interval '3.5 days',
            '¡Encontramos un match para tu cambio de comisión!', 'Base de Datos: 02 → 01', '/vida-universitaria/cambio-comision', 'demo_match_' || v_req2);

    INSERT INTO exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id, status, accepted_at, created_at)
    VALUES (pg_temp.demo_uid('tomas'), v_subject_al, v_period, v_sec_al_02a, v_sec_al_04a, 'ACCEPTED', now() - interval '2 days', now() - interval '6 days')
    RETURNING id INTO v_req3;
    INSERT INTO exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id, status, accepted_at, created_at)
    VALUES (pg_temp.demo_uid('julieta'), v_subject_al, v_period, v_sec_al_04a, v_sec_al_02a, 'ACCEPTED', now() - interval '2 days', now() - interval '6 days')
    RETURNING id INTO v_req4;
    INSERT INTO exchange_matches (request_a_id, request_b_id, created_at)
    VALUES (v_req3, v_req4, now() - interval '5 days')
    ON CONFLICT (request_a_id) DO NOTHING;
    INSERT INTO notifications (user_id, type, actor_id, created_at, title, message, link_url, reference_id)
    VALUES (pg_temp.demo_uid('tomas'), 'CONNECTION_ACCEPTED', pg_temp.demo_uid('julieta'), now() - interval '2 days',
            '¡Intercambio confirmado en Álgebra Lineal!', 'Ambas partes aceptaron el cambio.', '/vida-universitaria/cambio-comision', 'demo_match_' || v_req3),
           (pg_temp.demo_uid('julieta'), 'CONNECTION_ACCEPTED', pg_temp.demo_uid('tomas'), now() - interval '2 days',
            '¡Intercambio confirmado en Álgebra Lineal!', 'Ambas partes aceptaron el cambio.', '/vida-universitaria/cambio-comision', 'demo_match_' || v_req4);

    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
    SELECT pg_temp.demo_uid(v.name), 'EXCHANGE_REQUEST_SENT', 'EXCHANGE_REQUEST', id, v.code,
           jsonb_build_object('target_title', 'Cambio de comisión'), now() - interval '4 days'
      FROM (VALUES ('martin','TA044'),('delfina','TA044'),('tomas','CB002'),('julieta','CB002')) v(name, code)
    JOIN exchange_requests e ON e.user_id = pg_temp.demo_uid(v.name)
    ON CONFLICT DO NOTHING;
    END IF;

    -- ------------------------------------------- conexiones, chat y reseñas
    -- Solo en instalaciones con catálogo/secciones ya cargadas (la demo local).
    IF v_sec_cb100_01 IS NOT NULL THEN
    INSERT INTO user_connections (user_a_id, user_b_id, created_at)
    SELECT LEAST(pg_temp.demo_uid(v.a), pg_temp.demo_uid(v.b)),
           GREATEST(pg_temp.demo_uid(v.a), pg_temp.demo_uid(v.b)), now() - interval '5 days'
      FROM (VALUES ('camila','julia'),('lucas','martin'),('ana','pedro'),('sofia','nicolas'),
                   ('delfina','valentina'),('bruno','matias'),('celeste','leandro'),('diana','melina')) v(a, b)
    ON CONFLICT DO NOTHING;

    INSERT INTO connection_requests (from_user_id, to_user_id, status, created_at)
    SELECT pg_temp.demo_uid(v.a), pg_temp.demo_uid(v.b), 'PENDING', now() - interval '1 day'
      FROM (VALUES ('federico','agustin'),('milagros','tomas'),('ivan','raul')) v(a, b)
    ON CONFLICT DO NOTHING;

    PERFORM pg_temp.demo_chat('camila', 'julia');
    PERFORM pg_temp.demo_chat('lucas', 'martin');
    PERFORM pg_temp.demo_chat('bruno', 'matias');
    PERFORM pg_temp.demo_chat('celeste', 'leandro');
    PERFORM pg_temp.demo_chat('diana', 'melina');
    END IF;

    IF v_sec_cb100_01 IS NOT NULL THEN
    INSERT INTO section_reviews (section_id, author_id, rating, explanations, workload, material, organization, comment, created_at)
    SELECT cs.id, pg_temp.demo_uid(v.name), v.rating, v.rating, v.rating - 1, v.rating, v.rating, v.comment,
           now() - (v.days || ' days')::interval
      FROM (VALUES
        ('martin','TA044','02',5,'Seba explica recontra bien y los ejercicios son calcados al parcial.',3),
        ('lucas','CB002','01A',4,'Buen curso, solo cambié de comisión por horarios.',5),
        ('camila','CB100','01',5,'Buchwald es exigente pero salés re preparado.',4),
        ('pedro','TA046','01',4,'El grupo de estudio hizo toda la diferencia en la entrega 1.',6),
        ('julia','CB002','02A',5,'Vargas explica con una paciencia infinita.',7)
    ) v(name, subj, course, rating, comment, days)
    JOIN academic_subjects s ON s.code = v.subj
    JOIN course_sections cs ON cs.subject_id = s.id AND cs.course_code = v.course
    ON CONFLICT (section_id, author_id) DO NOTHING;

    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
    SELECT pg_temp.demo_uid(v.name), 'REVIEW_PUBLISHED', 'SECTION_REVIEW', sr.id, v.subj,
           jsonb_build_object('target_title', 'Reseña de comisión'), now() - (v.days || ' days')::interval
      FROM (VALUES ('martin','TA044',3),('lucas','CB002',5),('camila','CB100',4)) v(name, subj, days)
    JOIN academic_subjects s ON s.code = v.subj
    JOIN course_sections cs ON cs.subject_id = s.id
    JOIN section_reviews sr ON sr.section_id = cs.id AND sr.author_id = pg_temp.demo_uid(v.name)
    ON CONFLICT DO NOTHING;
    END IF;

    -- Notificaciones de contenido seguido para dar movimiento al feed.
    INSERT INTO notifications (user_id, type, actor_id, post_id, created_at, title, message, link_url, reference_id)
    SELECT pg_temp.demo_uid(v.name), 'FOLLOWED_CONTENT', pg_temp.demo_uid(v.actor), v.post,
           now() - interval '1 day', 'Nueva publicación en una materia que seguís',
           v.title, '/foros/p/' || v.post, 'demo_follow_' || v.post
      FROM (VALUES
        ('camila','martin',1,'Nueva consulta en Base de Datos'),
        ('lucas','camila',2,'Nuevo material de Álgebra Lineal'),
        ('martin','julia',3,'Grupo de estudio de Algoritmos')
    ) v(name, actor, post, title)
    ON CONFLICT DO NOTHING;
END $$;

DROP FUNCTION pg_temp.demo_chat(text, text);
DROP FUNCTION pg_temp.demo_reply(bigint, bigint, integer, text, text, numeric, integer, integer, boolean);
DROP FUNCTION pg_temp.demo_root(text, text, text, text, text, text, text, text, numeric, integer, integer);
DROP FUNCTION pg_temp.demo_votes(text, bigint, bigint, integer, integer);
DROP FUNCTION pg_temp.demo_topic(text, text);
DROP FUNCTION pg_temp.demo_prof(text, text);
DROP FUNCTION pg_temp.demo_uid(text);
