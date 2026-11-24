-- ============================================================================
-- V36__seed_more_nested_comments.sql
-- Más conversaciones orgánicas sobre publicaciones ya existentes (V8/V9 y
-- dev), con respuestas anidadas de hasta 3 niveles, votos, aceptadas,
-- notificaciones y actividad. Respeta descendants_count desnormalizado.
-- Idempotente: se saltea si ya hay actividad sembrada por esta migración.
-- ============================================================================

CREATE OR REPLACE FUNCTION pg_temp.v36_reply(
    p_root bigint, p_parent bigint, p_depth integer, p_author text, p_body text,
    p_days numeric, p_likes integer, p_dislikes integer, p_accept boolean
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

    IF p_accept AND NOT EXISTS (SELECT 1 FROM posts WHERE parent_id = p_parent AND accepted) THEN
        UPDATE posts SET accepted = true WHERE id = v_id;
    END IF;

    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
    VALUES (v_author, 'COMMENT_CREATED', 'COMMENT', v_id, v_subject,
            jsonb_build_object('target_title', v_title, 'post_id', p_root, 'post_title', v_title,
                               'parent_id', p_parent, 'quote_preview', left(p_body, 200), 'demo_seed', 'v36'),
            v_created);

    IF v_parent_author IS NOT NULL AND v_parent_author <> v_author THEN
        INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at,
                                   title, message, link_url, reference_id)
        VALUES (v_parent_author, 'CONTENT_COMMENTED', v_author, p_root, v_id, v_created,
                CASE WHEN p_depth = 1 THEN 'Nuevo comentario en tu publicación'
                     ELSE 'Nueva respuesta a tu comentario' END,
                left(p_body, 220), '/foros/p/' || v_id, 'demo_v36_' || v_id);
    END IF;
    RETURN v_id;
END $$;

DO $$
DECLARE
    v_p3 bigint; v_p4 bigint; v_p5 bigint; v_p7 bigint; v_p8 bigint;
    v_p11 bigint; v_p13 bigint; v_p14 bigint; v_p19 bigint; v_p20 bigint;
    v_p24 bigint; v_p27 bigint; v_p29 bigint; v_p31 bigint; v_p33 bigint;
    v_p38 bigint; v_p44 bigint; v_p49 bigint; v_p50 bigint; v_p57 bigint;
    v_p62 bigint; v_p63 bigint;
    v_a bigint; v_b bigint; v_c bigint;
