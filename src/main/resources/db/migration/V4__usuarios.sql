CREATE TABLE app_user (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username VARCHAR(50) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_app_user_role CHECK (role IN ('ADMIN', 'OPERATOR'))
);

CREATE UNIQUE INDEX uk_app_user_username_lower ON app_user (lower(username));

-- Nota de diseño: la tabla se llama app_user porque "user" es una palabra reservada
-- de PostgreSQL y obligaría a escribirla siempre entre comillas.
