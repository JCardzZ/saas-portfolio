-- Copiloto de búsqueda de empleo (privado del administrador): ofertas pegadas y su evaluación de
-- encaje con la trayectoria. Lleva tenant_id desde el inicio (Shared Database, Discriminator Column).
-- content_hash es la huella del texto normalizado: la misma oferta no se captura dos veces.
-- Las listas (requisitos, coincidencias, carencias, avisos) se guardan como JSON en texto.
CREATE TABLE job_offers (
    id                VARCHAR(64) PRIMARY KEY,
    tenant_id         VARCHAR(36) NOT NULL DEFAULT 'default-tenant',
    source_url        VARCHAR(2048),
    description       TEXT NOT NULL,
    content_hash      VARCHAR(64) NOT NULL,
    title             VARCHAR(160) NOT NULL,
    company           VARCHAR(120),
    location          VARCHAR(120),
    work_mode         VARCHAR(16) NOT NULL,
    salary            VARCHAR(120),
    language          VARCHAR(8),
    requirements_json TEXT NOT NULL,
    fit_score         INTEGER NOT NULL CHECK (fit_score BETWEEN 0 AND 100),
    fit_summary       TEXT NOT NULL,
    matched_json      TEXT NOT NULL,
    gaps_json         TEXT NOT NULL,
    red_flags_json    TEXT NOT NULL,
    status            VARCHAR(16) NOT NULL DEFAULT 'NEW',
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_job_offers_tenant_hash UNIQUE (tenant_id, content_hash)
);

CREATE INDEX idx_job_offers_tenant_created ON job_offers (tenant_id, created_at DESC);
