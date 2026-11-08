-- ============================================================================
-- V9__seed_more_forum_dummy_data.sql
-- Poblado adicional de usuarios (U19..U38), publicaciones y respuestas
-- únicamente sobre los foros/cátedras que ya existen en la base de datos.
-- NO crea nuevos forum_subjects ni nuevos professorships.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. 20 Usuarios adicionales (U19..U38) con su personal_data
-- ----------------------------------------------------------------------------
INSERT INTO users (google_id, onboarding_completed, created_at, updated_at) VALUES
    ('seed-u19-fcapra',      true, now() - interval '28 days', now() - interval '28 days'),
    ('seed-u20-cdimatteo',   true, now() - interval '28 days', now() - interval '28 days'),
    ('seed-u21-msantoni',    true, now() - interval '27 days', now() - interval '27 days'),
    ('seed-u22-abocaccio',   true, now() - interval '27 days', now() - interval '27 days'),
    ('seed-u23-jchelala',    true, now() - interval '26 days', now() - interval '26 days'),
    ('seed-u24-gdebenedetti',true, now() - interval '26 days', now() - interval '26 days'),
    ('seed-u25-jtaras',      true, now() - interval '25 days', now() - interval '25 days'),
    ('seed-u26-kspasiuk',    true, now() - interval '25 days', now() - interval '25 days'),
    ('seed-u27-mbilbao',     true, now() - interval '24 days', now() - interval '24 days'),
    ('seed-u28-clago',       true, now() - interval '24 days', now() - interval '24 days'),
    ('seed-u29-mnaftali',    true, now() - interval '23 days', now() - interval '23 days'),
    ('seed-u30-lsalluzzi',   true, now() - interval '23 days', now() - interval '23 days'),
    ('seed-u31-ltorres',     true, now() - interval '22 days', now() - interval '22 days'),
    ('seed-u32-mferrero',    true, now() - interval '22 days', now() - interval '22 days'),
    ('seed-u33-dschwarz',    true, now() - interval '21 days', now() - interval '21 days'),
    ('seed-u34-bgarcia',     true, now() - interval '21 days', now() - interval '21 days'),
    ('seed-u35-nlongo',      true, now() - interval '20 days', now() - interval '20 days'),
    ('seed-u36-mhorn',       true, now() - interval '20 days', now() - interval '20 days'),
    ('seed-u37-tnocetti',    true, now() - interval '19 days', now() - interval '19 days'),
    ('seed-u38-iehrlich',    true, now() - interval '19 days', now() - interval '19 days')
ON CONFLICT (google_id) DO NOTHING;

INSERT INTO personal_data (user_id, institutional_email, padron, first_name, last_name, career_code, bio)
SELECT u.id, v.email, v.padron, v.first_name, v.last_name, v.career_code, v.bio
FROM (VALUES
    ('seed-u19-fcapra',       'fcapra@fi.uba.ar',       '110311', 'Franco',    'Capra',        '036', 'Cursando Informática en Paseo Colón.'),
    ('seed-u20-cdimatteo',    'cdimatteo@fi.uba.ar',    '111045', 'Carolina',  'Di Matteo',    '036', 'Estudiante de Ingeniería en Informática.'),
    ('seed-u21-msantoni',     'msantoni@fi.uba.ar',     '109822', 'Mauro',     'Santoni',      '018', 'Licenciatura en Análisis de Sistemas.'),
    ('seed-u22-abocaccio',    'abocaccio@fi.uba.ar',    '111590', 'Agustina',  'Bocaccio',     '036', 'Informática FIUBA. Sobreviviendo a los TPs.'),
    ('seed-u23-jchelala',     'jchelala@fi.uba.ar',     '108410', 'Juan Cruz', 'Chelala',      '025', 'Ingeniería Industrial.'),
    ('seed-u24-gdebenedetti', 'gdebenedetti@fi.uba.ar', '109230', 'Guido',     'De Benedetti', '036', 'Ingeniería en Informática.'),
    ('seed-u25-jtaras',       'jtaras@fi.uba.ar',       '110774', 'Julieta',   'Taras',        '036', 'Cursando 3er año de Informática.'),
    ('seed-u26-kspasiuk',     'kspasiuk@fi.uba.ar',     '109912', 'Kevin',     'Spasiuk',      '036', 'Backend, Docker y mates amargos.'),
    ('seed-u27-mbilbao',      'mbilbao@fi.uba.ar',      '111308', 'Iñaki',     'Bilbao',       '026', 'Ingeniería Mecánica.'),
    ('seed-u28-clago',        'clago@fi.uba.ar',        '110560', 'Catalina',  'Lago',         '020', 'Ingeniería Civil.'),
    ('seed-u29-mnaftali',     'mnaftali@fi.uba.ar',     '109441', 'Maia',      'Naftali',      '036', 'Programación funcional y paradigmas.'),
    ('seed-u30-lsalluzzi',    'lsalluzzi@fi.uba.ar',    '110998', 'Luca',      'Salluzzi',     '036', 'Ingeniería en Informática.'),
    ('seed-u31-ltorres',      'ltorres@fi.uba.ar',      '112115', 'Lucila',    'Trinchina',    '028', 'Ingeniería Química.'),
    ('seed-u32-mferrero',     'mferrero@fi.uba.ar',     '108765', 'Máximo',    'Ferrero',      '025', 'Ingeniería Industrial.'),
    ('seed-u33-dschwarz',     'dschwarz@fi.uba.ar',     '111670', 'Germán',    'Sosa',         '022', 'Ingeniería Electricista.'),
    ('seed-u34-bgarcia',      'bgarcia@fi.uba.ar',      '110204', 'Bianca',    'García',       '090', 'Bioingeniería.'),
    ('seed-u35-nlongo',       'nlongo@fi.uba.ar',       '109611', 'Nicolás',   'Longo',        '036', 'Sistemas Distribuidos y Concurrencia.'),
    ('seed-u36-mhorn',        'mhorn@fi.uba.ar',        '110845', 'Agustín',   'Horn',         '023', 'Ingeniería Electrónica.'),
    ('seed-u37-tnocetti',     'tnocetti@fi.uba.ar',     '111489', 'Tomás',     'Nocetti',      '036', 'Ingeniería en Informática.'),
    ('seed-u38-iehrlich',     'iehrlich@fi.uba.ar',     '110032', 'Iván',      'Erlich',       '036', 'C++, Rust y Taller de Programación.')
) AS v(google_id, email, padron, first_name, last_name, career_code, bio)
JOIN users u ON u.google_id = v.google_id
ON CONFLICT (user_id) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 2. Nuevas publicaciones y respuestas en los foros existentes
-- ----------------------------------------------------------------------------
DO $$
DECLARE
    u1  BIGINT; u2  BIGINT; u3  BIGINT; u4  BIGINT; u5  BIGINT; u6  BIGINT;
    u7  BIGINT; u8  BIGINT; u9  BIGINT; u10 BIGINT; u11 BIGINT; u12 BIGINT;
    u13 BIGINT; u14 BIGINT; u15 BIGINT; u16 BIGINT; u17 BIGINT; u18 BIGINT;
    u19 BIGINT; u20 BIGINT; u21 BIGINT; u22 BIGINT; u23 BIGINT; u24 BIGINT;
    u25 BIGINT; u26 BIGINT; u27 BIGINT; u28 BIGINT; u29 BIGINT; u30 BIGINT;
    u31 BIGINT; u32 BIGINT; u33 BIGINT; u34 BIGINT; u35 BIGINT; u36 BIGINT;
    u37 BIGINT; u38 BIGINT;

    p_id BIGINT;
    c_id BIGINT;
