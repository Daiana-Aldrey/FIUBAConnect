-- ============================================================================
-- V31__seed_nested_forum_comments.sql
-- Datos dummy de conversaciones anidadas sobre publicaciones ya existentes de
-- V8/V9. Demuestra profundidad de 4 niveles, respuesta aceptada y votos.
-- Idempotente: si el marcador ya existe no inserta nada.
-- ============================================================================

-- Índice que soporta el conteo de respuestas por publicación/comentario:
-- COALESCE(root_id, parent_id) = <id> cuenta todos los descendientes de una raíz
-- y las respuestas directas de un comentario con una sola igualdad indexada.
CREATE INDEX IF NOT EXISTS idx_posts_thread_parent ON posts (COALESCE(root_id, parent_id));

CREATE OR REPLACE FUNCTION pg_temp.seed_nested_comment(
    p_root bigint,
    p_parent bigint,
    p_depth integer,
    p_author text,
    p_body text,
    p_created timestamptz,
    p_likes integer,
    p_dislikes integer
) RETURNS bigint LANGUAGE plpgsql AS $$
DECLARE
    v_id bigint;
    v_subject varchar;
    v_prof bigint;
    v_topic bigint;
BEGIN
    SELECT subject_code, professorship_id, topic_id
      INTO v_subject, v_prof, v_topic
      FROM posts WHERE id = p_root;

    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id,
                       title, body, created_at, parent_id, root_id, depth)
    SELECT u.id, 'COMMENT', v_subject, v_prof, v_topic, NULL, p_body, p_created,
           p_parent, p_root, p_depth
      FROM users u WHERE u.google_id = p_author
    RETURNING id INTO v_id;

    INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
    SELECT 'COMMENT', v_id, u.id, 'LIKE'
      FROM users u WHERE u.google_id LIKE 'seed-voter-%'
     ORDER BY u.id LIMIT p_likes
    ON CONFLICT DO NOTHING;

    INSERT INTO content_ratings (content_type, content_id, user_id, vote_type)
    SELECT 'COMMENT', v_id, u.id, 'DISLIKE'
      FROM users u WHERE u.google_id LIKE 'seed-voter-%'
     ORDER BY u.id OFFSET 25 LIMIT p_dislikes
    ON CONFLICT DO NOTHING;

    RETURN v_id;
END $$;

DO $$
DECLARE
    v_root_gauss bigint;
    v_root_cyl bigint;
    v_a bigint;
    v_b bigint;
    v_c bigint;
    v_e bigint;
