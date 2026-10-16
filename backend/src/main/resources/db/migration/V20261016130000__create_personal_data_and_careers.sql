CREATE TABLE departments (
    code        VARCHAR(2)   PRIMARY KEY,
    name        VARCHAR(100) NOT NULL
);

INSERT INTO departments (code, name) VALUES
    ('61', 'Departamento de Matemática'),
    ('81', 'Departamento de Matemática'),
    ('62', 'Departamento de Física'),
    ('82', 'Departamento de Física'),
    ('63', 'Departamento de Química'),
    ('83', 'Departamento de Química'),
    ('66', 'Departamento de Electrónica'),
    ('86', 'Departamento de Electrónica'),
    ('71', 'Departamento de Gestión / Computación / Áreas Técnicas'),
    ('91', 'Departamento de Gestión / Computación / Áreas Técnicas'),
    ('75', 'Departamento de Computación (Software e Informática)'),
    ('95', 'Departamento de Computación (Software e Informática)');

CREATE TABLE careers (
    code            VARCHAR(3)   PRIMARY KEY,
    name            VARCHAR(150) NOT NULL UNIQUE,
    department_code VARCHAR(2)   NOT NULL REFERENCES departments(code)
);

INSERT INTO careers (code, name, department_code) VALUES
    ('018', 'Licenciatura en Análisis de Sistemas', '75'),
    ('020', 'Ingeniería Civil', '71'),
    ('021', 'Ingeniería de Alimentos', '63'),
    ('022', 'Ingeniería Electricista / en Energía Eléctrica', '66'),
    ('023', 'Ingeniería Electrónica', '66'),
    ('024', 'Ingeniería en Agrimensura', '71'),
    ('025', 'Ingeniería Industrial', '71'),
    ('026', 'Ingeniería Mecánica', '71'),
    ('027', 'Ingeniería Naval y Mecánica', '71'),
    ('028', 'Ingeniería Química', '63'),
    ('035', 'Ingeniería en Petróleo', '71'),
    ('036', 'Ingeniería en Informática', '75'),
    ('090', 'Bioingeniería', '63');


CREATE TABLE personal_data (
    id                  BIGSERIAL PRIMARY KEY,
    user_id             BIGINT       NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    institutional_email VARCHAR(255) NOT NULL UNIQUE,
    padron              VARCHAR(30),
    first_name          VARCHAR(30),
    last_name           VARCHAR(30),
    career_code         VARCHAR(3) REFERENCES careers(code),
    phone               VARCHAR(30),
    bio                 VARCHAR(300)
);

INSERT INTO personal_data (user_id, institutional_email, first_name, last_name, phone, bio)
SELECT id, email, LEFT(first_name, 30), LEFT(last_name, 30), phone, bio
FROM users;

CREATE TABLE social_networks (
    id               BIGSERIAL PRIMARY KEY,
    personal_data_id BIGINT       NOT NULL REFERENCES personal_data(id) ON DELETE CASCADE,
    name             VARCHAR(50)  NOT NULL,
    url              VARCHAR(500) NOT NULL
);

ALTER TABLE users
    DROP COLUMN email,
    DROP COLUMN first_name,
    DROP COLUMN last_name,
    DROP COLUMN career,
    DROP COLUMN phone,
    DROP COLUMN bio;
