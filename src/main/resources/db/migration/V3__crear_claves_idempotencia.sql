CREATE TABLE idempotency_requests (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    request_fingerprint VARCHAR(64) NOT NULL,
    response_status INTEGER,
    response_location VARCHAR(512),
    response_alumno_id BIGINT,
    response_matricula VARCHAR(30),
    response_nombre VARCHAR(120),
    response_correo VARCHAR(160),
    response_estatus VARCHAR(20),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_idempotency_response_complete CHECK (
        (response_status IS NULL AND response_location IS NULL AND response_alumno_id IS NULL
            AND response_matricula IS NULL AND response_nombre IS NULL AND response_correo IS NULL
            AND response_estatus IS NULL)
        OR
        (response_status = 201 AND response_location IS NOT NULL AND response_alumno_id IS NOT NULL
            AND response_matricula IS NOT NULL AND response_nombre IS NOT NULL AND response_correo IS NOT NULL
            AND response_estatus IS NOT NULL)
    )
);