BEGIN
    IF EXISTS (SELECT 1 FROM activity_log WHERE metadata->>'demo_seed' = 'v36') THEN
        RETURN;
    END IF;

    SELECT id INTO v_p3  FROM posts WHERE title = 'valgrind me tira Invalid read of size 8 en hash_destruir y no entiendo por que' LIMIT 1;
    SELECT id INTO v_p4  FROM posts WHERE title = 'duda con los limites de integracion en el ej del triangulo (guia 4)' LIMIT 1;
    SELECT id INTO v_p5  FROM posts WHERE title = 'fechas de parcialitos, grupos de tp y que onda la catedra roman?' LIMIT 1;
    SELECT id INTO v_p7  FROM posts WHERE title = 'por que hay que poner while y no if en el cond_wait de monitores?' LIMIT 1;
    SELECT id INTO v_p8  FROM posts WHERE title = 'nos diverge la matriz del tp de flujo 2D en python + buscamos alguien de info para el grupo' LIMIT 1;
    SELECT id INTO v_p11 FROM posts WHERE title = 'el borrow checker no me deja mover el receiver de un mpsc::channel adentro de varios threads' LIMIT 1;
    SELECT id INTO v_p13 FROM posts WHERE title = 'referencias de catedras para fundamentos (essaya vs mendez vs guarna)?' LIMIT 1;
    SELECT id INTO v_p14 FROM posts WHERE title = 'en RISC-V hace falta guardar ra en el stack si mi funcion no llama a ninguna otra?' LIMIT 1;
    SELECT id INTO v_p19 FROM posts WHERE title = 'nos da 0.99 de AUC-ROC en validacion local con XGBoost pero en el leaderboard de Kaggle nos cae a 0.64' LIMIT 1;
    SELECT id INTO v_p20 FROM posts WHERE title = 'si una matriz real de 3x3 tiene determinante negativo, puede no tener ningun autovalor real??' LIMIT 1;
    SELECT id INTO v_p24 FROM posts WHERE title = 'a que hora y en que aula es el recuperatorio del jueves?' LIMIT 1;
    SELECT id INTO v_p27 FROM posts WHERE title = 'cuando se usa hipergeometrica vs binomial si el enunciado dice que sacan piezas de un lote?' LIMIT 1;
    SELECT id INTO v_p29 FROM posts WHERE title = 'por que Dijkstra no funciona con aristas de peso negativo aunque no haya ciclos negativos?' LIMIT 1;
    SELECT id INTO v_p31 FROM posts WHERE title = 'cuando descompongo a FNBC y pierdo una dependencia funcional, en el parcial dejo 3FN o FNBC?' LIMIT 1;
    SELECT id INTO v_p33 FROM posts WHERE title = 'como saco cuantos bits van para cada nivel de la tabla de paginas si me dicen que cada tabla entra justo en un marco?' LIMIT 1;
    SELECT id INTO v_p38 FROM posts WHERE title = 'en Planning Poker si un dev tira 3 y otro tira 13 se promedia a 8 o como se destraba?' LIMIT 1;
    SELECT id INTO v_p44 FROM posts WHERE title = 'por que la primera componente principal de PCA me queda 99.9% alineada con una sola columna del dataset?' LIMIT 1;
    SELECT id INTO v_p49 FROM posts WHERE title = '¿Cuándo usar LEFT JOIN en vez de INNER JOIN?' LIMIT 1;
    SELECT id INTO v_p50 FROM posts WHERE title = 'Diferencia entre WHERE y HAVING' LIMIT 1;
    SELECT id INTO v_p57 FROM posts WHERE title = '¿Los índices aceleran siempre las consultas?' LIMIT 1;
    SELECT id INTO v_p62 FROM posts WHERE title = '¿Cómo encuentro el caso base en una recursión?' LIMIT 1;
    SELECT id INTO v_p63 FROM posts WHERE title = 'Me da RecursionError en Fibonacci' LIMIT 1;

    -- Valgrind / hash
    v_a := pg_temp.v36_reply(v_p3, v_p3, 1, 'seed-u11-nzulaica',
        'Ese Invalid read casi siempre es porque estás leyendo el campo clave del nodo después de haberlo liberado. En hash_destruir guardá el next en una variable antes de liberar y recorré con ese puntero.', 2.7, 18, 0, false);
    v_b := pg_temp.v36_reply(v_p3, v_a, 2, 'martin',
        '¿Y si el invalid read aparece recién en el último elemento? Me pasa con la lista de colisiones cuando el hash tiene pocos buckets.', 2.4, 7, 0, false);
    PERFORM pg_temp.v36_reply(v_p3, v_b, 3, 'seed-u11-nzulaica',
        E'Ahí es clásico el off-by-one: si hacés while (actual != NULL) y dentro liberás actual, al querer comparar actual->next en la siguiente iteración ya accediste a memoria libre. Hacé tmp = actual->next antes del free y después actual = tmp. Con valgrind --track-origins=yes te marca exactamente la línea.', 2.1, 24, 0, false);
    PERFORM pg_temp.v36_reply(v_p3, v_p3, 1, 'bruno',
        'A mí me pasó por no setear en NULL los punteros del nodo luego del free. Poné n->next = NULL antes de liberar y te ahorrás el dolor de cabeza.', 1.6, 6, 0, false);

    -- Límites de integración
    v_a := pg_temp.v36_reply(v_p4, v_p4, 1, 'delfina',
        'Para el triángulo conviene dibujar la región y despejar primero y en función de x: si el vértice está en (1,1), la recta superior sale y = 1 - x. Ahí el doble integral queda con y desde 0 hasta 1-x.', 3.6, 14, 0, false);
    PERFORM pg_temp.v36_reply(v_p4, v_a, 2, 'nicolas',
        '¿Y si el enunciado pide integrar primero en x? ¿Los límites cambian a x entre 0 e 1-y?', 3.3, 5, 0, false);
    PERFORM pg_temp.v36_reply(v_p4, v_a, 2, 'seed-u2-vcorrea',
        E'sí, es simétrico: si integrás x primero, x va de 0 a 1-y y después y de 0 a 1. Lo importante es que el orden que elijas coincida con el dibujo, si no te queda un dominio raro.', 3.1, 19, 0, true);

    -- Fechas y grupos de TP
    v_a := pg_temp.v36_reply(v_p5, v_p5, 1, 'valentina',
        'Confirmo lo del TP: son de a 4 y la primera entrega es en la semana 6. Nosotros ya tenemos 3, nos falta uno si alguien quiere sumarse.', 5.2, 11, 0, false);
    PERFORM pg_temp.v36_reply(v_p5, v_a, 2, 'federico',
        '¿Aceptan gente de otra comisión? Yo estoy en Cabrera pero me interesa el grupo.', 5, 4, 0, false);
    PERFORM pg_temp.v36_reply(v_p5, v_a, 2, 'valentina',
        'Sí, total, lo único es que las entregas las revisamos con el ayudante de Román. Te pasamos el drive por chat.', 4.7, 9, 0, false);

    -- Monitores while vs if
    v_a := pg_temp.v36_reply(v_p7, v_p7, 1, 'raul',
        'Ojo que además del signal perdido están los despertares espurios: pthread_cond_wait puede volver sin que nadie haya hecho signal, así que con if te salís igual aunque la condición siga falsa.', 1.7, 13, 0, false);
    PERFORM pg_temp.v36_reply(v_p7, v_a, 2, 'seed-u17-rberruezo',
        'Justo en el parcial me preguntaron eso: ""¿por qué while y no if?"" y respondí las dos cosas. Me encantó el ejemplo del consumidor que se adelanta.', 1.4, 8, 0, false);

    -- Flujo 2D
    v_a := pg_temp.v36_reply(v_p8, v_p8, 1, 'matias',
        'Nosotros pasamos de numpy denso a scipy.sparse CSR y bajamos de 12 minutos a 4 segundos. El truco es no armar la matriz con zeros((n,n)).', 2.6, 21, 0, false);
    v_b := pg_temp.v36_reply(v_p8, v_a, 2, 'seed-u3-mcapon',
        '¿Con upwind puro no se les planche el vórtice secundario? A nosotros nos pasó con Re 1000.', 2.3, 7, 1, false);
    PERFORM pg_temp.v36_reply(v_p8, v_b, 3, 'matias',
        E'Usen híbrido: upwind solo donde el Péclet de celda Pasá de 2 y diferencias centradas en el resto. Así mantienen el vórtice y no aparecen las oscilaciones. Les paso el fragmento del código por chat.', 2, 26, 0, false);

    -- Rust mpsc
    v_a := pg_temp.v36_reply(v_p11, v_p11, 1, 'seed-u14-surbano',
        'El patrón del libro es válido, pero sacá el valor del mutex en una variable antes del match: si hacés match rx.lock().unwrap().recv() el guard vive hasta el final del match y serializa los 4 workers.', 1.8, 20, 0, false);
    PERFORM pg_temp.v36_reply(v_p11, v_a, 2, 'emanuel',
        'Me salvó, estaba convencido de que el temporal moría después de recv(). Gracias!', 1.5, 7, 0, false);
    PERFORM pg_temp.v36_reply(v_p11, v_p11, 1, 'raul',
        'Si les dejan usar crossbeam-channel directamente es mpmc y se ahorran el Arc<Mutex>, pero en la cátedra no lo permiten.', 1.2, 5, 0, false);

    -- Cátedras de fundamentos
    v_a := pg_temp.v36_reply(v_p13, v_p13, 1, 'seed-u14-surbano',
        'Si vienen del CBC y nunca programaron, Guarna es la más recomendable: explica todo desde cero y los TPs son muy guiados. Essaya es igual de buena pero más intensa en entregas.', 4.6, 22, 0, false);
    PERFORM pg_temp.v36_reply(v_p13, v_a, 2, 'lucas',
        '¿Y para pasar después a Algoritmos con Buchwald? ¿Conviene seguir la línea de C?', 4.3, 6, 0, false);
    PERFORM pg_temp.v36_reply(v_p13, v_a, 2, 'seed-u18-pgaddi',
        'Al contrario: para Buchwald conviene hacer Python primero, porque te acostumbrás a entregar seguido y a que te corrijan el estilo. El C lo aprendés igual.', 4.1, 17, 0, true);

    -- RISC-V ra
    v_a := pg_temp.v36_reply(v_p14, v_p14, 1, 'seed-u17-rberruezo',
        'En función hoja no guardes ra: varias cátedras te descuentan por accesos innecesarios a memoria. Recién guardá sp y ra si llamás con jal o usás registros s0..s11.', 1.9, 16, 0, false);
    PERFORM pg_temp.v36_reply(v_p14, v_a, 2, 'seed-u11-nzulaica',
        'Y aunque guardes solo ra, alineá el stack a 16 bytes: addi sp, sp, -16 aunque parezca demasiado.', 1.6, 9, 0, false);

    -- Kaggle / leakage
    v_a := pg_temp.v36_reply(v_p19, v_p19, 1, 'sofia',
        'El pipeline tiene que incluir el TargetEncoder y el imputer, y se lo pasás entero al GridSearchCV. Si preprocesás antes del split, el 0.99 es puro leakage.', 1.8, 27, 0, false);
    v_b := pg_temp.v36_reply(v_p19, v_a, 2, 'diana',
        '¿Y si además hay columna de fecha? ¿Conviene TimeSeriesSplit?', 1.5, 8, 0, false);
    PERFORM pg_temp.v36_reply(v_p19, v_b, 3, 'sofia',
        E'sí, si estás prediciendo el mes futuro y hacés split aleatorio estás entrenando con datos del futuro. Usá TimeSeriesSplit aunque el score local baje: en Kaggle sube un montón.', 1.2, 23, 0, false);

    -- Autovalores 3x3
    v_a := pg_temp.v36_reply(v_p20, v_p20, 1, 'seed-u7-fbarreneche',
        'Sí o sí tiene un autovalor real: el polinomio es de grado impar y las raíces complejas vienen en pares conjugados. Y como el determinante es negativo, ese autovalor real es negativo.', 0.9, 19, 0, false);
    PERFORM pg_temp.v36_reply(v_p20, v_a, 2, 'seed-u6-sklinger',
        'Para el contraejemplo de no diagonalizable poné una triangular con -5, 1, 1 y un 1 arriba del segundo 1. Multiplicidad algebraica 2, geométrica 1.', 0.7, 12, 0, false);

    -- Recuperatorio
    PERFORM pg_temp.v36_reply(v_p24, v_p24, 1, 'celeste',
        'El jueves es a las 18 en el aula 204 de Paseo Colón, preguntale igual al ayudante porque a veces se corre al 202.', 0.5, 9, 0, false);
    PERFORM pg_temp.v36_reply(v_p24, v_p24, 1, 'leandro',
        'Yo voy a hacer el recuperatorio de la parte de integrales de línea, si quieren armamos un grupo de repaso el miércoles.', 0.4, 6, 0, false);

    -- Hipergeométrica vs binomial
    v_a := pg_temp.v36_reply(v_p27, v_p27, 1, 'seed-u2-vcorrea',
        'Si sacás las piezas SIN reposición es hipergeométrica; si las devolvés o el lote es tan grande que no cambia la proporción, binomial. La clave está en si son independientes.', 5.1, 15, 0, false);
    PERFORM pg_temp.v36_reply(v_p27, v_a, 2, 'melina',
        'O sea que si el enunciado dice ""de un lote de 20 sacan 5"" sin reposición, va hipergeométrica aunque me tiente usar binomial.', 4.8, 7, 0, false);

    -- Dijkstra
    v_a := pg_temp.v36_reply(v_p29, v_p29, 1, 'seed-u11-nzulaica',
        'Dijkstra asume que agregar una arista nunca puede mejorar un camino ya minimizado. Con pesos negativos esa suposición se rompe: puede aparecer un camino mejor pasando por un nodo ya cerrado.', 4.4, 18, 0, false);
    PERFORM pg_temp.v36_reply(v_p29, v_a, 2, 'seed-u10-mllasat',
        '¿Y aunque no haya ciclos negativos? ¿Bellman-Ford sería el reemplazo?', 4.1, 6, 0, false);
    PERFORM pg_temp.v36_reply(v_p29, v_a, 2, 'seed-u11-nzulaica',
        'Sí: con DAG podés usar orden topológico y relajar en ese orden, que es más barato que Bellman-Ford. Pero Dijkstra directo no, aunque no haya ciclos.', 3.9, 21, 0, true);

    -- FNBC
    v_a := pg_temp.v36_reply(v_p31, v_p31, 1, 'seed-u14-surbano',
        'En el parcial podés dejar 3FN pero tenés que justificar por qué la dependencia perdida no viola 3FN (el atributo determinado es primo). Si no lo justificás te lo marcan.', 3.3, 13, 0, false);
    PERFORM pg_temp.v36_reply(v_p31, v_a, 2, 'seed-u5-lrial',
        'O sea que la respuesta no es ""siempre FNBC"", sino ""depende de si el determinante es superclave"". Gracias.', 3, 8, 0, false);

    -- Tabla de páginas
    PERFORM pg_temp.v36_reply(v_p33, v_p33, 1, 'seed-u11-nzulaica',
        'Si cada entrada ocupa 4 bytes y la tabla entra justo en un marco de 4KB, tenés 1024 entradas = 10 bits de offset dentro de la tabla. El resto del virtual address es el número de página.', 2.8, 14, 0, false);
    PERFORM pg_temp.v36_reply(v_p33, v_p33, 1, 'raul',
        '¿Y si el marco es de 8KB? ¿Sumás un bit directamente?', 2.5, 5, 0, false);

    -- Planning Poker
    v_a := pg_temp.v36_reply(v_p38, v_p38, 1, 'florencia',
        'No se promedia. Se discute: el que tiró 13 explica el riesgo y el que tiró 3 explica por qué lo ve chico, y se vuelve a votar. El objetivo es entender, no sacar un promedio.', 1.6, 17, 0, false);
    PERFORM pg_temp.v36_reply(v_p38, v_a, 2, 'geronimo',
        '¿Y si después de dos rondas siguen 3 y 13? ¿Lo decide el PO?', 1.3, 6, 0, false);
    PERFORM pg_temp.v36_reply(v_p38, v_a, 2, 'florencia',
        'No, lo decide el equipo; el PO aclara el alcance pero no impone el número. Si no hay consenso, partís la historia en dos y listo.', 1.1, 11, 0, false);

    -- PCA
    PERFORM pg_temp.v36_reply(v_p44, v_p44, 1, 'seed-u2-vcorrea',
        'Casi seguro es una columna en otra escala (por ejemplo ingresos en pesos junto con variables 0/1). Estandarizá con StandardScaler antes del PCA, si no la varianza la domina esa columna.', 2.2, 20, 0, false);
    PERFORM pg_temp.v36_reply(v_p44, v_p44, 1, 'diana',
        'Efectivamente, era sueldo en pesos. Pasé a z-score y la primera componente bajó a 45%.', 1.9, 7, 0, false);

    -- LEFT JOIN (dev seed)
    v_a := pg_temp.v36_reply(v_p49, v_p49, 1, 'seed-u2-vcorrea',
        'La trampa clásica: poner la condición de la tabla derecha en el WHERE convierte el LEFT en INNER. Movela al ON y listo.', 2.8, 16, 0, false);
    PERFORM pg_temp.v36_reply(v_p49, v_a, 2, 'martin',
        '¿Y si quiero traer solo los alumnos SIN inscripciones? ¿Eso sí va en el WHERE con IS NULL?', 2.5, 9, 0, false);
    PERFORM pg_temp.v36_reply(v_p49, v_a, 2, 'seed-u2-vcorrea',
        'Exacto: ahí sí ponés WHERE inscripcion.id IS NULL, porque ya querés filtrar las filas que no matchearon.', 2.2, 18, 0, false);

    -- WHERE vs HAVING
    v_a := pg_temp.v36_reply(v_p50, v_p50, 1, 'seed-u2-vcorrea',
        'WHERE filtra filas antes del GROUP BY, HAVING filtra grupos después. Los agregados no existen en el WHERE porque todavía no se agrupó.', 2.6, 14, 0, false);
    PERFORM pg_temp.v36_reply(v_p50, v_a, 2, 'camila',
        '¿Y si puedo filtrar en las dos partes? ¿Conviene ponerlo en WHERE?', 2.3, 7, 0, false);
    PERFORM pg_temp.v36_reply(v_p50, v_a, 2, 'seed-u2-vcorrea',
        'Sí: en WHERE achicás el conjunto antes de agrupar, que es más barato. Reservá HAVING para condiciones sobre COUNT/SUM/* AVG.', 2, 12, 0, false);

    -- Índices
    v_a := pg_temp.v36_reply(v_p57, v_p57, 1, 'seed-u11-nzulaica',
        'No: chaque INSERT/UPDATE tiene que mantenerlos y un índice sobre una columna de baja selectividad casi no ayuda. Indexá lo que filtrás o joineás seguido.', 1.7, 15, 0, false);
    PERFORM pg_temp.v36_reply(v_p57, v_a, 2, 'seed-u5-lrial',
        '¿Y un índice compuesto (materia, cátedra) sirve para consultar solo por materia?', 1.4, 6, 0, false);
    PERFORM pg_temp.v36_reply(v_p57, v_a, 2, 'seed-u11-nzulaica',
        'Sirve porque materia es el prefijo izquierdo. Al revés (cátedra, materia) no te lo usaría para filtrar solo por materia.', 1.2, 13, 0, false);

    -- Caso base recursión
    PERFORM pg_temp.v36_reply(v_p62, v_p62, 1, 'seed-u2-vcorrea',
        'Preguntate cuál es la instancia más chica que sabés resolver sin llamarte: para sumar dígitos, un número de un solo dígito se devuelve tal cual.', 3.4, 12, 0, false);
    PERFORM pg_temp.v36_reply(v_p62, v_p62, 1, 'lucas',
        'Y verificá que cada llamada acerque al caso base: n // 10 siempre achica el número.', 3.1, 8, 0, false);

    -- RecursionError
    v_a := pg_temp.v36_reply(v_p63, v_p63, 1, 'seed-u11-nzulaica',
        'Es el límite de profundidad de Python (~1000). Para Fibonacci usá memoización con functools.lru_cache o una versión iterativa.', 2.9, 18, 0, false);
    PERFORM pg_temp.v36_reply(v_p63, v_a, 2, 'seed-u18-pgaddi',
        'Con lru_cache pasa de exponencial a lineal, fue la primera vez que vi la diferencia en vivo.', 2.6, 9, 0, false);
END $$;

DROP FUNCTION pg_temp.v36_reply(bigint, bigint, integer, text, text, numeric, integer, integer, boolean);
