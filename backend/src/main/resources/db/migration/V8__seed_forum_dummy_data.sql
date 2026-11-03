-- ============================================================================
-- V8__seed_forum_dummy_data.sql
-- Poblado de datos dummy realistas para Foros Académicos (FIUBAConnect):
--   * 18 usuarios principales con perfil completo (personal_data) + votantes
--   * Materias canónicas del foro (forum_subjects) y mapeo (forum_subject_codes)
--   * Foros generales y cátedras (professorships + professorship_professors)
--   * Temas por materia (topics)
--   * 20 publicaciones (posts + post_links) con sus comentarios (comments),
--     votos (material_ratings, comment_ratings) y notificaciones (notifications)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Usuarios principales (U1..U18) y usuarios votantes auxiliares
-- ----------------------------------------------------------------------------
INSERT INTO users (google_id, onboarding_completed, created_at, updated_at) VALUES
    ('seed-u1-tszejnfeld', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u2-vcorrea',    true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u3-mcapon',     true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u4-jponti',     true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u5-lrial',      true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u6-sklinger',   true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u7-fbarreneche',true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u8-czaccaria',  true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u9-bmerlo',     true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u10-mllasat',   true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u11-nzulaica',  true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u12-rblazquez', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u13-jmendana',  true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u14-surbano',   true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u15-lciapponi', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u16-adiazm',    true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u17-rberruezo', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u18-pgaddi',    true, now() - interval '30 days', now() - interval '30 days')
ON CONFLICT (google_id) DO NOTHING;

-- Votantes adicionales para alcanzar hasta 52 votos reales por post/comentario
INSERT INTO users (google_id, onboarding_completed, created_at, updated_at)
SELECT 'seed-voter-' || g, true, now() - interval '25 days', now() - interval '25 days'
FROM generate_series(1, 40) AS g
ON CONFLICT (google_id) DO NOTHING;

INSERT INTO personal_data (user_id, institutional_email, padron, first_name, last_name, career_code, bio)
SELECT u.id, v.email, v.padron, v.first_name, v.last_name, v.career_code, v.bio
FROM (VALUES
    ('seed-u1-tszejnfeld',  'tszejnfeld@fi.uba.ar',  '110452', 'Tomás',     'Szejnfeld',   '036', 'Cursando 3er año de Informática en Paseo Colón.'),
    ('seed-u2-vcorrea',     'vcorrea@fi.uba.ar',     '108914', 'Valentina', 'Correa',      '036', 'Ayudante de 2da en Algoritmos. Fan de C y Python.'),
    ('seed-u3-mcapon',      'mcapon@fi.uba.ar',      '111203', 'Mateo',     'Capon',       '026', 'Estudiante de Ingeniería Mecánica. Simulaciones y fluidos.'),
    ('seed-u4-jponti',      'jponti@fi.uba.ar',      '109778', 'Julieta',   'Ponti',       '036', 'Informática FIUBA. Paso todos mis resúmenes a LaTeX.'),
    ('seed-u5-lrial',       'lrial@fi.uba.ar',       '107631', 'Lucas',     'Rial',        '025', 'Ingeniería Industrial. Coleccionista de parciales viejos.'),
    ('seed-u6-sklinger',    'sklinger@fi.uba.ar',    '112089', 'Sofía',     'Klinger',     '020', 'Ingeniería Civil orientación Hidráulica.'),
    ('seed-u7-fbarreneche', 'fbarreneche@fi.uba.ar', '106540', 'Franco',    'Barreneche',  '023', 'Ingeniería Electrónica. Procesamiento de señales y bajo nivel.'),
    ('seed-u8-czaccaria',   'czaccaria@fi.uba.ar',   '110890', 'Camila',    'Zaccaria',    '018', 'Lic. en Análisis de Sistemas.'),
    ('seed-u9-bmerlo',      'bmerlo@fi.uba.ar',      '112540', 'Bautista',  'Merlo',       '036', 'Recién arrancando la carrera después del CBC.'),
    ('seed-u10-mllasat',    'mllasat@fi.uba.ar',     '108312', 'Martina',   'Llasat',      '028', 'Ingeniería Química.'),
    ('seed-u11-nzulaica',   'nzulaica@fi.uba.ar',    '109105', 'Nicolás',   'Zulaica',     '036', 'Linux, C, Rust y Sistemas Operativos.'),
    ('seed-u12-rblazquez',  'rblazquez@fi.uba.ar',   '111780', 'Rocío',     'Blázquez',    '025', 'Estudiante de Ingeniería Industrial.'),
    ('seed-u13-jmendana',   'jmendana@fi.uba.ar',    '110119', 'Joaquín',   'Mendaña',     '022', 'Ingeniería Electricista.'),
    ('seed-u14-surbano',    'surbano@fi.uba.ar',     '109550', 'Sol',       'Urbano',      '036', 'Ingeniería en Informática. Ayudante ad-honorem.'),
    ('seed-u15-lciapponi',  'lciapponi@fi.uba.ar',   '107990', 'Lautaro',   'Ciapponi',    '026', 'Ingeniería Mecánica.'),
    ('seed-u16-adiazm',     'adiazm@fi.uba.ar',      '111402', 'Abril',     'Díaz Míguez', '090', 'Bioingeniería FIUBA.'),
    ('seed-u17-rberruezo',  'rberruezo@fi.uba.ar',   '108670', 'Ramiro',    'Berruezo',    '023', 'Ingeniería Electrónica. Fan de RISC-V y Arquitecturas.'),
    ('seed-u18-pgaddi',     'pgaddi@fi.uba.ar',      '110633', 'Pilar',     'Gaddi',       '036', 'Ingeniería en Informática.')
) AS v(google_id, email, padron, first_name, last_name, career_code, bio)
JOIN users u ON u.google_id = v.google_id
ON CONFLICT (user_id) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 2. Materias canónicas del foro (forum_subjects) y equivalencias de códigos
-- ----------------------------------------------------------------------------
INSERT INTO forum_subjects (code, name) VALUES
    ('CB001', 'Análisis Matemático II'),
    ('CB002', 'Álgebra Lineal'),
    ('CB003', 'Probabilidad y Estadística'),
    ('CB005', 'Análisis Matemático III'),
    ('CB024', 'Física para Informática'),
    ('CB051', 'Modelación Numérica'),
    ('CB100', 'Algoritmos y Estructuras de Datos'),
    ('TB021', 'Fundamentos de Programación'),
    ('TB023', 'Organización del Computador'),
    ('TB025', 'Paradigmas de Programación'),
    ('TB026', 'Programación Concurrente'),
    ('TA043', 'Sistemas Operativos'),
    ('TA044', 'Base de Datos'),
    ('TA046', 'Ingeniería de Software I'),
    ('TA047', 'Ciencia de Datos'),
    ('TA048', 'Redes'),
    ('TC017', 'Gestión del Desarrollo de Sistemas Informáticos')
ON CONFLICT (code) DO NOTHING;

INSERT INTO forum_subject_codes (code, forum_subject_code) VALUES
    ('CB001', 'CB001'), ('61.03', 'CB001'), ('81.01', 'CB001'),
    ('CB002', 'CB002'), ('61.08', 'CB002'), ('81.02', 'CB002'),
    ('CB003', 'CB003'), ('61.09', 'CB003'), ('81.04', 'CB003'),
    ('CB005', 'CB005'), ('61.10', 'CB005'), ('81.05', 'CB005'),
    ('CB024', 'CB024'), ('62.01', 'CB024'), ('82.01', 'CB024'),
    ('CB051', 'CB051'), ('75.12', 'CB051'), ('95.04', 'CB051'), ('67.18', 'CB051'),
    ('CB100', 'CB100'), ('75.41', 'CB100'), ('95.15', 'CB100'),
    ('TB021', 'TB021'), ('75.40', 'TB021'), ('95.14', 'TB021'),
    ('TB023', 'TB023'), ('75.03', 'TB023'), ('66.70', 'TB023'),
    ('TB025', 'TB025'), ('75.07', 'TB025'), ('95.07', 'TB025'),
    ('TB026', 'TB026'), ('75.59', 'TB026'),
    ('TA043', 'TA043'), ('75.08', 'TA043'),
    ('TA044', 'TA044'), ('75.15', 'TA044'),
    ('TA046', 'TA046'), ('75.10', 'TA046'),
    ('TA047', 'TA047'), ('75.06', 'TA047'),
    ('TA048', 'TA048'), ('75.43', 'TA048'),
    ('TC017', 'TC017'), ('75.44', 'TC017')
ON CONFLICT (code) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 3. Subforos por cátedra y Foros Generales (professorships + profesores)
-- ----------------------------------------------------------------------------
INSERT INTO professorships (subject_code, name) VALUES
    -- Foros Generales para materias homogéneas / multicátedra
    ('CB001', 'Foro General · Análisis Matemático II'),
    ('CB001', 'Cátedra Mancilla Aguilar'),
    ('CB002', 'Foro General · Álgebra Lineal'),
    ('CB002', 'Cátedra Vargas'),
    ('CB003', 'Foro General · Probabilidad y Estadística'),
    ('CB003', 'Cátedra Pérez'),
    ('CB005', 'Foro General · Análisis Matemático III'),
    ('TB021', 'Foro General · Fundamentos de Programación'),
    -- Subforos de cátedras específicas
    ('CB100', 'Cátedra Buchwald'),
    ('TA044', 'Cátedra Román'),
    ('TA043', 'Cátedra Méndez'),
    ('CB051', 'Cátedra Re / Otero'),
    ('TC017', 'Cátedra Fontela'),
    ('TB026', 'Cátedra Deymonnaz'),
    ('CB024', 'Cátedra Sorichetti'),
    ('TB023', 'Cátedra Volpi'),
    ('TB025', 'Cátedra Sánchez'),
    ('TA048', 'Cátedra Álvarez Hamelin'),
    ('TA046', 'Cátedra Villagra'),
    ('TA047', 'Cátedra Martinelli')
ON CONFLICT (subject_code, name) DO NOTHING;

INSERT INTO professorship_professors (professorship_id, professor_name)
SELECT p.id, v.prof_name
FROM (VALUES
    ('CB001', 'Foro General · Análisis Matemático II', 'Comunidad General FIUBA (Todas las cátedras)'),
    ('CB001', 'Cátedra Mancilla Aguilar', 'José Luis Mancilla Aguilar'),
    ('CB001', 'Cátedra Mancilla Aguilar', 'Julio Antonio Mendieta'),
    ('CB001', 'Cátedra Mancilla Aguilar', 'Hernán Diego Centeno'),
    ('CB002', 'Foro General · Álgebra Lineal', 'Comunidad General FIUBA (Vargas / López / Vibrentis)'),
    ('CB002', 'Cátedra Vargas', 'Gabriela Vargas'),
    ('CB002', 'Cátedra Vargas', 'Florencia Alejandra Torlasco'),
    ('CB003', 'Foro General · Probabilidad y Estadística', 'Comunidad General FIUBA (Pérez / Bello / Kornblit / Sosa)'),
    ('CB003', 'Cátedra Pérez', 'Silvia Noemí Pérez'),
    ('CB005', 'Foro General · Análisis Matemático III', 'Gustavo Marcelo Murmis'),
    ('CB005', 'Foro General · Análisis Matemático III', 'Graciela Adriana González'),
    ('TB021', 'Foro General · Fundamentos de Programación', 'Diego Essaya / Mariano Méndez / Pablo Guarna'),
    ('CB100', 'Cátedra Buchwald', 'Martín Ezequiel Buchwald'),
    ('CB100', 'Cátedra Buchwald', 'Federico Martín Esteban'),
    ('CB100', 'Cátedra Buchwald', 'Ezequiel David Genender Peña'),
    ('TA044', 'Cátedra Román', 'Lucas Alejandro Román'),
    ('TA044', 'Cátedra Román', 'Sebastián Campoamor'),
    ('TA043', 'Cátedra Méndez', 'Mariano Méndez'),
    ('TA043', 'Cátedra Méndez', 'Patricio Iribarne Catella'),
    ('CB051', 'Cátedra Re / Otero', 'Mariano Re'),
    ('CB051', 'Cátedra Re / Otero', 'Alejandro Daniel Otero'),
    ('TC017', 'Cátedra Fontela', 'Moisés Carlos Fontela'),
    ('TC017', 'Cátedra Fontela', 'Marcelo Hernán Schenone'),
    ('TB026', 'Cátedra Deymonnaz', 'Pablo Andrés Deymonnaz'),
    ('TB026', 'Cátedra Deymonnaz', 'Ariel Alejandro Scarpinelli'),
    ('CB024', 'Cátedra Sorichetti', 'Patricio Aníbal Sorichetti'),
    ('CB024', 'Cátedra Sorichetti', 'Claudia Leda Matteo'),
    ('TB023', 'Cátedra Volpi', 'Marcelo Eduardo Volpi'),
    ('TB023', 'Cátedra Volpi', 'Pedro Ignacio Martos'),
    ('TB025', 'Cátedra Sánchez', 'Diego Sánchez'),
    ('TB025', 'Cátedra Sánchez', 'José Pablo Suárez'),
    ('TA048', 'Cátedra Álvarez Hamelin', 'José Ignacio Álvarez Hamelin'),
    ('TA048', 'Cátedra Álvarez Hamelin', 'Juan Ignacio López Pécora'),
    ('TA046', 'Cátedra Villagra', 'Sergio Gustavo Villagra'),
    ('TA046', 'Cátedra Villagra', 'Diego Fernando Montaldo'),
    ('TA047', 'Cátedra Martinelli', 'Damián Ariel Martinelli'),
    ('TA047', 'Cátedra Martinelli', 'Natalia Golmar')
) AS v(subject_code, prof_group_name, prof_name)
JOIN professorships p ON p.subject_code = v.subject_code AND p.name = v.prof_group_name
ON CONFLICT (professorship_id, professor_name) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 4. Temas por materia (topics)
-- ----------------------------------------------------------------------------
INSERT INTO topics (subject_code, name, position)
SELECT fs.code, 'General', 0
FROM forum_subjects fs
ON CONFLICT (subject_code, name) DO NOTHING;

INSERT INTO topics (subject_code, name, position) VALUES
    ('CB001', 'Integrales de Superficie y Teoremas Integrales', 1),
    ('CB001', 'Ecuaciones Diferenciales y Campos Conservativos', 2),
    ('CB001', 'Diferenciabilidad, Taylor y Extremos', 3),
    ('CB002', 'Transformaciones Lineales, Autovalores y SVD', 1),
    ('CB002', 'Autovalores, Autovectores y Diagonalización', 2),
    ('CB002', 'Subespacios y Producto Interno', 3),
    ('CB003', 'Vectores Aleatorios y Transformaciones', 1),
    ('CB003', 'TCL, Estimación y Cadenas de Markov', 2),
    ('CB003', 'Variables Aleatorias y Distribuciones', 3),
    ('CB005', 'Variable Compleja, Series de Laurent y Residuos', 1),
    ('CB024', 'Ecuaciones de Maxwell, Inducción y Ondas', 1),
    ('CB051', 'Diferencias Finitas, Navier-Stokes y Sistemas Ralos', 1),
    ('CB100', 'Punteros, Memoria Dinámica y Valgrind', 1),
    ('CB100', 'Árboles, Grafos y Complejidad', 2),
    ('TB023', 'Assembler RISC-V y Convención de Llamada', 1),
    ('TB025', 'Programación Funcional (Inmutabilidad, Map, Filter, Reduce)', 1),
    ('TB026', 'Modelos de Concurrencia en Rust', 1),
    ('TA043', 'Sincronización, Semáforos y Deadlocks', 1),
    ('TA046', 'Análisis Orientado a Objetos y UML', 1),
    ('TA047', 'Validación Cruzada, Feature Engineering y Modelos de Ensamble', 1),
    ('TA048', 'Capa de Transporte (TCP / UDP) y Ruteo IP', 1),
    ('TC017', 'Metodologías Ágiles', 1)
ON CONFLICT (subject_code, name) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 5. Poblado de las 20 publicaciones, links, comentarios, votos y notificaciones
-- ----------------------------------------------------------------------------
DO $$
DECLARE
    u1  BIGINT; u2  BIGINT; u3  BIGINT; u4  BIGINT; u5  BIGINT; u6  BIGINT;
    u7  BIGINT; u8  BIGINT; u9  BIGINT; u10 BIGINT; u11 BIGINT; u12 BIGINT;
    u13 BIGINT; u14 BIGINT; u15 BIGINT; u16 BIGINT; u17 BIGINT; u18 BIGINT;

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

    -- Evitar duplicación si la migración se re-ejecutara manualmente
    IF EXISTS (SELECT 1 FROM posts WHERE title = 'duda con gauss cuando la superficie no es cerrada (ej de final)') THEN
        RETURN;
    END IF;

    -- ========================================================================
    -- EJEMPLO 1: Análisis Matemático II (Foro General) - Gauss con tapa
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u1, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Foro General · Análisis Matemático II'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Integrales de Superficie y Teoremas Integrales'),
        'duda con gauss cuando la superficie no es cerrada (ej de final)',
        E'buenas, estoy haciendo un final viejo y en el punto 3 piden calcular el flujo de F(x,y,z) = (x^3 + sen(yz), y^3 - e^x, 3z - x^2*z - y^2*z) a traves del paraboloide z = 4 - x^2 - y^2 con z >= 0 orientado hacia arriba.\n\ncomo es abierto quise ir por stokes o parametrizar directo pero me queda ese sen(yz) y el e^x que son incalculables. se puede mandar gauss igual poniendole una tapa en z=0?? me confunde para donde tiene que apuntar la normal de la tapa cuando despejo',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 28;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u1 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 1;

    -- Comentario 1.1 (Valentina - Más votada)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'sii obvio, siempre que veas un sen(yz) en P o cosas asi raras que no dependen de la variable de esa componente es fija que tenes que usar divergencia porque al derivar se vuelan.\nfijate que div(F) = 3x^2 + 3y^2 + 3 - x^2 - y^2 = 2(x^2 + y^2) + 3, queda re linda.\n\ncomo gauss pide superficie cerrada te armas S_cerrada = S U Tapa (el circulo x^2+y^2 <= 4 en z=0).\npara que las normales sean todas SALIENTES al volumen: la del paraboloide hacia arriba ya sale, pero la de la tapa en z=0 tiene que apuntar para abajo, o sea n = (0, 0, -1).\nentonces: Flujo(S) + Flujo(Tapa) = integral triple de div(F).\nencima si reemplazas z=0 en la 3ra componente de F te da 0, asi que el flujo en la tapa da 0 jajaja ni lo tenes que integrar. pasas la triple a cilindricas y sale al toque',
        now() - interval '3 days' + interval '25 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 34;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '3 days' + interval '25 minutes');

    -- Comentario 1.2 (Lautaro)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        'ojo que si rendis en catedra mancilla o zitto aclara si o si antes de plantear gauss que F es C1 en todo R3 y que la superficie cerrada encierra un volumen simple. si no pones las hipotesis te bajan medio punto aunque el numero te de bien, son re pesados con eso',
        now() - interval '2 days' - interval '4 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 11;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u15, p_id, c_id, now() - interval '2 days' - interval '4 hours');

    -- Comentario 1.3 (Lucas - con dislikes)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u5,
        'por stokes sale tambien eh, tomas el borde que es la circunferencia en z=0 y listo',
        now() - interval '2 days' - interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'DISLIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 5;

    -- Comentario 1.4 (Franco)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        '@Lucas no podes usar stokes aca porque te piden el flujo de F, no del rotor de F... tendrias que buscar un potencial vectorial de F que es un parto',
        now() - interval '2 days' - interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 9;

    -- Comentario 1.5 (Tomás - Autor)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'uh no habia visto que en z=0 se anulaba la tercera componente de F, que ciego. ahi me dio 48 pi, gracias valen y lauta!!',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 2: Álgebra Lineal (Foro General) - Resumen 2do parcial y SVD
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u4, 'MATERIAL', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Foro General · Álgebra Lineal'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Transformaciones Lineales, Autovalores y SVD'),
        'Resumen completo 2do parcial y coloquio (TL, autovalores, subespacios, SVD)',
        E'holaa, les paso el pdf con el resumen que arme cuando la curse el cuatri pasado y le agregue un par de cosas de SVD y minimos cuadrados que estuve viendo para el final.\nsirve para todas las catedras (vargas, lopez, vibrentis) porque la guia es la misma. al final del pdf puse una hoja tipo machete con el paso a paso para armar las matrices U, Sigma y V de valores singulares sin pifiarle a los signos de los autovectores que siempre marea. exitos a los que rinden esta semana!',
        'RESUMEN', now() - interval '5 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/file/d/1fiuBaAlg2ResumenSVD2026/view'),
        (p_id, 'https://github.com/jponti-fiuba/apuntes-algebra-lineal-latex');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 52;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u6,
        'te amo juli, la hoja 7 explicando como completar la base ortonormal de U cuando te da un valor singular 0 me acaba de salvar el cuatrimestre literal',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u6 ORDER BY id LIMIT 14;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u4, 'POST_COMMENTED', u6, p_id, c_id, now() - interval '4 days');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        'muy bueno che. un detalle nomas en la pag 4 donde dice matrices semejantes pusiste que tienen los mismos autovectores y en realidad tienen mismos autovalores y polinomio caracteristico, los autovectores cambian con P. todo el resto impecable',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 7;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u4, 'POST_COMMENTED', u7, p_id, c_id, now() - interval '3 days');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'alguno sabe si en el parcial de vargas toman demostraciones de SVD o es todo practica con numeros?',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 2;

    -- ========================================================================
    -- EJEMPLO 3: Algoritmos (Cátedra Buchwald) - Valgrind Invalid read en Hash
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u8, 'QUESTION', 'CB100',
        (SELECT id FROM professorships WHERE subject_code = 'CB100' AND name = 'Cátedra Buchwald'),
        (SELECT id FROM topics WHERE subject_code = 'CB100' AND name = 'Punteros, Memoria Dinámica y Valgrind'),
        'valgrind me tira Invalid read of size 8 en hash_destruir y no entiendo por que',
        E'gente estoy hace 3 horas con esto y me estoy volviendo loca. me pasan todas las pruebas locales del hash abierto menos las de volumen con valgrind porque me salta Invalid read of size 8 adentro de hash_destruir.\n\npara borrar cada balde recorro la lista con un iterador externo, adentro del while hago free(par->clave), si hay destruir_dato hago destruir_dato(par->dato), despues free(par) y avanzo el iterador. cuando termina el while llamo a lista_destruir(tabla[i], NULL).\nsi le paso NULL a lista_destruir por que se queja valgrind??',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'fijate dos cosas: primero, para que creas un iterador externo si vas a vaciar toda la lista? hace directamente while (!lista_esta_vacia(balde)) { par = lista_borrar_primero(balde); ... } y al final lista_destruir(balde, NULL), te ahorras allocar el iterador.\n\nsegundo, casi seguro que el invalid read no es culpa de hash_destruir sino de hash_guardar o de redimensionar. cuando reemplazas una clave que ya existia o cuando redimensionas la tabla, seguro hiciste free(par) de algun elemento pero dejaste el nodo vivo adentro de la lista apuntando a basura, entonces cuando llegas a hash_destruir queres hacer free(par->clave) de un par que ya liberaste antes.\ncorrelo con valgrind --track-origins=yes y mira abajo del Invalid read donde dice "Address 0x... is 0 bytes inside a block free''d at", ahi te dice la linea exacta donde hiciste el primer free',
        now() - interval '22 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 25;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u8, 'POST_COMMENTED', u11, p_id, c_id, now() - interval '22 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'tal cual dice nico, a mi me paso ayer!! era en redimensionar, yo llamaba a hash_guardar en la tabla nueva y hacia free del par viejo pero nunca sacaba el nodo de la lista vieja antes de destruirla',
        now() - interval '20 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 10;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u8,
        'ERA ESO LPM en hash_guardar cuando pisaba el dato de una clave repetida estaba liberando todo el struct par en vez de liberar solo el dato viejo. ya paso todo en verde en el corrector, mil gracias chicos!!',
        now() - interval '18 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- EJEMPLO 4: Probabilidad y Estadística (Foro General) - Triángulo U = Y/X
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u3, 'QUESTION', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Foro General · Probabilidad y Estadística'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'Vectores Aleatorios y Transformaciones'),
        'duda con los limites de integracion en el ej del triangulo (guia 4)',
        E'buenas! en el ej de la guia donde (X,Y) es uniforme en el triangulo 0 < y < x < 1, o sea f(x,y) = 2 en ese recinto, piden la densidad de U = Y/X.\nhice el cambio U = Y/X, V = X, saque el jacobiano que me dio v, entonces f_UV(u,v) = 2v.\nmi duda es cuando integro v para sacar la marginal f_U(u): yo integre v entre 0 y 1 y me quedo f_U(u) = 1 entre 0 y 1, pero un amigo me dice que los limites de v dependen de u porque antes era un triangulo. a mi me cierra que de entre 0 y 1 porque la integral da 1, pero nose si fue de casualidad',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 15;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        E'esta bien como lo hiciste vos! te quedan independientes U y V aunque X e Y no lo sean.\nmira, como x = v e y = u*v, reemplazas en las desigualdades originales 0 < y < x < 1:\n1) 0 < u*v -> como v > 0, te queda u > 0\n2) u*v < v -> dividis por v y te queda u < 1\n3) v < 1 (y como v = x > 0, tenes 0 < v < 1)\n\no sea el triangulo en (x,y) se transforma en el cuadrado (0,1) x (0,1) en el plano (u,v). a tu amigo seguro le quedaron cruzados los limites porque habra elegido V = Y en vez de V = X, que ahi si te queda v < u < 1 y es mas molesto',
        now() - interval '4 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 21;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u3, 'POST_COMMENTED', u7, p_id, c_id, now() - interval '4 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u5,
        'mas facil todavia para el parcial: cuando te piden una sola variable U = Y/X no hagas jacobiano con variable auxiliar, saca la acumulada F_U(u) = P(Y/X <= u) = P(Y <= u*X). dibujas la recta y = u*x adentro del triangulo, calculas el area del triangulito de abajo que es base*altura/2 = 1*u/2, multiplicas por la densidad conjunta que vale 2 y te da F_U(u) = u. derivas y listo, 30 segundos y no le erras nunca al recinto',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- EJEMPLO 5: Base de Datos (Cátedra Román) - Fechas de parcialito y TP
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u5, 'QUESTION', 'TA044',
        (SELECT id FROM professorships WHERE subject_code = 'TA044' AND name = 'Cátedra Román'),
        (SELECT id FROM topics WHERE subject_code = 'TA044' AND name = 'General'),
        'fechas de parcialitos, grupos de tp y que onda la catedra roman?',
        E'Buenas, me aceptaron el cambio de comision recien ayer y todavia no me matricularon en el campus.\nalguno que haya ido la primera clase me tira la data de cuando son los parcialitos y de cuantos es el tp? y de paso los que ya la cursaron, que tan picante es el parcial comparando con las practicas? gracias!!',
        NULL, now() - interval '6 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 22;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u5 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 1;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        E'holaa! mira en la primera clase dijeron esto:\n- el TP es de a 4 personas, usamos PostgreSQL. tiene dos entregas, la primera en la semana 6 (DER + pasaje a tablas) y la segunda en la semana 11 (triggers, stored procedures y transacciones).\n- en la semana 8 hay un parcialito practico de algebra relacional y SQL, y en la semana 13 es el parcial grande con toda la teoria (normalizacion, arboles B+, concurrencia, log).\nla catedra es un 10, seba en la practica explica recontra bien y los ejercicios que hace en el pizarron son calcados a los del parcial. practica mucho division en SQL con doble NOT EXISTS y funciones ventana que entra seguro',
        now() - interval '6 days' + interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 18;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u5, 'POST_COMMENTED', u4, p_id, c_id, now() - interval '6 days' + interval '2 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u8,
        'aprovecho el post: con una amiga somos 2 para el tp, si a vos lucas o a alguien mas le falta grupo avisen! mi mail es czaccaria@fi.uba.ar',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- EJEMPLO 6: Análisis Matemático II (Cátedra Mancilla) - 6 parciales resueltos
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u15, 'MATERIAL', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Cátedra Mancilla Aguilar'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Ecuaciones Diferenciales y Campos Conservativos'),
        '6 primeros parciales resueltos paso a paso (mancilla / maulhardt)',
        E'buenas gente, subo una carpeta de drive con 6 primeros parciales que resolvi practicando para el parcial del cuatri pasado y los fui chequeando en consulta con mendieta y centeno.\nestan todos los clasicos que toman siempre en paseo colon: hallar funcion potencial acoplada con una EDO lineal para sacar h(y), plano tangente con cauchy-dini y multiplicadores de lagrange en interseccion de cilindro con plano. ojala les sirva!',
        'EJERCICIO_RESUELTO', now() - interval '7 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/drive/folders/1am2ParcialesMancillaResueltos');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 41;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u3,
        'sos gigante lauta. el del 1c 2025 punto 2 (el de hallar f(x) para que admita potencial en un recinto simplemente conexo) lo tomaron casi igual en el recu pasado cambiando un exponente nomas',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 12;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'che en el parcial 4 ej 1b cuando evaluas el gradiente de F en el (1, -1, 2) no te tendria que dar -3 en la derivada respecto de y?? creo que te comiste un menos al derivar x^2 * y^3, igual el planteo de dini se entiende perfecto',
        now() - interval '4 days' - interval '3 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 5;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        'uh tenes razon tomi, puse (-1)^2 = -1 como un campeon jajaja. ahi subi una nota al lado del pdf en el drive aclarandolo, gracias por avisar!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 7: Sistemas Operativos (Cátedra Méndez) - while vs if en cond_wait
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u1, 'QUESTION', 'TA043',
        (SELECT id FROM professorships WHERE subject_code = 'TA043' AND name = 'Cátedra Méndez'),
        (SELECT id FROM topics WHERE subject_code = 'TA043' AND name = 'Sincronización, Semáforos y Deadlocks'),
        'por que hay que poner while y no if en el cond_wait de monitores?',
        E'en la practica de sincronizacion cuando vimos productor-consumidor con mutex y condition variables, patricio remarco mil veces que si en el parcial ponemos:\nif (cantidad == 0) pthread_cond_wait(&hay_datos, &mutex);\nesta mal y te tachan todo el ejercicio, que va con while (cantidad == 0).\npero no termino de entender por que: si el productor produce un item y tira signal, despierta a un consumidor solo, como podria pasar que cuando ese consumidor se despierta cantidad vuelva a ser 0??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 17;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'pasa por dos cosas (porque pthreads usa semantica Mesa y no Hoare):\n1) cuando el productor hace signal y suelta el mutex, el consumidor C1 que estaba durmiendo pasa a ready esperando agarrar el mutex. pero nadie te garantiza que C1 agarre el mutex primero: si justo cae otro consumidor C2 nuevo a hacer lock(&mutex), el scheduler le puede dar el lock a C2 antes que a C1. entonces C2 ve que cantidad == 1, se come el item, deja cantidad == 0 y suelta el mutex. cuando por fin entra C1 y sale del cond_wait, si tenias un if sigue de largo y lee de un buffer vacio.\n2) ademas existen los spurious wakeups (despertares espurios): por como esta hecho futex en el kernel de linux, un hilo puede despertarse del wait sin que nadie haya tirado signal.\nasi que grabatelo a fuego: siempre while (!condicion) wait()',
        now() - interval '2 days' + interval '40 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 24;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u11, p_id, c_id, now() - interval '2 days' + interval '40 minutes');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        'datazo para el parcial: siempre ponen un Verdadero/Falso de eso preguntando la diferencia entre monitor de Hoare y monitor de Mesa, con lo que te explico nico arriba ya lo tenes hecho',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 8: Modelación Numérica / Fluidos (Cátedra Re / Otero)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u3, 'QUESTION', 'CB051',
        (SELECT id FROM professorships WHERE subject_code = 'CB051' AND name = 'Cátedra Re / Otero'),
        (SELECT id FROM topics WHERE subject_code = 'CB051' AND name = 'Diferencias Finitas, Navier-Stokes y Sistemas Ralos'),
        'nos diverge la matriz del tp de flujo 2D en python + buscamos alguien de info para el grupo',
        E'buenas! somos dos de mecanica y una chica de civil haciendo el tp de simulacion de flujo en cavidad (lid-driven cavity) para Reynolds 1000.\ncuando discretizamos el termino convectivo con diferencias centradas se nos va todo al demonio y diverge a menos que pongamos una grilla gigante, pero en python con numpy nos tarda como 15 minutos cada corrida.\nalguno sabe si conviene cambiar a esquema upwind aunque meta difusion numerica o estamos armando mal el solver? y de paso si a alguien de informatica le copa sumarse al grupo para darnos una mano optimizando el codigo nos re sirve!!',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 27;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u6,
        E'hola mateo! en hidraulica nos paso lo mismo cuando el numero de Peclet de la malla (u * dx / nu) pasa de 2. con diferencias centradas te quedan coeficientes negativos en la diagonal vecina y te aparecen oscilaciones por todos lados.\nsi no quieren que el upwind de orden 1 les planche todo el vortice secundario, usen un esquema hibrido (que cambia a upwind solo en las celdas donde Peclet > 2) y armen la matriz con scipy.sparse en formato CSR usando spsolve en vez de matriz densa de numpy, a nosotros nos bajo de 12 minutos a 3 segundos literal',
        now() - interval '3 days' + interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u6 ORDER BY id LIMIT 19;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u3, 'POST_COMMENTED', u6, p_id, c_id, now() - interval '3 days' + interval '2 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        'que buen tema de tp! yo soy de informatica pero sigo el foro porque el cuatri pasado hice el tp de concurrente paralelizando mallas de fluidos. si tienen dos for anidados en python recorriendo los nodos i, j para armar o iterar gauss-seidel, importen numba y ponganle arriba @njit(parallel=True) a la funcion: se los compila a codigo maquina como si fuera C sin tocar nada y vuela. ahi te mando mail mateo por si todavia tienen lugar en el grupo!',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 15;

    -- ========================================================================
    -- EJEMPLO 9: Probabilidad y Estadística (Foro General) - Colab TCL y Markov
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u2, 'MATERIAL', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Foro General · Probabilidad y Estadística'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'TCL, Estimación y Cadenas de Markov'),
        'Colab con calculadora de distribuciones + 20 ejercicios resueltos de TCL y Markov',
        E'buenas, les dejo un google colab y el repo de github que fui armando mientras hacia las guias (sirve para perez, bello, kornblit, sosa, etc).\ntiene dos partes:\n1) un script chiquito con scipy.stats para sacar las probabilidades y cuantiles de normal, chi cuadrado, t-student, poisson, binomial y gamma sin tener que andar interpolando en la tabla de papel mientras hacen la guia.\n2) 20 ejercicios resueltos de procesos de poisson, cadenas de markov (como armar la matriz P y sacar el vector estacionario pi = pi * P sin hacer mil cuentas) y TCL con correccion por continuidad.',
        'APUNTE', now() - interval '5 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://github.com/vcorrea-fiuba/proba-fiuba-notebooks'),
        (p_id, 'https://colab.research.google.com/drive/1probaFiubaTCLMarkov2026');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 37;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u2 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 1;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u8,
        'genia total!! igual ojo para los que cursan en kornblit o bello: bajense al celu la app "Probability Distributions" (la del iconito naranja) que los profes te dejan usarla en el parcial en modo avion en vez de llevar las hojas impresas',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 9;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        'en perez tambien dejan usar la app del celu! lo que si piden que escribas en la hoja el planteo de estandarizacion P(Z <= (x - mu)/sigma) antes de poner el numerito',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 10: Gestión (Cátedra Fontela) - Velocity y recorte de alcance
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u18, 'QUESTION', 'TC017',
        (SELECT id FROM professorships WHERE subject_code = 'TC017' AND name = 'Cátedra Fontela'),
        (SELECT id FROM topics WHERE subject_code = 'TC017' AND name = 'Metodologías Ágiles'),
        'si partimos una historia a mitad del sprint por alcance, suma a la velocity o pasa como carry over?',
        E'buenas! estamos preparando la presentacion de la review del sprint para mañana y nos quedo una duda con las metricas del informe.\nteniamos una historia grande que incluia rediseñar unas tablas para un grafo y armar el feed, pero hablando con el PO decidimos acotar el alcance en este sprint a dejar el modelo analizado y poblar con datos dummy para la demo, dejando la implementacion pesada para el proximo sprint.\nen el grafico de velocity y burndown, contamos los story points de la parte que si entregamos hoy o en scrum puro cuenta 0 por no ser la historia original entera??',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 24;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'mira en las defensas con moises y marcelo schenone siempre aclaran esto: en scrum no existe el "50% hecho" si una historia queda a mitad de camino sin valor entregable (ahi si suma 0 a la velocity del sprint y pasa entera como carry-over).\nPERO si ustedes negociaron con el PO hacer un split (dividir la historia en dos historias mas chicas donde la primera tiene su propia Definition of Done cerrada, por ejemplo tener la base consistente y los datos listos para mostrar en la review, y la segunda queda en el product backlog para el sprint que viene), entonces la primera historia SI esta Done al 100% con su re-estimacion y suma a la velocity!\nexpliquen ese recorte de alcance en las slides de la demo porque les encanta que muestren como gestionaron el riesgo para llegar al sprint goal',
        now() - interval '21 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 20;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u18, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '21 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u5,
        'tal cual, a nosotros en el sprint 2 nos paso igual con el modulo de autenticacion y marcelo nos felicito por haber partido la historia a tiempo en vez de llegar a la review con todo roto sin integrar',
        now() - interval '18 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 11: Programación Concurrente (Cátedra Deymonnaz) - Rust mpsc
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u1, 'QUESTION', 'TB026',
        (SELECT id FROM professorships WHERE subject_code = 'TB026' AND name = 'Cátedra Deymonnaz'),
        (SELECT id FROM topics WHERE subject_code = 'TB026' AND name = 'Modelos de Concurrencia en Rust'),
        'el borrow checker no me deja mover el receiver de un mpsc::channel adentro de varios threads',
        E'estoy armando el pool de workers para el tp individual en rust y quiero que 4 threads consuman tareas de la misma cola. cree un mpsc::channel() pero cuando quiero clonar el Receiver (rx) para pasarselo a cada thread::spawn me dice que Receiver no implementa Clone (solo Sender es clonable).\nle mande Arc<Mutex<Receiver<Tarea>>> y compila, pero me hace ruido meter un mutex alrededor de un canal... esta bien hacer eso para la catedra o me van a matar en la correccion??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 21;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'es totalmente valido y de hecho es el patron que muestra el libro oficial de Rust (The Rust Programming Language, cap 20 cuando arman el ThreadPool del servidor web)!\nel canal de la libreria estandar se llama mpsc justamente por Multiple Producer, Single Consumer. como en la consigna del tp no nos dejan usar crates externos tipo crossbeam-channel (que si tiene mpmc), la unica forma con std de tener multiples consumidores sacando de la misma cola es envolver el rx en Arc<Mutex<mpsc::Receiver<T>>>.\nlo unico que se fijan mucho ariel y pablo al corregir es que sueltes el lock del mutex ANTES de ponerte a ejecutar la tarea pesada:\nhaces let tarea = rx.lock().unwrap().recv(); y que el MutexGuard muera ahi mismo antes de procesar la tarea, sino serializas todos los workers y te queda secuencial jajaja',
        now() - interval '2 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 26;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u11, p_id, c_id, now() - interval '2 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u14,
        'ojo con lo que dice nico al final!! si pones match rx.lock().unwrap().recv() { Ok(tarea) => procesar(tarea) ... } el temporal del MutexGuard vive durante todo el match entero hasta la llave de cierre y te bloquea a los otros 3 threads mientras corre procesar(tarea). guarda el resultado del recv() en una variable let antes del match!',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- EJEMPLO 12: Física para Informática (Cátedra Sorichetti) - Apunte Maxwell
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u16, 'MATERIAL', 'CB024',
        (SELECT id FROM professorships WHERE subject_code = 'CB024' AND name = 'Cátedra Sorichetti'),
        (SELECT id FROM topics WHERE subject_code = 'CB024' AND name = 'Ecuaciones de Maxwell, Inducción y Ondas'),
        'Apunte pasado en limpio de Ley de Faraday-Lenz, circuitos RL/RC y ecuaciones de Maxwell',
        E'holaa, les comparto mis apuntes de la segunda parte de la materia escaneados con camscanner. tienen toda la teoria que dio patricio en clase sobre induccion electromagnetica, corriente de desplazamiento de maxwell y los ejercicios tipo parcial de espira entrando en un campo magnetico variable.\ntambien agregue al final las equivalencias de unidades porque siempre me olvido que daba Weber por segundo jajaja',
        'APUNTE', now() - interval '7 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/file/d/1fisicaInfoMaxwellFaraday2026/view');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u16 ORDER BY id LIMIT 29;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        'que prolijidad por favor, se entiende mil veces mejor que mis garabatos. gracias abril!!',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 7;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'consulta medio boba, para los que cursan con matteo entra ondas electromagneticas en el 2do parcial o pasa directo para el coloquio?',
        now() - interval '4 days' - interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 3;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u16,
        '@Bautista en matteo suele entrar hasta circuitos RLC y Faraday en el parcial, ondas lo preguntan conceptual en el final/integrador!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u16 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- EJEMPLO 13: Fundamentos de Programación (Foro General) - Cátedras
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u9, 'QUESTION', 'TB021',
        (SELECT id FROM professorships WHERE subject_code = 'TB021' AND name = 'Foro General · Fundamentos de Programación'),
        (SELECT id FROM topics WHERE subject_code = 'TB021' AND name = 'General'),
        'referencias de catedras para fundamentos (essaya vs mendez vs guarna)?',
        E'buenas! termine el cbc ahora y es mi primer cuatri en la facu, no conozco a nadie todavia. tengo que elegir comision para fundamentos de programacion y me quedan bien de horario essaya, mendez y guarna.\nyo vi un poquito de python en pensamiento computacional pero casi nada. cual recomiendan para aprender bien sin morir en el intento para despues pasar a algoritmos??',
        NULL, now() - interval '5 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 31;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u9 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 2;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u14,
        E'bienvenido a fiuba bauti!! mira te resumo las 3 porque tengo amigos que cursaron en todas:\n- Essaya / Azcurra / Guarna siguen el mismo programa unificado en Python: tenes 3 parcialitos y 3 TPs (el ultimo suele ser un juego con interfaz grafica tipo Sokoban o Tetris). Te hacen escribir mucho codigo desde el dia 1, los ayudantes te corrigen estilo de codigo linea por linea y salis super afilado para cuando en Algoritmos (CB100) pasas a C con Buchwald o Juarez. Es intensa pero si llevas las entregas al dia aprobas seguro.\n- Mendez: ven C desde el principio en vez de Python. Es mucho mas tranquila en cuanto a carga de los TPs y Mariano es un copado total explicando, pero tenes que lidiar con punteros y memoria desde el primer cuatri. Si despues vas a hacer Algoritmos en la catedra Mendez te re conviene seguir esa linea; si en Algoritmos queres ir a Buchwald te conviene mil veces hacer Essaya o Guarna para acostumbrarte al ritmo de entregas y RPL.',
        now() - interval '5 days' + interval '3 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 28;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u9, 'POST_COMMENTED', u14, p_id, c_id, now() - interval '5 days' + interval '3 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u12,
        'confirmo lo de guarna! pablo explica con una paciencia infinita para los que venimos del cbc sin saber programar nada, anotate ahi de cabeza',
        now() - interval '4 days' - interval '5 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u12 ORDER BY id LIMIT 9;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'anotate en cualquiera si al final aprendes todo por youtube con midudev o haciendo leetcode',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 2;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'DISLIKE' FROM users WHERE id <> u1 AND id NOT IN (SELECT user_id FROM comment_ratings WHERE comment_id = c_id) ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 14: Organización del Computador (Cátedra Volpi) - RISC-V ra
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u8, 'QUESTION', 'TB023',
        (SELECT id FROM professorships WHERE subject_code = 'TB023' AND name = 'Cátedra Volpi'),
        (SELECT id FROM topics WHERE subject_code = 'TB023' AND name = 'Assembler RISC-V y Convención de Llamada'),
        'en RISC-V hace falta guardar ra en el stack si mi funcion no llama a ninguna otra?',
        E'estoy haciendo los ejercicios de subrutinas en assembler RISC-V para el parcial y veo que en algunos resueltos al principio hacen:\naddi sp, sp, -16\nsw ra, 12(sp)\npero en otros ni tocan el sp. si mi funcion es una funcion hoja (no tiene ningun jal adentro), me bajan puntos si no guardo ra en el stack o al reves me bajan por guardarlo al cohete??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 16;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        E'en una funcion hoja (leaf procedure) NO hace falta guardar ra en el stack porque nadie te lo va a pisar! de hecho en los parciales de volpi y de benitez a veces te ponen como restriccion "sin realizar accesos innecesarios a memoria", y si armas stack frame para guardar ra en una funcion hoja que solo usa registros temporales (t0..t6) y argumentos (a0..a7) te descuentan puntos por hacer sw/lw de mas.\n\nahora: si tu funcion es recursiva o llama a otra funcion con jal, o si necesitas usar algun registro salvado (s0..s11), ahi SI o SI tenes que restar al sp (acordate que en RISC-V el sp siempre se mantiene alineado a multiplos de 16 bytes por convencion ABI!) y guardar ra y los sX que toques.',
        now() - interval '2 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 22;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u8, 'POST_COMMENTED', u17, p_id, c_id, now() - interval '2 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        'ojo con eso que tiro ramiro del alineamiento a 16 bytes: aunque solo tengas que guardar ra (que ocupa 4 bytes en RV32 o 8 en RV64), en varias comisiones te piden que hagas addi sp, sp, -16 igual para respetar la convencion estandar. preguntale al ayudante de tu mesa antes de entregar por las dudas',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- EJEMPLO 15: Paradigmas de Programación (Cátedra Sánchez) - Reduce
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u18, 'QUESTION', 'TB025',
        (SELECT id FROM professorships WHERE subject_code = 'TB025' AND name = 'Cátedra Sánchez'),
        (SELECT id FROM topics WHERE subject_code = 'TB025' AND name = 'Programación Funcional (Inmutabilidad, Map, Filter, Reduce)'),
        'como evitar usar recursividad explicita cuando necesito acumular dos cosas a la vez en funcional?',
        E'buenas! me rebotaron la preentrega del tp de funcional porque en una funcion use recursion con loop / recur para ir llevando un contador y un mapa acumulado al mismo tiempo, y el corrector me puso "resolver con funciones de orden superior (map/filter/reduce) sin recursion explicita".\nsi reduce recibe una funcion de dos parametros (fn [acum elem] ...) como hago para devolver dos valores distintos en el acumulador sin usar variables mutables??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'el acumulador de reduce puede ser cualquier estructura inmutable! no tiene por que ser un numero solo.\npodes pasar como valor inicial del reduce un vector de dos elementos [0 {}] o un mapa {:contador 0 :resultado {}} y usar destructuring en los parametros de la funcion anonima:\n(reduce (fn [[cont mapa] elem] [(inc cont) (assoc mapa elem cont)]) [0 {}] coleccion)\ny si encima lo que querias hacer era simplemente tener el indice mientras recorres, chusmea (map-indexed vector coleccion) que ya te devuelve los pares [indice elemento] servidos en bandeja y no tenes ni que llevar el contador a mano!',
        now() - interval '3 days' + interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 19;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u18, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '3 days' + interval '2 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u18,
        'no sabia que existia map-indexed!! me quedo en una sola linea con eso e into {}, gracias valen sos lo mas',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 16: Redes (Cátedra Álvarez Hamelin) - Wireshark y TCP
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u11, 'MATERIAL', 'TA048',
        (SELECT id FROM professorships WHERE subject_code = 'TA048' AND name = 'Cátedra Álvarez Hamelin'),
        (SELECT id FROM topics WHERE subject_code = 'TA048' AND name = 'Capa de Transporte (TCP / UDP) y Ruteo IP'),
        'Machete de filtros de Wireshark + Resumen de TCP (Tahoe, Reno, ventana deslizante y fragmentacion IP)',
        E'gente les dejo un repo donde subi los graficos de control de congestion de TCP (slow start, congestion avoidance, fast retransmit y fast recovery diferenciando bien TCP Tahoe vs TCP Reno que siempre entra un ejercicio de graficar cwnd en funcion de los RTT) y un txt con todos los filtros de wireshark y comandos de mininet/ip route para el laboratorio.\nfijense que en el ej de fragmentacion IP de la guia hay una trampa porque el offset se mide en bloques de 8 bytes y hay que restar los 20 bytes del header IP antes de dividir!',
        'RESUMEN', now() - interval '4 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://github.com/nzulaica-fiuba/redes-tcp-wireshark-apuntes');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 35;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        'clave lo del offset de fragmentacion dividido 8, en el parcialito del cuatri pasado caimos la mitad del aula con eso porque daba con coma si no elegias un multiplo de 8 para los datos del primer fragmento',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 11;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        'gracias nico!! el cuadro comparativo de cuando baja ssthresh a la mitad y cwnd a 1 MSS vs cuando baja cwnd = ssthresh por 3 ACKs duplicados esta buenisimo',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- EJEMPLO 17: Ingeniería de Software I (Cátedra Villagra) - Modelo de Dominio
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u12, 'QUESTION', 'TA046',
        (SELECT id FROM professorships WHERE subject_code = 'TA046' AND name = 'Cátedra Villagra'),
        (SELECT id FROM topics WHERE subject_code = 'TA046' AND name = 'Análisis Orientado a Objetos y UML'),
        'en el modelo de dominio conceptual van metodos o claves foraneas??',
        E'buenas, estamos cerrando la entrega 1 del tp y en el grupo nos estamos peleando por el diagrama del modelo de dominio.\nuno de los chicos le puso id_cliente: int a la clase Pedido y metodos tipo calcularTotal(), pero para mi eso iba recien en el diagrama de clases de diseño y en el modelo de dominio solo iban atributos conceptuales sin tipos de programacion. como lo corrigen en villagra??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u12 ORDER BY id LIMIT 14;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u14,
        E'tenes razon vos rocio! saquenle ya mismo los id_xxx y los metodos al modelo de dominio porque en villagra te lo rebotan directo si parece un DER de base de datos o un diagrama de clases de software.\nen el modelo de dominio (siguiendo a Larman):\n- son conceptos del mundo del problema, NO clases de software, asi que la tercera cajita de metodos va vacia (o directamente dibujan las cajas con 2 compartimentos: nombre y atributos).\n- la relacion entre Pedido y Cliente ya esta representada por la linea de asociacion con su multiplicidad (1 a *), ponerle un atributo id_cliente adentro de Pedido es duplicar la asociacion como si fueran tablas SQL y es el error nro 1 que marcan en las correcciones.',
        now() - interval '3 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 17;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u12, 'POST_COMMENTED', u14, p_id, c_id, now() - interval '3 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u18,
        'tampoco pongan clases tipo "ControladorVenta" o "BaseDeDatos" en el modelo de dominio! solo cosas del negocio real',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 18: Análisis Matemático III (Foro General) - Residuos y Laplace
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u7, 'MATERIAL', 'CB005',
        (SELECT id FROM professorships WHERE subject_code = 'CB005' AND name = 'Foro General · Análisis Matemático III'),
        (SELECT id FROM topics WHERE subject_code = 'CB005' AND name = 'Variable Compleja, Series de Laurent y Residuos'),
        'Ejercicios resueltos de integrales reales por Teorema de los Residuos y Transformada Z / Laplace',
        E'buenas, como vi que casi no hay material subido de analisis III les paso un pdf con 18 ejercicios resueltos de las guias de murmis y de gonzalez.\nexplique bien paso a paso como elegir el contorno (la semicircunferencia superior o el contorno con muesca cuando tenes un polo simple justo sobre el eje real usando el lema de las indentaciones) y como clasificar singularidades aisladas (evitable, polo de orden m o esencial) sin tener que desarrollar toda la serie de laurent entera cuando no te la piden.',
        'EJERCICIO_RESUELTO', now() - interval '6 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/file/d/1am3ResiduosLaplaceFiuba2026/view');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 33;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        'uhh franco te pasaste, en electricista e ingenieria electronica necesitamos esto como el agua y nunca nadie sube nada de AM3. el truco para sacar el residuo de un cociente P(z)/Q(z) como P(z0)/Q''(z0) cuando es un cero simple de Q ahorra media hora de cuentas',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 10;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u10,
        'gracias!! la parte de antitransformada de laplace usando residuos al final me re sirvio para control de procesos tambien',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u10 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 19: Ciencia de Datos (Cátedra Martinelli) - Data Leakage en Kaggle
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u4, 'QUESTION', 'TA047',
        (SELECT id FROM professorships WHERE subject_code = 'TA047' AND name = 'Cátedra Martinelli'),
        (SELECT id FROM topics WHERE subject_code = 'TA047' AND name = 'Validación Cruzada, Feature Engineering y Modelos de Ensamble'),
        'nos da 0.99 de AUC-ROC en validacion local con XGBoost pero en el leaderboard de Kaggle nos cae a 0.64',
        E'buenas! estamos con la competencia de kaggle del tp2 y nos esta pasando algo rarisimo. armamos un par de features de target encoding sobre las columnas categoricas y llenamos los nulos con el promedio, despues hicimos train_test_split y GridSearchCV con XGBoost y en validacion nos da 0.99 de ROC AUC, pero cuando subimos el csv de predicciones de test a kaggle nos da 0.64 (peor que el baseline).\ncomo puede haber tanta diferencia??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'tienen un data leakage gigante por hacer el target encoding y la imputacion de nulos ANTES del train_test_split!!\nsi calculas el promedio del target por categoria sobre todo el dataset entero y recien despues separas en train y val, las filas de validacion ya tienen filtrada adentro la informacion de su propio target (y en el GridSearchCV pasa lo mismo entre los folds si no metes el preprocesamiento adentro de un Pipeline de scikit-learn).\nademas si una categoria tiene pocas apariciones, el modelo memoriza el promedio exacto de esa fila y por eso te clava 0.99 en local y se destruye en el set de test de kaggle.\nhagan primero el split, metan el TargetEncoder (con smoothing!) y el SimpleImputer adentro de un sklearn.pipeline.Pipeline y pasenle ese pipeline entero al GridSearchCV, van a ver que el score local baja a ~0.82 pero en kaggle les sube un monton',
        now() - interval '2 days' + interval '35 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 27;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u4, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '2 days' + interval '35 minutes');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        'fijense tambien si el dataset tiene una columna de fecha! si en el test de kaggle estan prediciendo el ultimo mes futuro pero ustedes hicieron un split aleatorio comun en vez de un split temporal (TimeSeriesSplit), estan entrenando con datos del futuro para predecir el pasado',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- EJEMPLO 20: Álgebra Lineal (Foro General) - Autovalores de matriz 3x3
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u10, 'QUESTION', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Foro General · Álgebra Lineal'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Autovalores, Autovectores y Diagonalización'),
        'si una matriz real de 3x3 tiene determinante negativo, puede no tener ningun autovalor real??',
        E'estoy practicando los verdadero o falso de final y hay uno que dice: "Sea A en R^(3x3) tal que det(A) = -5. Entonces A es diagonalizable en R".\nyo se que es falso porque puede tener autovalores complejos o multiplicidad geometrica menor a la algebraica, pero mi duda es: para armar un contraejemplo, puedo poner una matriz de 3x3 que tenga los 3 autovalores complejos y ninguno real?? o si o si tiene que tener al menos uno real?',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u10 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        E'si o si tiene al menos un autovalor real (y encima negativo)!\npensalo asi: como A es de 3x3 con coeficientes reales, su polinomio caracteristico tiene grado 3 (impar) y coeficientes reales. las raices complejas de un polinomio real vienen siempre de a pares conjugados (a + bi y a - bi), asi que nunca podes tener 3 complejas: o tenes 3 reales, o tenes 2 complejas conjugadas y 1 real.\ny como det(A) = lambda_1 * lambda_2 * lambda_3 = -5 < 0, y el producto de dos complejos conjugados da (a^2 + b^2) > 0, el autovalor real que queda suelto tiene que ser negativo si o si.\n\npara armar el contraejemplo bien facil de que NO es diagonalizable en R, ponete una matriz triangular con tres autovalores reales (por ejemplo -5, 1 y 1 en la diagonal) y metele un 1 arriba del segundo 1 para que el autovalor 1 tenga multiplicidad algebraica 2 pero geometrica 1:\n[-5  0  0]\n[ 0  1  1]\n[ 0  0  1]\nesa tiene det = -5 y no es diagonalizable!',
        now() - interval '22 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 22;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u10, 'POST_COMMENTED', u7, p_id, c_id, now() - interval '22 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u6,
        'otro contraejemplo re lindo usando una rotacion en R2 es poner en el bloque de arriba a la izquierda la rotacion de 90 grados [0 -1; 1 0] (que no tiene autovalores reales porque su polinomio es lambda^2 + 1) y abajo a la derecha el -5. tiene det = 1 * (-5) = -5 y no es diagonalizable en R porque le faltan autovalores reales',
        now() - interval '20 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u6 ORDER BY id LIMIT 8;

END $$;
