-- ============================================================================
-- V41__seed_section_reviews.sql
-- 10 reseñas dummy repartidas en 5 comisiones, con votos y actividad, para
-- mostrar la funcionalidad de reseñas de comisiones en la demo final.
-- Idempotente: marcador invisible en activity_log.metadata (demo_seed='v37').
-- ============================================================================

CREATE OR REPLACE FUNCTION pg_temp.v37_review(
    p_section bigint, p_author text, p_rating integer, p_explanations integer,
    p_workload integer, p_material integer, p_organization integer,
    p_comment text, p_days numeric, p_likes integer, p_dislikes integer
) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
    v_author bigint;
    v_subject text;
    v_created timestamptz := now() - (p_days || ' days')::interval;
BEGIN
    IF p_section IS NULL THEN
        RETURN NULL;
    END IF;

    SELECT id INTO v_author FROM users
     WHERE google_id = p_author OR google_id = 'demo-final-' || p_author
     ORDER BY CASE WHEN google_id = p_author THEN 0 ELSE 1 END LIMIT 1;
    IF v_author IS NULL THEN
        RETURN NULL;
    END IF;

    SELECT a.code INTO v_subject FROM course_sections cs
    JOIN academic_subjects a ON a.id = cs.subject_id WHERE cs.id = p_section;

    INSERT INTO section_reviews (section_id, author_id, rating, explanations, workload,
                                 material, organization, comment, created_at)
    VALUES (p_section, v_author, p_rating, p_explanations, p_workload,
            p_material, p_organization, p_comment, v_created)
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

        INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
        SELECT 'SECTION_REVIEW', v_id, u.id, 'DISLIKE'
          FROM users u
         WHERE u.id <> v_author
           AND (u.google_id LIKE 'seed-u%' OR u.google_id LIKE 'seed-voter-%' OR u.google_id LIKE 'demo-final-%')
         ORDER BY u.id OFFSET p_likes LIMIT p_dislikes
        ON CONFLICT DO NOTHING;

        INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
        VALUES (v_author, 'REVIEW_PUBLISHED', 'SECTION_REVIEW', v_id, v_subject,
                jsonb_build_object('target_title', 'Reseña de comisión', 'demo_seed', 'v37'), v_created);
    END IF;
    RETURN v_id;
END $$;

DO $$
DECLARE
    v_bd01 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA044' AND cs.course_code = '01' LIMIT 1);
    v_al01b bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB002' AND cs.course_code = '01B' LIMIT 1);
    v_alg02 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB100' AND cs.course_code = '02' LIMIT 1);
    v_is02 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'TA046' AND cs.course_code = '02' LIMIT 1);
    v_prob01 bigint := (SELECT cs.id FROM course_sections cs JOIN academic_subjects a ON a.id = cs.subject_id WHERE a.code = 'CB003' AND cs.course_code = '01' LIMIT 1);
BEGIN
    IF EXISTS (SELECT 1 FROM activity_log WHERE metadata->>'demo_seed' = 'v37') THEN
        RETURN;
    END IF;

    -- En instalaciones nuevas las comisiones las carga la app después de Flyway.
    IF v_bd01 IS NULL OR v_al01b IS NULL OR v_alg02 IS NULL OR v_is02 IS NULL OR v_prob01 IS NULL THEN
        RETURN;
    END IF;

    -- Base de Datos · comisión 01 (Román)
    PERFORM pg_temp.v37_review(v_bd01, 'diana', 5, 5, 4, 5, 5,
        'Seba explica recontra bien en la práctica y los ejercicios del pizarrón son calcados a los del parcial. El TP es de a 4 con dos entregas y se puede hacer con PostgreSQL. La única contra es que la primera clase arranca muy rápido con álgebra relacional, conviene verlo antes.', 6, 14, 0);
    PERFORM pg_temp.v37_review(v_bd01, 'raul', 4, 4, 4, 4, 3,
        'Muy buena cátedra en general. Me gustó que en la práctica te corrigen el SQL con datos reales y no con ejemplos de carpetita. Le bajo un punto porque el cronograma de las entregas se movió dos veces y eso complicó al grupo.', 4, 9, 1);

    -- Álgebra Lineal · comisión 01B
    PERFORM pg_temp.v37_review(v_al01b, 'florencia', 4, 5, 3, 4, 4,
        'Los ayudantes explican con paciencia infinita y los resúmenes que pasan antes de cada parcial son oro. La carga es media: dos TPs y tres parcialitos. Si venías del CBC sin saber nada, igual salís bien.', 5, 12, 0);
    PERFORM pg_temp.v37_review(v_al01b, 'leandro', 3, 4, 4, 3, 3,
        'El contenido está bueno pero el ritmo es desparejo: una semana van rapidísimo con SVD y la siguiente repiten autovalores. El material que suben es correcto aunque está medio desprolijo. Igual aprobé sin problemas.', 3, 6, 3);

    -- Algoritmos · comisión 02
    PERFORM pg_temp.v37_review(v_alg02, 'matias', 5, 5, 4, 5, 4,
        'De las mejores comisiones que cursé. Buchwald es exigente con la complejidad pero te da las herramientas para llegar preparado. Los TPs de grafos y hashing tienen correcciones muy detalladas. Recomendable si después querés seguir con Sistemas.', 7, 18, 0);
    PERFORM pg_temp.v37_review(v_alg02, 'celeste', 4, 4, 5, 4, 4,
        'Buen nivel y buena organizedación, aunque ojo con la carga: entre el TP de Dijkstra y el de árboles se te juntan tres entregas en dos semanas. Los apuntes de la cátedra están muy completos.', 5, 10, 1);

    -- Ingeniería de Software I · comisión 02
    PERFORM pg_temp.v37_review(v_is02, 'bruno', 5, 5, 3, 4, 5,
        'La mejor parte fue el modelo de dominio: nos hicieron explicar cada asociación en la defensa y eso nos sirvió un montón para el proyecto final. Laborean harto pero el feedback de los ayudantes es rapidísimo y muy concreto.', 6, 15, 0);
    PERFORM pg_temp.v37_review(v_is02, 'nicolas', 4, 4, 4, 5, 4,
        'Muy buen material de UML y patrones, sobre todo los ejemplos de historias de usuario bien escritas. La entrega 2 vino con consignas medio ambiguas y tuvimos que preguntar tres veces en el foro, pero nada grave.', 2, 8, 0);

    -- Probabilidad · comisión 01
    PERFORM pg_temp.v37_review(v_prob01, 'sofia', 5, 4, 3, 5, 5,
        'Los parciales son parecidos a las guías así que practicarlas alcanza. La prof explica muy bien los teoremas límite y hay un colab con calculadora de distribuciones que te ahorra interpolar tablas. Carga media-alta.', 8, 16, 0);
    PERFORM pg_temp.v37_review(v_prob01, 'valentina', 4, 5, 4, 4, 4,
        'Me encantó que en el final te dejen usar la app de distribuciones del celular en modo avión, pero ojo: hay que escribir el planteo de estandarización antes del número. El Foro General tiene ejercicios resueltos que complementan muy bien.', 4, 11, 1);
END $$;

DROP FUNCTION pg_temp.v37_review(bigint, text, integer, integer, integer, integer, integer, text, numeric, integer, integer);
