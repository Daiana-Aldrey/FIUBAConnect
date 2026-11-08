-- Agrega la tabla post_files para almacenar los metadatos de los archivos y documentos subidos al foro.
-- Los archivos físicos se almacenan de forma desacoplada en el servicio de Object Storage (MinIO / S3), mientras que esta tabla conserva la ruta interna
-- La eliminación de un post borra automáticamente en cascada los
-- metadatos de sus adjuntos asociados.


CREATE TABLE post_files (
    id          BIGSERIAL PRIMARY KEY,
    post_id     BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    file_name   VARCHAR(255) NOT NULL,           
    -- Key en MinIO (ej: "posts/105/a9f1-4b2c.webp")
    file_path   VARCHAR(500) NOT NULL,           
    -- Ej: "image/webp", "application/pdf"
    mime_type   VARCHAR(100) NOT NULL,           
    size_bytes  BIGINT NOT NULL,               
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Índice para optimizar la carga de adjuntos al listar o ver un post
CREATE INDEX idx_post_files_post_id ON post_files (post_id);