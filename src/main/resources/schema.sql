CREATE TABLE clinics (
    id VARCHAR(36) PRIMARY KEY,
    slug VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(160) NOT NULL,
    address VARCHAR(300) NOT NULL,
    phone VARCHAR(40) NOT NULL,
    timezone VARCHAR(80) NOT NULL,
    accent_color VARCHAR(7) NOT NULL,
    description VARCHAR(500) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE services (
    id VARCHAR(36) PRIMARY KEY,
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    name VARCHAR(160) NOT NULL,
    duration_minutes INTEGER NOT NULL,
    buffer_minutes INTEGER NOT NULL,
    fee DECIMAL(10, 2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (clinic_id, id)
);

CREATE TABLE providers (
    id VARCHAR(36) PRIMARY KEY,
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    display_name VARCHAR(160) NOT NULL,
    role_name VARCHAR(100) NOT NULL,
    specialty VARCHAR(160) NOT NULL,
    bookable BOOLEAN NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (clinic_id, id)
);

CREATE TABLE provider_services (
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    provider_id VARCHAR(36) NOT NULL,
    service_id VARCHAR(36) NOT NULL,
    PRIMARY KEY (clinic_id, provider_id, service_id),
    FOREIGN KEY (clinic_id, provider_id) REFERENCES providers(clinic_id, id),
    FOREIGN KEY (clinic_id, service_id) REFERENCES services(clinic_id, id)
);

CREATE TABLE shifts (
    id VARCHAR(36) PRIMARY KEY,
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    provider_id VARCHAR(36) NOT NULL,
    shift_date DATE NOT NULL,
    starts_at TIME NOT NULL,
    ends_at TIME NOT NULL,
    break_starts_at TIME,
    break_ends_at TIME,
    FOREIGN KEY (clinic_id, provider_id) REFERENCES providers(clinic_id, id)
);

CREATE TABLE patients (
    id VARCHAR(36) PRIMARY KEY,
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    full_name VARCHAR(160) NOT NULL,
    phone VARCHAR(40) NOT NULL,
    email VARCHAR(254),
    sms_consent BOOLEAN NOT NULL,
    no_show_count INTEGER NOT NULL DEFAULT 0,
    UNIQUE (clinic_id, id)
);

CREATE TABLE appointments (
    id VARCHAR(36) PRIMARY KEY,
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    provider_id VARCHAR(36) NOT NULL,
    service_id VARCHAR(36) NOT NULL,
    patient_id VARCHAR(36) NOT NULL,
    starts_epoch_ms BIGINT NOT NULL,
    ends_epoch_ms BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    manage_token VARCHAR(64) NOT NULL UNIQUE,
    token_expires_epoch_ms BIGINT NOT NULL,
    cancel_reason VARCHAR(200),
    created_epoch_ms BIGINT NOT NULL,
    UNIQUE (clinic_id, id),
    FOREIGN KEY (clinic_id, provider_id) REFERENCES providers(clinic_id, id),
    FOREIGN KEY (clinic_id, service_id) REFERENCES services(clinic_id, id),
    FOREIGN KEY (clinic_id, patient_id) REFERENCES patients(clinic_id, id)
);

CREATE TABLE messages (
    id VARCHAR(36) PRIMARY KEY,
    clinic_id VARCHAR(36) NOT NULL REFERENCES clinics(id),
    appointment_id VARCHAR(36) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    recipient VARCHAR(254) NOT NULL,
    body VARCHAR(2000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_epoch_ms BIGINT NOT NULL,
    FOREIGN KEY (clinic_id, appointment_id) REFERENCES appointments(clinic_id, id)
);

CREATE INDEX idx_shifts_clinic_date_provider ON shifts(clinic_id, shift_date, provider_id);
CREATE INDEX idx_appointments_clinic_provider_start ON appointments(clinic_id, provider_id, starts_epoch_ms);
CREATE INDEX idx_appointments_manage_token ON appointments(manage_token);
