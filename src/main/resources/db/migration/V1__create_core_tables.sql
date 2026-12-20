-- ==========================================
-- 1. USERS & AUTHENTICATION
-- ==========================================
CREATE TABLE users
(
    id                 TEXT PRIMARY KEY NOT NULL,
    login              TEXT UNIQUE      NOT NULL,
    password           TEXT             NOT NULL,
    name               VARCHAR(150)     NOT NULL,
    phone              VARCHAR(20),
    role               VARCHAR(32)      NOT NULL,
    google_id          TEXT UNIQUE,
    is_active          BOOLEAN          NOT NULL DEFAULT TRUE,
    tutorial_completed BOOLEAN          NOT NULL DEFAULT FALSE,
    email_verified     BOOLEAN          NOT NULL DEFAULT FALSE,
    deleted_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMPTZ,
    created_by         VARCHAR(255),
    updated_by         VARCHAR(255)
);

CREATE INDEX idx_users_is_active ON users (is_active);

CREATE TABLE refresh_tokens
(
    id         TEXT PRIMARY KEY NOT NULL,
    token_hash VARCHAR(64)      NOT NULL UNIQUE,
    user_id    TEXT             NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ      NOT NULL,
    revoked    BOOLEAN          NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);

CREATE TABLE lgpd_consents
(
    id           TEXT PRIMARY KEY NOT NULL,
    user_id      TEXT             NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    term_version VARCHAR(20)      NOT NULL,
    ip_address   VARCHAR(45),
    user_agent   TEXT,
    created_at   TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_lgpd_consents_user_id ON lgpd_consents (user_id);

CREATE TABLE verification_codes
(
    id         TEXT PRIMARY KEY NOT NULL,
    user_id    TEXT             NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type       VARCHAR(32)      NOT NULL,
    code_hash  VARCHAR(64)      NOT NULL,
    attempts   INTEGER          NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ      NOT NULL,
    used       BOOLEAN          NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_verification_codes_user_type_used ON verification_codes (user_id, type, used);
CREATE INDEX idx_verification_codes_expires_at ON verification_codes (expires_at);

-- ==========================================
-- 2. BUSINESSES (TENANTS)
-- ==========================================
CREATE TABLE businesses
(
    id                       TEXT PRIMARY KEY NOT NULL,
    user_id                  TEXT             NOT NULL UNIQUE REFERENCES users (id) ON DELETE RESTRICT,
    name                     VARCHAR(150)     NOT NULL,
    slug                     VARCHAR(100)     NOT NULL UNIQUE,
    cpf_cnpj                 VARCHAR(14)      NOT NULL,
    postal_code              CHAR(8),
    city                     VARCHAR(100)     NOT NULL,
    state                    CHAR(2)          NOT NULL,
    latitude                 NUMERIC(9, 6),
    longitude                NUMERIC(9, 6),
    service_radius_km        INTEGER, -- NULL = full served cities; set = max km radius from business
    timezone                 VARCHAR(64)      NOT NULL DEFAULT 'America/Sao_Paulo',
    visit_duration_minutes   INTEGER          NOT NULL DEFAULT 60,
    reservation_hold_minutes INTEGER          NOT NULL DEFAULT 30,
    buffer_minutes           INTEGER          NOT NULL DEFAULT 0,
    warranty_default_days    INTEGER          NOT NULL DEFAULT 90,
    warranty_terms           TEXT,
    is_active                BOOLEAN          NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at               TIMESTAMPTZ,
    created_by               VARCHAR(255),
    updated_by               VARCHAR(255)
);

-- ==========================================
-- 3. TEAM MEMBERS & GRANULAR PERMISSIONS
-- ==========================================
CREATE TABLE team_members
(
    id               TEXT PRIMARY KEY NOT NULL,
    business_id      TEXT             NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    user_id          TEXT             NOT NULL UNIQUE REFERENCES users (id) ON DELETE RESTRICT,
    role             VARCHAR(32)      NOT NULL, -- OWNER, ATTENDANT, TECHNICIAN
    base_postal_code CHAR(8),
    base_latitude    NUMERIC(9, 6),
    base_longitude   NUMERIC(9, 6),
    is_active        BOOLEAN          NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMPTZ,
    created_by       VARCHAR(255),
    updated_by       VARCHAR(255)
);

CREATE INDEX idx_team_members_business_id ON team_members (business_id);
CREATE INDEX idx_team_members_business_role_active ON team_members (business_id, role, is_active);

CREATE TABLE team_member_permissions
(
    team_member_id TEXT        NOT NULL REFERENCES team_members (id) ON DELETE CASCADE,
    permission     VARCHAR(64) NOT NULL,
    PRIMARY KEY (team_member_id, permission)
);

-- ==========================================
-- 4. WORKING HOURS & SERVICE AREAS (CITY/UF)
-- ==========================================
CREATE TABLE business_working_hours
(
    id               TEXT PRIMARY KEY NOT NULL,
    business_id      TEXT             NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    day_of_week      VARCHAR(16)      NOT NULL, -- MONDAY .. SUNDAY
    is_active        BOOLEAN          NOT NULL DEFAULT FALSE,
    start_time       TIME,
    end_time         TIME,
    break_start_time TIME,
    break_end_time   TIME,
    created_at       TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMPTZ,
    created_by       VARCHAR(255),
    updated_by       VARCHAR(255),
    CONSTRAINT uq_business_working_hours_day UNIQUE (business_id, day_of_week)
);

CREATE INDEX idx_business_working_hours_business_id ON business_working_hours (business_id);

CREATE TABLE business_service_areas
(
    id              TEXT PRIMARY KEY NOT NULL,
    business_id     TEXT             NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    city            VARCHAR(100)     NOT NULL,
    city_normalized VARCHAR(100)     NOT NULL,
    state           CHAR(2)          NOT NULL,
    is_active       BOOLEAN          NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ,
    created_by      VARCHAR(255),
    updated_by      VARCHAR(255),
    CONSTRAINT uq_business_service_areas_city UNIQUE (business_id, state, city_normalized)
);

CREATE INDEX idx_business_service_areas_lookup
    ON business_service_areas (business_id, is_active, state, city_normalized);