BEGIN
    IF EXISTS (SELECT 1 FROM posts WHERE body LIKE '[hilo-anidado-v31]%') THEN
        RETURN;
    END IF;

    SELECT id INTO v_root_gauss FROM posts
     WHERE title = 'duda con gauss cuando la superficie no es cerrada (ej de final)'
     ORDER BY id LIMIT 1;
    SELECT id INTO v_root_cyl FROM posts
     WHERE title = 'alguien me explica como parametrizar la interseccion de dos cilindros?'
     ORDER BY id LIMIT 1;

    IF v_root_gauss IS NULL OR v_root_cyl IS NULL THEN
        RETURN;
    END IF;

    -- Hilo 1: respuesta aceptada con debate anidado por debajo.
    v_a := pg_temp.seed_nested_comment(v_root_gauss, v_root_gauss, 1,
        'seed-u2-vcorrea',
        E'[hilo-anidado-v31] Sí podés cerrar con la tapa en z=0. La normal de la tapa apunta hacia abajo (0,0,-1) porque la orientación del paraboloide es hacia arriba y el sólido queda entre ambos. Después el volume integral es muchísimo más fácil.\n\nRecordá que el flujo total por la superficie cerrada es 0 porque div F = 3x^2 + 3y^2 + (3 - x^2 - y^2) = 2x^2 + 2y^2 + 3, no es cero, así que no te confundas: cerrar sirve para integrar el volumen y restar la tapa.',
        now() - interval '2 days 20 hours', 18, 1);
    v_b := pg_temp.seed_nested_comment(v_root_gauss, v_a, 2,
        'seed-u1-tszejnfeld',
        E'perfecto, me sirve. una duda: cuando Calculo el flujo en la tapa, el integrand es F·(0,0,-1) = -(3z - x^2 z - y^2 z) con z=0, o sea 0 no? entonces la tapa no aporta nada y el flujo del paraboloide es directamente el del volumen.',
        now() - interval '2 days 18 hours', 12, 0);
    v_c := pg_temp.seed_nested_comment(v_root_gauss, v_b, 3,
        'seed-u11-nzulaica',
        E'cuidado: en z=0 el término 3z se anula, pero quedan los términos -x^2 z - y^2 z que también se anulan. Efectivamente la tapa da 0 en este caso particular. Lo que sí tenés que chequear es el sentido de la normal: si la ponés al revés el signo del volume integral se te invierte.',
        now() - interval '2 days 16 hours', 9, 2);
    PERFORM pg_temp.seed_nested_comment(v_root_gauss, v_c, 4,
        'seed-u14-surbano',
        E'confirmo con el teorema de la divergencia: el flujo por la tapa es cero y el del paraboloide orientado hacia arriba coincide con el triple integral. Saqué 27*pi/2 por si alguien quiere comparar.',
        now() - interval '2 days 14 hours', 6, 0);
    v_e := pg_temp.seed_nested_comment(v_root_gauss, v_a, 2,
        'seed-u9-bmerlo',
        E'una cosita: ¿la tapa hay que ponerla en z=0 o en z=4? me parece que el paraboloide abre hacia abajo asi que la tapa va abajo, pero no termino de visualizarlo.',
        now() - interval '2 days 12 hours', 4, 3);
    PERFORM pg_temp.seed_nested_comment(v_root_gauss, v_e, 3,
        'seed-u2-vcorrea',
        E'abajo, en z=0. El paraboloide z = 4 - x^2 - y^2 corta al plano z=0 en el círculo x^2 + y^2 = 4. Poné z=r^2 en cilíndricas y te queda el disco de radio 2.',
        now() - interval '2 days 10 hours', 7, 0);
    PERFORM pg_temp.seed_nested_comment(v_root_gauss, v_root_gauss, 1,
        'seed-u6-sklinger',
        E'otra alternativa: parametrizar directo con x = r cos(t), y = r sen(t), z = 4 - r^2. Se te arma el vector normal con el producto cruzado y aunque aparece sen(yz) podés integrar en t primero. Es más largo pero sirve para chequear el resultado.',
        now() - interval '2 days 8 hours', 5, 1);

    UPDATE posts SET accepted = TRUE WHERE id = v_a;

    -- Hilo 2: conversación larga en la intersección de cilindros.
    v_a := pg_temp.seed_nested_comment(v_root_cyl, v_root_cyl, 1,
        'seed-u7-fbarreneche',
        E'[hilo-anidado-v31] La clave es que restando las dos ecuaciones te sale y^2 = z^2, y como estás en el primer octante y, z >= 0 te queda y = z. Entonces la curva es x = 2cos(t), y = z = 2sen(t), con t desde 0 hasta pi/2.',
        now() - interval '5 days 20 hours', 22, 0);
    v_b := pg_temp.seed_nested_comment(v_root_cyl, v_a, 2,
        'seed-u18-pgaddi',
        E'¿y el sentido de la curva? para aplicar Stokes necesito que sea antihoraria vista desde arriba, no? con ese t va de (2,0,0) a (0,2,2).',
        now() - interval '5 days 18 hours', 8, 1);
    v_c := pg_temp.seed_nested_comment(v_root_cyl, v_b, 3,
        'seed-u7-fbarreneche',
        E'sí, vista desde +z es antihoraria en el plano xy. Si elegís la superficie y = z la normal tiene signo, fijate de tomar la que apunta hacia donde te conviene y ajustar el signo al final.',
        now() - interval '5 days 16 hours', 10, 0);
    PERFORM pg_temp.seed_nested_comment(v_root_cyl, v_c, 4,
        'seed-u3-mcapon',
        E'yo lo resolví con la superficie x^2 + y^2 = 4 y me dio pi. Si alguien quiere, subo el paso a paso del producto cruzado.',
        now() - interval '5 days 14 hours', 14, 0);
    PERFORM pg_temp.seed_nested_comment(v_root_cyl, v_root_cyl, 1,
        'seed-u12-rblazquez',
        E'me pasó lo mismo hasta que dibujé la proyección sobre el plano xy. Recomiendo graficar y = z antes de integrar, cambia todo.',
        now() - interval '5 days 12 hours', 3, 2);

    UPDATE posts SET accepted = TRUE WHERE id = v_a;
END $$;

DROP FUNCTION pg_temp.seed_nested_comment(bigint, bigint, integer, text, text, timestamptz, integer, integer);