BEGIN
    SELECT id INTO u1  FROM users WHERE google_id = 'seed-u1-tszejnfeld';
    SELECT id INTO u2  FROM users WHERE google_id = 'seed-u2-vcorrea';
    SELECT id INTO u3  FROM users WHERE google_id = 'seed-u3-mcapon';
    SELECT id INTO u4  FROM users WHERE google_id = 'seed-u4-jponti';
    SELECT id INTO u5  FROM users WHERE google_id = 'seed-u5-lrial';
    SELECT id INTO u6  FROM users WHERE google_id = 'seed-u6-sklinger';
    SELECT id INTO u7  FROM users WHERE google_id = 'seed-u7-fbarreneche';
    SELECT id INTO u8  FROM users WHERE google_id = 'seed-u8-czaccaria';
    SELECT id INTO u9  FROM users WHERE google_id = 'seed-u9-bmerlo';
    SELECT id INTO u10 FROM users WHERE google_id = 'seed-u10-mllasat';
    SELECT id INTO u11 FROM users WHERE google_id = 'seed-u11-nzulaica';
    SELECT id INTO u12 FROM users WHERE google_id = 'seed-u12-rblazquez';
    SELECT id INTO u13 FROM users WHERE google_id = 'seed-u13-jmendana';
    SELECT id INTO u14 FROM users WHERE google_id = 'seed-u14-surbano';
    SELECT id INTO u15 FROM users WHERE google_id = 'seed-u15-lciapponi';
    SELECT id INTO u16 FROM users WHERE google_id = 'seed-u16-adiazm';
    SELECT id INTO u17 FROM users WHERE google_id = 'seed-u17-rberruezo';
    SELECT id INTO u18 FROM users WHERE google_id = 'seed-u18-pgaddi';
    SELECT id INTO u19 FROM users WHERE google_id = 'seed-u19-fcapra';
    SELECT id INTO u20 FROM users WHERE google_id = 'seed-u20-cdimatteo';
    SELECT id INTO u21 FROM users WHERE google_id = 'seed-u21-msantoni';
    SELECT id INTO u22 FROM users WHERE google_id = 'seed-u22-abocaccio';
    SELECT id INTO u23 FROM users WHERE google_id = 'seed-u23-jchelala';
    SELECT id INTO u24 FROM users WHERE google_id = 'seed-u24-gdebenedetti';
    SELECT id INTO u25 FROM users WHERE google_id = 'seed-u25-jtaras';
    SELECT id INTO u26 FROM users WHERE google_id = 'seed-u26-kspasiuk';
    SELECT id INTO u27 FROM users WHERE google_id = 'seed-u27-mbilbao';
    SELECT id INTO u28 FROM users WHERE google_id = 'seed-u28-clago';
    SELECT id INTO u29 FROM users WHERE google_id = 'seed-u29-mnaftali';
    SELECT id INTO u30 FROM users WHERE google_id = 'seed-u30-lsalluzzi';
    SELECT id INTO u31 FROM users WHERE google_id = 'seed-u31-ltorres';
    SELECT id INTO u32 FROM users WHERE google_id = 'seed-u32-mferrero';
    SELECT id INTO u33 FROM users WHERE google_id = 'seed-u33-dschwarz';
    SELECT id INTO u34 FROM users WHERE google_id = 'seed-u34-bgarcia';
    SELECT id INTO u35 FROM users WHERE google_id = 'seed-u35-nlongo';
    SELECT id INTO u36 FROM users WHERE google_id = 'seed-u36-mhorn';
    SELECT id INTO u37 FROM users WHERE google_id = 'seed-u37-tnocetti';
    SELECT id INTO u38 FROM users WHERE google_id = 'seed-u38-iehrlich';

    IF EXISTS (SELECT 1 FROM posts WHERE title = 'alguien me explica como parametrizar la interseccion de dos cilindros?') THEN
        RETURN;
    END IF;

    -- ========================================================================
    -- POST 21: CB001 · Foro General · Análisis Matemático II
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u27, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Foro General · Análisis Matemático II'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Integrales de Superficie y Teoremas Integrales'),
        'alguien me explica como parametrizar la interseccion de dos cilindros?',
        E'buenas! estoy con el ej 14 de la guia de stokes y me pide la circulacion en la curva interseccion entre x^2 + y^2 = 4 y x^2 + z^2 = 4 en el primer octante.\nsiempre que tengo cilindro con plano uso cos(t) y sen(t) y despejo la otra, pero aca como las dos son cuadraticas si pongo x = 2 cos(t) me queda z = 2 cos(t) tambien?? me re marie con el dibujo',
        NULL, now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u27 ORDER BY id LIMIT 16;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u28,
        E'sii exacto! si estas en el primer octante donde x, y, z >= 0, al restar las dos ecuaciones te queda y^2 - z^2 = 0, y como son positivos te queda y = z (o sea la curva vive sobre el plano y = z!).\nentonces parametrizas re facil:\nx(t) = 2 cos(t)\ny(t) = 2 sen(t)\nz(t) = 2 sen(t)\ncon t entre 0 y pi/2 porque es primer octante. fijate que si haces x^2 + z^2 te da 4 cos^2 + 4 sen^2 = 4 asi que verifica las dos superficies',
        now() - interval '6 days' + interval '45 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u28 ORDER BY id LIMIT 21;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        'mejor todavia: como la curva vive en el plano y = z, si te piden circulacion por stokes ni parametrices la curva, usa como superficie el pedazo de plano z = y adentro del cilindro x^2 + y^2 <= 4! la normal del plano es constante (0, -1, 1) y la integral doble sale en dos patadas',
        now() - interval '5 days' - interval '3 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 14;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u27,
        'nooo mira lo facil que quedaba restando las ecuaciones, estuve media hora queriendo despejar con raiz cuadrada. gracias cata y lauta!!',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u27 ORDER BY id LIMIT 3;

    -- ========================================================================
    -- POST 22: CB001 · Foro General · Análisis Matemático II (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u28, 'MATERIAL', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Foro General · Análisis Matemático II'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Diferenciabilidad, Taylor y Extremos'),
        'Resumen de graficos de cuadricas + cambio a cilindricas y esfericas con jacobianos',
        E'les dejo una hoja A4 que me hice con todos los graficos de conos, paraboloides, hiperboloides de una y dos hojas y como quedan las ecuaciones cuando estan desplazados.\natras le puse la tablita de coordenadas polares, cilindricas (r, tita, z) y esfericas (ro, fi, tita) con el dibujo de donde se mide cada angulo en FIUBA porque en algunos videos de youtube miden fi al reves y despues te dan mal los limites',
        'RESUMEN', now() - interval '8 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1cuadricasYCoordenadasAM2Fiuba/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u28 ORDER BY id LIMIT 39;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u19,
        'gracias!! me re confundia el angulo fi de esfericas cuando el cono corta a una esfera desplazada en z, con el dibujito se ve re claro que sale con cos(fi)',
        now() - interval '7 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 8;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u31,
        'impreso y plastificado para la cartuchera jajaja mil gracias cata',
        now() - interval '6 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u31 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- POST 23: CB001 · Cátedra Mancilla Aguilar
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u19, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Cátedra Mancilla Aguilar'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Diferenciabilidad, Taylor y Extremos'),
        'para demostrar que f no es diferenciable en (0,0) alcanza con que no exista una derivada direccional?',
        E'buenas! en un parcial viejo de mancilla dan una funcion partida y piden analizar diferenciabilidad en el (0,0).\nyo calcule por definicion la derivada direccional para un versor generico (a,b) y vi que cuando a != 0 y b != 0 el limite ni siquiera existe (o no es lineal en a y b). con eso ya puedo poner directamente "no es diferenciable" o en esta catedra quieren si o si que plantee el limite de la definicion de diferenciabilidad con la norma??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 14;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        E'alcanza totalmente! por teorema, si f es diferenciable en P0 entonces existen TODAS las derivadas direccionales en P0 y ademas cumplen f''(P0, v) = grad(f)(P0) * v.\nasi que por contrarreciproco tenes 3 formas rapidas de refutar diferenciabilidad que en mancilla te toman como validas:\n1) que f no sea continua en P0\n2) que no exista alguna derivada direccional\n3) que existan todas pero que f''(P0, v) no sea igual al producto escalar del gradiente por v.\nel limite largo con la norma de (h,k) solo tenes que hacerlo cuando TODAS las condiciones necesarias dan bien y tenes que probar que efectivamente SI es diferenciable (o cuando el candidato falla recien ahi)',
        now() - interval '3 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u20,
        'ojo igual en el parcial: si usas la 3) escribi la frase "como f es diferenciable => f''(P0,v) = grad f(P0) . v, y aca no se cumple, por contrarreciproco no es diferenciable". centeno dijo en clase que si tiras la cuenta sola sin enunciar la propiedad te bajan puntos',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 24: CB001 · Cátedra Mancilla Aguilar
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u20, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Cátedra Mancilla Aguilar'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'General'),
        'a que hora y en que aula es el recuperatorio del jueves?',
        E'chicos alguno anoto en que aula de paseo colon nos toca el recuperatorio del 1er parcial este jueves?? en el campus pusieron 14hs pero dejaron "aula a confirmar" y no mandaron mail todavia',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 9;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u3,
        'ayer en la practica mendieta dijo que pedian la 301 y la 305 del 3er piso! igual dijo que estemos 13:45 en el hall del 3er piso que pegan las listas por apellido en la puerta',
        now() - interval '20 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 12;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u20,
        'genial mateo, me salvaste porque iba a ir directo al 5to piso como la otra vez. gracias!!',
        now() - interval '18 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 2;

    -- ========================================================================
    -- POST 25: CB002 · Cátedra Vargas (Álgebra Lineal)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u31, 'QUESTION', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Cátedra Vargas'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Subespacios y Producto Interno'),
        'duda con complemento ortogonal cuando el producto interno no es el canonico',
        E'buenas! estoy haciendo un parcial de vargas del año pasado donde definen el producto interno <x, y> = x^t * A * y con A = [2 1 0; 1 2 0; 0 0 3].\npiden hallar el complemento ortogonal de S = gen{(1, -1, 2)}.\nyo plantee (x1, x2, x3) . (1, -1, 2) = 0 como hacia en el cbc pero en la resolucion multiplican primero por la matriz A y les queda otro plano nada que ver. siempre que te cambian el producto interno hay que meter la matriz A en el medio para ortogonalidad??',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u31 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        E'sii claro! "ortogonal" significa que <u, v> = 0 con el producto interno que te define el ejercicio, NO con el producto escalar comun del cbc.\nsi el producto interno viene dado por una matriz simetrica definida positiva A, entonces:\n<x, v> = 0  <=>  x^t * A * v = 0\nel truquito para no hacer cuentas de mas es calcular primero w = A * v (multiplicas la matriz A por el generador de S), y recien a ese vector w le haces el producto escalar comun con (x1, x2, x3) = 0. ahi te sale la ecuacion del plano en 10 segundos!',
        now() - interval '4 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u34,
        'ojo tambien cuando en el punto b) te piden proyectar un vector sobre S con ese producto interno: en la formula de proyeccion <u, v> / <v, v> * v tenes que usar el producto interno con A tanto arriba como abajo en la norma al cuadrado!! es la trampa clasica de gabriela vargas',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u34 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 26: CB002 · Cátedra Vargas (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u23, 'MATERIAL', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Cátedra Vargas'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Transformaciones Lineales, Autovalores y SVD'),
        '4 parciales y 3 recuperatorios resueltos de Catedra Vargas / Torlasco (2025-2026)',
        E'buenas! subo los parciales que fuimos juntando en el grupo de whatsapp de la comision 01A de los lunes y miercoles a la mañana.\nestan resueltos por nosotros pero corregidos en clase practica con florencia torlasco y nora peralta. hay varios de hallar la matriz de una TL en bases distintas de la canonica M_BB''(T) y de roto-proyecciones en R3.',
        'EJERCICIO_RESUELTO', now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/drive/folders/1vargasAlgebraLinealParciales2026');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u23 ORDER BY id LIMIT 31;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u31,
        'uhh me viene barbaro juan cruz, estaba buscando justo ejercicios de M_BB''(T) con polinomios y matrices de 2x2 que en la guia hay re poquitos',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u31 ORDER BY id LIMIT 6;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'gracias!! el recuperatorio 2 tiene exactamente el ejercicio de distancia de un punto a un subespacio que hicieron ayer en el pizarron',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- POST 27: CB003 · Cátedra Pérez (Probabilidad y Estadística)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u34, 'QUESTION', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Cátedra Pérez'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'Variables Aleatorias y Distribuciones'),
        'cuando se usa hipergeometrica vs binomial si el enunciado dice que sacan piezas de un lote?',
        E'hola! en la guia 2 hay dos ejercicios seguidos de control de calidad donde sacan 5 piezas de un lote para ver cuantas son defectuosas.\nen el 12 usan binomial y en el 13 usan hipergeometrica y ninguno de los dos dice explicitamente "con reposicion" o "sin reposicion". cual es el criterio que toma silvia perez en el parcial para saber cual plantear??',
        NULL, now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u34 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        E'silvia lo explico el martes en la teorica! fijate si te dan el tamaño finito N del lote o no:\n- si te dicen "se eligen 5 piezas de un lote de 40 piezas donde hay 6 defectuosas", al no reponer cambia la probabilidad en cada extraccion y como N=40 es chico vas SI o SI con Hipergeometrica(N=40, K=6, n=5).\n- en cambio si te dicen "una maquina produce un 15% de piezas defectuosas y se toman 5 piezas al azar de la produccion", se asume poblacion infinita (o N gigante) asi que la probabilidad p=0.15 se mantiene constante en cada pieza e independiza los ensayos -> Binomial(n=5, p=0.15).\ny acordate que si N es muy grande respecto de n (n / N < 0.05) podes aproximar la hipergeometrica por una binomial con p = K/N!',
        now() - interval '5 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 24;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u34,
        'ahhh claro en el 12 no daban el total del lote sino solo el porcentaje historico de la maquina!! ahora tiene todo el sentido, gracias joaco!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u34 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- POST 28: CB003 · Cátedra Pérez (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u13, 'MATERIAL', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Cátedra Pérez'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'TCL, Estimación y Cadenas de Markov'),
        'Finales y coloquios resueltos de Catedra Perez + Resumen de Propiedades de Esperanza y Varianza',
        E'subo un pdf que armamos con 8 coloquios/finales tomados por silvia perez y lucia alvarez ponte en las fechas de diciembre y febrero.\nincluye las demostraciones cortitas que suelen pedir en la parte teorica (desigualdad de chebyshev, funcion generatriz de momentos de la suma de independientes y propiedad de falta de memoria de la exponencial y geometrica).',
        'EJERCICIO_RESUELTO', now() - interval '7 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1coloquiosPerezProbaFiuba/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 28;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u32,
        'oro en polvo joaquin, rindo el coloquio en el primer llamado y no encontraba por ningun lado que tomaban en la parte teorica',
        now() - interval '6 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u32 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- POST 29: CB100 · Cátedra Buchwald (Algoritmos) - Complejidad / Grafos
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u22, 'QUESTION', 'CB100',
        (SELECT id FROM professorships WHERE subject_code = 'CB100' AND name = 'Cátedra Buchwald'),
        (SELECT id FROM topics WHERE subject_code = 'CB100' AND name = 'Árboles, Grafos y Complejidad'),
        'por que Dijkstra no funciona con aristas de peso negativo aunque no haya ciclos negativos?',
        E'estoy estudiando para el 3er parcialito y me quedo picando una duda de la clase de grafos.\nyo entiendo que si hay un ciclo negativo no existe camino minimo porque podes dar vueltas infinitas bajando el costo. pero si tengo un grafo dirigido SIN ciclos (un DAG) con una sola arista de peso -5, por que falla Dijkstra igual?? y que habria que usar en ese caso para que sea lo mas rapido posible?',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u22 ORDER BY id LIMIT 25;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'muy buena pregunta agus! Dijkstra falla porque es un algoritmo greedy que asume que cuando sacas un vertice u del heap de minimos, su distancia dist[u] ya es la definitiva y nunca mas vas a encontrar un camino mas corto hacia u (por eso lo marcas como visitado y no lo volves a procesar).\nesa invariante solo se cumple si todos los pesos son >= 0 (porque agregar mas aristas a un camino nunca lo puede achicar). si tenes una arista negativa (w -> u de peso -10), puede pasar que u salga primero del heap con costo 5, y mas tarde proceses w con costo 12 que al pasar por la arista de -10 llegaria a u con costo 2, pero u ya salio del heap!\n\ny ojo con la segunda pregunta que es re de parcial: si el grafo tiene pesos negativos en general usas Bellman-Ford que es O(V * E). PERO como dijiste que tu grafo es un DAG (dirigido aciclico), NO hace falta Bellman-Ford: sacas un Orden Topologico y relajas las aristas en ese orden en O(V + E) lineal, incluso con pesos negativos!',
        now() - interval '3 days' + interval '20 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 31;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u30,
        'ese exacto ejercicio de camino minimo en un DAG con pesos negativos usando orden topologico en O(V + E) lo tomaron en el recuperatorio del cuatri pasado! tenganlo re presente',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u30 ORDER BY id LIMIT 13;

    -- ========================================================================
    -- POST 30: CB100 · Cátedra Buchwald (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u30, 'MATERIAL', 'CB100',
        (SELECT id FROM professorships WHERE subject_code = 'CB100' AND name = 'Cátedra Buchwald'),
        (SELECT id FROM topics WHERE subject_code = 'CB100' AND name = 'Árboles, Grafos y Complejidad'),
        'Tabla de complejidades de todos los TDAs + Guia de seguimiento de ABB, AVL, Heap y Grafos',
        E'buenas! arme un repo con apuntes y ejercicios tipo RPL / parcialito de los 3 temas de la materia:\n- Division y conquista (Teorema Maestro con 15 ejemplos raros donde tenes que hacer cambio de variable antes).\n- Arboles (primitivas de ABB/AVL/B y recorridos pre/in/post/por niveles).\n- Grafos (BFS, Dijkstra, Prim, Kruskal con Union-Find, Tarjan y Kosaraju para CFC).',
        'RESUMEN', now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://github.com/lsalluzzi-fiuba/algo2-buchwald-resumenes');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u30 ORDER BY id LIMIT 44;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u22,
        'el paso a paso del algoritmo de Tarjan con el orden y el mas_bajo explicado con dibujos vale millones, nunca lo terminaba de enganchar en clase. gracias luca!!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u22 ORDER BY id LIMIT 12;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u19,
        'che en el readme en la tabla de Hash cerrado pusiste que buscar en el peor caso es O(1) y es O(n) (O(1) es en promedio bajo hipotesis de hashing uniforme), por si lo queres corregir para que nadie meta la pata en el parcialito!',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- POST 31: TA044 · Cátedra Román (Base de Datos) - Normalización 3FN vs FNBC
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u21, 'QUESTION', 'TA044',
        (SELECT id FROM professorships WHERE subject_code = 'TA044' AND name = 'Cátedra Román'),
        (SELECT id FROM topics WHERE subject_code = 'TA044' AND name = 'General'),
        'cuando descompongo a FNBC y pierdo una dependencia funcional, en el parcial dejo 3FN o FNBC?',
        E'estoy practicando normalizacion para el parcial y en un ejercicio me queda una relacion R(A, B, C) con F = {AB -> C, C -> B}.\nlas claves candidatas me dieron AB y AC, asi que esta en 3FN (porque B es primo) pero NO esta en FNBC porque C no es superclave.\nsi la parto en R1(C, B) y R2(A, C) me queda en FNBC sin perdida de informacion pero pierdo la dependencia AB -> C. en el examen que pretende lucas roman que hagamos en este caso??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u21 ORDER BY id LIMIT 20;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u26,
        E'depende de lo que pida la consigna, pero lucas siempre dice que en el parcial escribas LAS DOS cosas para mostrar que entendes el trade-off:\n1) primero haces el algoritmo de descomposicion a 3FN (que te garantiza siempre union sin perdida Y preservacion de dependencias). aca como ya estaba en 3FN te queda R(A,B,C) igual.\n2) abajo pones: "Si se prioriza llegar a FNBC para eliminar toda redundancia causada por DF aunque no se preserve AB -> C, se descompone en R1(C,B) y R2(A,C)".\nhaciendo esa aclaracion de 2 renglones te ponen el 100% del puntaje sea cual sea el criterio de la grilla',
        now() - interval '3 days' + interval '40 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u26 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u21,
        'buenisimo kevin, hago eso de dejar escritas las dos opciones justificando que se pierde AB -> C asi me aseguro el punto. gracias!!',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u21 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- POST 32: TA044 · Cátedra Román (Material SQL y Álgebra Relacional)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u26, 'MATERIAL', 'TA044',
        (SELECT id FROM professorships WHERE subject_code = 'TA044' AND name = 'Cátedra Román'),
        (SELECT id FROM topics WHERE subject_code = 'TA044' AND name = 'General'),
        'Guia de SQL + Algebra Relacional resuelta en Docker Postgres con dataset de prueba',
        E'arme un archivo init.sql con todas las tablas de la guia de proveedores, partes y proyectos cargadas con datos de ejemplo y las 35 consultas resueltas tanto en SQL como en Algebra Relacional y Calculo Relacional de Tuplas.\nsirve un monton para probar las queries con NOT EXISTS y HAVING COUNT(DISTINCT ...) en vivo y ver que te devuelven lo mismo.',
        'EJERCICIO_RESUELTO', now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://github.com/kspasiuk-fiuba/bdd-roman-sql-guia-docker');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u26 ORDER BY id LIMIT 36;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u25,
        'sos un genio kevin, estaba probando mis queries en papel sin saber si andaban jajaja. ahora levanto el compose y las pruebo todas',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u25 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- POST 33: TA043 · Cátedra Méndez (Sistemas Operativos) - Paginación multinivel
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u24, 'QUESTION', 'TA043',
        (SELECT id FROM professorships WHERE subject_code = 'TA043' AND name = 'Cátedra Méndez'),
        (SELECT id FROM topics WHERE subject_code = 'TA043' AND name = 'General'),
        'como saco cuantos bits van para cada nivel de la tabla de paginas si me dicen que cada tabla entra justo en un marco?',
        E'buenas! estoy haciendo los ejercicios de memoria virtual de parciales viejos de mendez. me dicen:\n- direcciones virtuales de 32 bits\n- paginas de 4 KB\n- cada entrada de la tabla de paginas (PTE) ocupa 4 bytes\n- cada tabla de cualquier nivel debe caber exactamente en una pagina.\ncomo deduzco de ahi cuantos niveles tiene y cuantos bits usa cada indice??',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u24 ORDER BY id LIMIT 21;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u35,
        E'sale siempre con la misma cuentita, miralo paso a paso:\n1) Tamaño de pagina = 4 KB = 2^12 bytes -> entonces los ultimos 12 bits de la direccion virtual son el OFFSET.\n2) Te quedan 32 - 12 = 20 bits para numerar paginas.\n3) Si una tabla tiene que entrar justo en una pagina de 4 KB (2^12 bytes) y cada entrada (PTE) mide 4 bytes (2^2 bytes), cuantas entradas entran por tabla??\n   2^12 / 2^2 = 2^10 = 1024 entradas por tabla.\n4) Para indexar 2^10 entradas necesitas exactamente 10 bits por nivel!\ncomo tenias 20 bits para paginas y cada nivel consume 10 bits, te quedan 2 niveles: 10 bits (Nivel 1) + 10 bits (Nivel 2) + 12 bits (Offset) = 32 bits (esquema clasico de x86 32-bit)',
        now() - interval '4 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u35 ORDER BY id LIMIT 27;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u24,
        'que claridad hermano, en 4 renglones me explicaste lo que no entendi en toda la clase del martes. gracias nico!!',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u24 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- POST 34: TB021 · Foro General · Fundamentos de Programación - Recursión y archivos
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u20, 'QUESTION', 'TB021',
        (SELECT id FROM professorships WHERE subject_code = 'TB021' AND name = 'Foro General · Fundamentos de Programación'),
        (SELECT id FROM topics WHERE subject_code = 'TB021' AND name = 'General'),
        'en el parcialito 2 se puede usar readlines() para leer un csv o te bajan todo el punto?',
        E'gente consulta urgente que mañana rindo el parcialito de archivos y diccionarios! cuando practico en mi casa a veces hago `with open("datos.csv") as f: lineas = f.readlines()` pero un compañero me dijo que en la correccion si ven `readlines()` o `read()` te anulan el ejercicio por cargar todo el archivo en memoria. es tan asi??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u22,
        E'SII NO USES READLINES EN EL PARCIALITO!! tanto en essaya como en guarna y azcurra te lo marcan como error conceptual grave porque el archivo podria pesar 50 GB y no entrar en RAM.\nsiempre itera linea por linea directo sobre el archivo o con csv.reader:\n\nimport csv\nwith open(ruta, "r", encoding="utf-8") as archivo:\n    lector = csv.reader(archivo)\n    encabezado = next(lector, None)\n    for fila in lector:\n        # procesas la fila aca\n\ncon eso ocupas O(1) de memoria por linea y los correctores quedan chochos',
        now() - interval '2 days' + interval '15 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u22 ORDER BY id LIMIT 29;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'tampoco uses variables globales ni pongas `except:` vacio sin especificar `except IOError:` o `except ValueError:` que tambien es motivo de desaprobacion automatica en la rubrica!',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 35: TB021 · Foro General · Fundamentos de Programación (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u14, 'MATERIAL', 'TB021',
        (SELECT id FROM professorships WHERE subject_code = 'TB021' AND name = 'Foro General · Fundamentos de Programación'),
        (SELECT id FROM topics WHERE subject_code = 'TB021' AND name = 'General'),
        'Compilado de 15 parcialitos resueltos (1er, 2do y 3er parcialito) + Checklist de buenas practicas',
        E'les dejo un drive con 5 modelos resueltos de cada uno de los 3 parcialitos (secuencias/cadenas, diccionarios/archivos, y objetos/pilas/colas/recursion) y una hojita con los errores de estilo por los que suelen bajar puntos en las entregas.',
        'EJERCICIO_RESUELTO', now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/drive/folders/1fundamentosParcialitosResueltosFiuba');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 38;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u20,
        'gracias sol!! los de recursion con listas enlazadas del 3er parcialito estan explicados re claros',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- POST 36: TB026 · Cátedra Deymonnaz (Programación Concurrente) - Actores / Akka
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u35, 'QUESTION', 'TB026',
        (SELECT id FROM professorships WHERE subject_code = 'TB026' AND name = 'Cátedra Deymonnaz'),
        (SELECT id FROM topics WHERE subject_code = 'TB026' AND name = 'Modelos de Concurrencia en Rust'),
        'en el modelo de Actores (Actix) se puede bloquear adentro de un handler esperando un socket o rompe todo?',
        E'buenas! estamos diseñando el TP grupal con actores en Rust (Actix) y tenemos una duda de arquitectura.\nsi un actor tiene que leer de un TcpStream, podemos hacer el read bloqueante adentro del handler de un mensaje o como varios actores corren sobre el mismo runtime async de Tokio bloqueamos el hilo del executor y frenamos a los demas actores??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u35 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u38,
        E'jamas hagas I/O bloqueante directo adentro del `handle()` de un actor en Actix! como decis vos, los actores se multiplexan cooperativamente sobre los worker threads del runtime de Tokio (Arbiter). si un actor clava un `stream.read()` bloqueante, duerme al hilo del sistema operativo y congela a todos los otros actores que cayeron en ese mismo Arbiter.\nlo que tenes que hacer es usar `tokio::net::TcpStream` (asincrono), dividirlo en `ReadHalf` y `WriteHalf` con `tokio::io::split`, envolver el `ReadHalf` en un `FramedRead` con `LinesCodec` y registrarlo en el actor con `ctx.add_stream(...)` implementando `StreamHandler`. asi cada linea que llega por red le entra al actor como un mensaje comun sin bloquear nada!',
        now() - interval '3 days' + interval '50 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u38 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u37,
        'y en el informe del TP pongan el diagrama de secuencia de como el StreamHandler le manda mensajes al actor y como el WriteHalf se envuelve en un ActorFuture o tarea async, ariel siempre mira eso primero en la defensa',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u37 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- POST 37: CB051 · Cátedra Re / Otero (Modelación Numérica) - Estabilidad RK4
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u27, 'QUESTION', 'CB051',
        (SELECT id FROM professorships WHERE subject_code = 'CB051' AND name = 'Cátedra Re / Otero'),
        (SELECT id FROM topics WHERE subject_code = 'CB051' AND name = 'General'),
        'cuando una EDO es stiff (rigida) por que conviene Euler implicito en vez de Runge-Kutta de orden 4?',
        E'buenas! en la practica vimos un sistema masa-resorte-amortiguador con dos constantes de tiempo muy distintas (lambda_1 = -1 y lambda_2 = -10000).\nsi Runge-Kutta 4 tiene error de truncamiento O(h^4) que es muchisimo mas preciso que Euler implicito O(h), por que en el laboratorio con RK4 se iba al infinito a menos que pusieramos un paso h = 0.0001 minúsculo y con Euler implicito andaba bien con h = 0.1??',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u27 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u33,
        E'porque el problema en los sistemas rigidos (stiff) no es la precision sino la ESTABILIDAD ABSOLUTA!\nla componente rapida e^(-10000*t) desaparece fisicamente casi al instante (en t = 0.001 ya vale 0), asi que no necesitas paso chico para dibujarla bien. pero en cualquier metodo EXPLICITO (Euler explicito, RK2, RK4), la region de estabilidad es acotada: para que el termino rapido no explote numericamente necesitas que |h * lambda_max| < C (en RK4 es ~2.78), lo que te obliga a usar h < 2.78 / 10000 = 0.000278 durante toda la simulacion!\nen cambio Euler implicito o Crank-Nicolson son A-estables (su region de estabilidad abarca todo el semiplano izquierdo Re(h*lambda) < 0), asi que podes elegir h segun la escala lenta (lambda_1 = -1) sin que explote nunca',
        now() - interval '4 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u33 ORDER BY id LIMIT 21;

    -- ========================================================================
    -- POST 38: TC017 · Cátedra Fontela (Gestión) - Estimación Planning Poker
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u25, 'QUESTION', 'TC017',
        (SELECT id FROM professorships WHERE subject_code = 'TC017' AND name = 'Cátedra Fontela'),
        (SELECT id FROM topics WHERE subject_code = 'TC017' AND name = 'Metodologías Ágiles'),
        'en Planning Poker si un dev tira 3 y otro tira 13 se promedia a 8 o como se destraba?',
        E'buenas! en un multiple choice de parcial viejo de fontela plantean que durante la estimacion con Planning Poker de una historia de usuario, cuatro integrantes tiran 5, 5, 3 y 13.\nuna de las opciones dice "se asigna el promedio redondeado al numero de la serie de Fibonacci mas cercano (8) para agilizar la ceremonia". esa es la trampa no??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u25 ORDER BY id LIMIT 16;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u23,
        E'trampisima mortal jajaja! en Planning Poker JAMAS se promedia.\njustamente el valor de la tecnica es exponer supuestos ocultos: cuando hay tanta dispersion (un 3 y un 13), hablan brevemente los dos extremos (el que puso 3 explica por que la ve tan simple y el que puso 13 explica que complejidad o dependencia vio que el resto no tuvo en cuenta) y se vuelve a votar hasta converger por consenso.',
        now() - interval '3 days' + interval '20 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u23 ORDER BY id LIMIT 19;

    -- ========================================================================
    -- POST 39: CB024 · Cátedra Sorichetti (Física para Informática) - Gauss eléctrico
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u36, 'QUESTION', 'CB024',
        (SELECT id FROM professorships WHERE subject_code = 'CB024' AND name = 'Cátedra Sorichetti'),
        (SELECT id FROM topics WHERE subject_code = 'CB024' AND name = 'General'),
        'campo electrico adentro de la carne de un conductor cilindrico hueco con una carga lineal en el eje',
        E'buenas! en el ej 8 de electroestatica tenemos un alambre infinito con densidad lambda positiva en el eje y rodeandolo un cascaron cilindrico conductor descargado de radio interior a y exterior b.\nentiendo que adentro de la carne del conductor (a < r < b) el campo E vale 0 porque esta en equilibrio electrostatico, pero cuando me piden las densidades superficiales inducidas sigma_a y sigma_b me mareo con los signos y las superficies gaussianas. alguien me tira un centro?',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u36 ORDER BY id LIMIT 15;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u16,
        E'tomate un cilindro gaussiano de radio r metido adentro del metal (con a < r < b) y largo L.\ncomo en el metal E = 0, el flujo por esa gaussiana es 0 -> por Ley de Gauss la carga neta encerrada adentro de r tiene que ser 0!\nadentro de esa gaussiana tenes el alambre central (carga +lambda * L) y la pared interna de radio a del conductor (carga Q_int = sigma_a * 2 * pi * a * L).\npara que sumen 0: Q_int = -lambda * L  =>  sigma_a = -lambda / (2 * pi * a).\ny como el cascaron conductor estaba originalmente descargado (Q_total_conductor = 0), la carga +lambda * L que falto adentro se tuvo que ir a la superficie externa de radio b: sigma_b = +lambda / (2 * pi * b)',
        now() - interval '4 days' + interval '45 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u16 ORDER BY id LIMIT 18;

    -- ========================================================================
    -- POST 40: TB023 · Cátedra Volpi (Organización del Computador) - Caché
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u36, 'MATERIAL', 'TB023',
        (SELECT id FROM professorships WHERE subject_code = 'TB023' AND name = 'Cátedra Volpi'),
        (SELECT id FROM topics WHERE subject_code = 'TB023' AND name = 'General'),
        'Ejercicios resueltos de Memoria Cache (correspondencia directa, asociativa por conjuntos, Write-Back vs Write-Through)',
        E'les paso un pdf con 10 ejercicios de parcial de cache y pipeline de 5 etapas con forwarding y deteccion de riesgos (hazards de datos y saltos).\nexplica como calcular los bits de Tag, Index (Set) y Byte Offset y cuantos bits totales de SRAM lleva la cache contando valid bit, dirty bit y LRU.',
        'EJERCICIO_RESUELTO', now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1orgaVolpiCachePipelineResueltos/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u36 ORDER BY id LIMIT 32;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        'buenisimo agustin! ojo siempre en los de volpi cuando preguntan "tamaño total en bits de la cache" que no hay que multiplicar los bits de datos solos sino (1 bit valido + 1 bit dirty si es write-back + bits de tag + bits del bloque de datos) * cantidad de lineas',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 41: TB025 · Cátedra Sánchez (Paradigmas) - Polimorfismo vs IFs en OOP
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u29, 'MATERIAL', 'TB025',
        (SELECT id FROM professorships WHERE subject_code = 'TB025' AND name = 'Cátedra Sánchez'),
        (SELECT id FROM topics WHERE subject_code = 'TB025' AND name = 'General'),
        'Guia de Diseño Orientado a Objetos sin IFs (Double Dispatch, State, Strategy, Tell Dont Ask) + TP de ejemplo',
        E'arme una guia con ejemplos en Java y Ruby de como eliminar los `if (objeto.getTipo() == ...)` o `instanceof` usando polimorfismo y Double Dispatch (como en el clasico ejercicio de Piedra Papel o Tijera o colisiones entre figuras) para que no les reboten la entrega de objetos.',
        'APUNTE', now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://github.com/mnaftali-fiuba/paradigmas-oop-double-dispatch');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u29 ORDER BY id LIMIT 30;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u30,
        'el ejemplo de Double Dispatch para sumar Monedas de distinta divisa sin preguntar con if que moneda es cada una me destrabo el TP1 entero. gracias maia!!',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u30 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- POST 42: TA048 · Cátedra Álvarez Hamelin (Redes) - Subnetting VLSM y BGP/OSPF
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u37, 'QUESTION', 'TA048',
        (SELECT id FROM professorships WHERE subject_code = 'TA048' AND name = 'Cátedra Álvarez Hamelin'),
        (SELECT id FROM topics WHERE subject_code = 'TA048' AND name = 'Capa de Transporte (TCP / UDP) y Ruteo IP'),
        'al armar subredes con VLSM conviene ordenar las subredes de mayor a menor cantidad de hosts siempre?',
        E'buenas! practicando ejercicios de parcial de asignacion de direcciones IPv4 con mascara variable (VLSM) a partir de un bloque /20, me paso que si asigno primero la subred chiquita de un enlace punto a punto (/30) despues no me quedan bloques contiguos alineados para la subred de 500 hosts (/23). hay que ordenarlas siempre de la mas grande a la mas chica antes de arrancar??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u37 ORDER BY id LIMIT 15;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'sii regla numero 1 de VLSM: ordena SIEMPRE las redes de mayor a menor cantidad de hosts (sin olvidarte de sumar +2 a los hosts pedidos por direccion de red y broadcast!).\nporque un bloque /23 solo puede empezar en multiplos de 512 direcciones (dos octetos), mientras que un /30 puede empezar en cualquier multiplo de 4. si pones de mayor a menor te quedan todas alineadas una atras de la otra sin dejar huecos desperdiciados',
        now() - interval '2 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 18;

    -- ========================================================================
    -- POST 43: TA046 · Cátedra Villagra (Ingeniería de Software I) - Casos de Uso
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u24, 'MATERIAL', 'TA046',
        (SELECT id FROM professorships WHERE subject_code = 'TA046' AND name = 'Cátedra Villagra'),
        (SELECT id FROM topics WHERE subject_code = 'TA046' AND name = 'Análisis Orientado a Objetos y UML'),
        'Diferencia entre <<include>> y <<extend>> en Casos de Uso + Plantilla de especificacion detallada',
        E'como todos los cuatris se arma debate con las flechas de include y extend en el diagrama de casos de uso, les dejo el apunte con ejemplos corregidos por sergio villagra y tomas bruno:\n- hacia donde apunta la flecha en cada uno (en include apunta al caso incluido; en extend apunta desde la extension hacia el caso base!).\n- como redactar los cursos normales y alternativos sin meter detalles de interfaz grafica ("el usuario hace click en el boton azul" -> MAL, va "el actor solicita confirmar la reserva").',
        'RESUMEN', now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1ingSoft1VillagraCasosDeUsoUML/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u24 ORDER BY id LIMIT 27;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u12,
        'jajaja nosotros habiamos puesto "el usuario selecciona del dropdown" en el curso normal y nos tacharon toda la hoja en la preentrega. leanse este pdf antes de entregar!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u12 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- POST 44: TA047 · Cátedra Martinelli (Ciencia de Datos) - PCA y estandarización
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u32, 'QUESTION', 'TA047',
        (SELECT id FROM professorships WHERE subject_code = 'TA047' AND name = 'Cátedra Martinelli'),
        (SELECT id FROM topics WHERE subject_code = 'TA047' AND name = 'Validación Cruzada, Feature Engineering y Modelos de Ensamble'),
        'por que la primera componente principal de PCA me queda 99.9% alineada con una sola columna del dataset?',
        E'estoy corriendo PCA en el TP1 para graficar el dataset en 2D y cuando miro `pca.explained_variance_ratio_` me dice que la PC1 sola explica el 99.8% de la varianza, y cuando miro los loadings es basicamente la columna `salario_anual_pesos` y le da peso 0 a `edad` y `antiguedad_anios`.\nes normal eso o hice algo mal??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u32 ORDER BY id LIMIT 20;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        E'te olvidaste de escalar las variables con `StandardScaler` antes de aplicar PCA!!\ncomo PCA busca las direcciones de maxima varianza y la varianza depende de las unidades al cuadrado, una columna en millones de pesos tiene una varianza del orden de 10^12 mientras que la edad en años tiene varianza ~100. si no llevas todas las columnas a media 0 y desvio 1 antes, la PC1 apunta directo a la variable con los numeros mas grandes.\nmetele `StandardScaler()` antes del `PCA(n_components=2)` y vas a ver como se reparte bien la varianza explicada',
        now() - interval '3 days' + interval '25 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 24;

    -- ========================================================================
    -- POST 45..48: Poblar también los 4 foros iniciales de V2 (TEST-*) por si se abren
    -- ========================================================================
    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-ALGO') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u19, 'QUESTION', 'TEST-ALGO',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-ALGO' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-ALGO' AND name = 'Recursión' LIMIT 1),
            'como plantear la condicion de corte en recursion cuando buscas en un vector partido al medio?',
            E'buenas! estoy practicando ejercicios de division y conquista para el parcialito y siempre me confundo si la condicion base del caso recursivo cuando recibo `(arr, inicio, fin)` es `if inicio > fin` o `if inicio >= fin`. depende del problema o hay una regla general?',
            NULL, now() - interval '3 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 14;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u2,
            'depende de si el subarreglo de 1 solo elemento (`inicio == fin`) ya es un caso base trivial (como en MergeSort, donde 1 elemento ya esta ordenado y cortas con `inicio >= fin`) o si tambien tenes que inspeccionar ese unico elemento antes de cortar (como en busqueda binaria, donde si `inicio == fin` todavia tenes que ver si `arr[medio] == buscado`, entonces cortas con `inicio > fin` cuando el rango queda vacio)!',
            now() - interval '3 days' + interval '30 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 17;
    END IF;

    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-BDD') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u25, 'QUESTION', 'TEST-BDD',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-BDD' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-BDD' AND name = 'SQL' LIMIT 1),
            'diferencia entre poner una condicion en el ON de un LEFT JOIN vs ponerla en el WHERE',
            E'hola! en una consulta de la guia tenia que listar todos los clientes y cuanto gastaron en 2026 (y si no compraron nada en 2026 que aparezcan con 0).\nhice `LEFT JOIN facturas f ON f.cliente_id = c.id WHERE EXTRACT(YEAR FROM f.fecha) = 2026` y me desaparecieron todos los clientes sin compras!! por que se rompe el left join?',
            NULL, now() - interval '4 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u25 ORDER BY id LIMIT 19;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u26,
            'porque para los clientes que no tienen facturas, el LEFT JOIN te rellena `f.fecha` con `NULL`, y cuando despues pasa el `WHERE EXTRACT(YEAR FROM f.fecha) = 2026` te filtra todos los NULL y transforma tu LEFT JOIN en un INNER JOIN sin querer! mete la condicion `AND EXTRACT(YEAR FROM f.fecha) = 2026` adentro de la clausula `ON` del LEFT JOIN y ahi te conserva a todos los clientes con NULL en la derecha',
            now() - interval '4 days' + interval '20 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u26 ORDER BY id LIMIT 22;
    END IF;

    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-ARQ') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u36, 'QUESTION', 'TEST-ARQ',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-ARQ' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-ARQ' AND name = 'Procesadores' LIMIT 1),
            'cuantos ciclos de stall mete un load-use hazard aunque tengamos unidad de forwarding completa?',
            E'buenas! si tengo un `lw x1, 0(x2)` seguido inmediatamente de un `add x3, x1, x4` en el pipeline clasico de 5 etapas con cortocircuitos (forwarding), igual se pierde 1 ciclo de burbuja (stall) o con forwarding de MEM a EX safa sin stalls??',
            NULL, now() - interval '3 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u36 ORDER BY id LIMIT 15;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u17,
            'se come 1 ciclo de stall si o si! porque el dato leido de memoria por el `lw` recien esta disponible al FINAL de la etapa MEM (en el registro MEM/WB), mientras que el `add` que viene pegado atras lo necesita al PRINCIPIO de su etapa EX (que ocurre en el mismo ciclo de clock que MEM del lw). como no podes viajar atras en el tiempo, la Hazard Detection Unit mete 1 burbuja (NOP) y recien ahi hace forwarding de MEM/WB a la entrada de la ALU en EX',
            now() - interval '3 days' + interval '35 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 19;
    END IF;

    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-GEST') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u23, 'QUESTION', 'TEST-GEST',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-GEST' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-GEST' AND name = 'Requerimientos' LIMIT 1),
            'diferencia entre criterio de aceptacion y Definition of Done (DoD) para el parcial',
            E'hola! siempre me confundo cuando nos hacen clasificar items entre Criterios de Aceptacion de una User Story y la Definition of Done general del equipo. por ejemplo "los tests de integracion pasan en el pipeline de CI y no hay deuda tecnica critica" donde va?',
            NULL, now() - interval '2 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u23 ORDER BY id LIMIT 13;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u18,
            'ese va en la Definition of Done (DoD)! pensalo asi: la DoD es una lista transversal de calidad que aplica a TODAS las historias del backlog por igual (tests pasando, code review aprobado, deployado en staging, documentacion de API actualizada). en cambio los Criterios de Aceptacion son especificos del comportamiento funcional de ESA historia en particular (ej: "si el usuario intenta comentar vacio devuelve 400")',
            now() - interval '2 days' + interval '25 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 16;
    END IF;

END $$;
