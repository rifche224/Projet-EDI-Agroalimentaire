-- DB Schema EDI per Spec v2
-- PostgreSQL compatible, SQLAlchemy migratable

CREATE TABLE IF NOT EXISTS messages_edi (
    id SERIAL PRIMARY KEY,
    direction VARCHAR(3) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    message_type VARCHAR(10) NOT NULL, -- ORDERS, ORDRSP, DESADV
    num_cmd VARCHAR(50) NOT NULL,
    gln_emetteur VARCHAR(20) NOT NULL,
    gln_recepteur VARCHAR(20) NOT NULL,
    statut VARCHAR(20), -- ACCEPTE, REJETE, PARTIEL
    payload_raw TEXT NOT NULL,
    hash_sha256 VARCHAR(64) NOT NULL,
    created_at TIMESTAMP DEFAULT NOW(),
    processed_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS lignes_commande (
    id SERIAL PRIMARY KEY,
    message_id INTEGER REFERENCES messages_edi(id) ON DELETE CASCADE,
    num_ligne INTEGER NOT NULL,
    gtin VARCHAR(20) NOT NULL,
    qte_commandee INTEGER NOT NULL,
    qte_acceptee INTEGER,
    prix_unitaire NUMERIC(10,2),
    statut_ligne VARCHAR(10) -- ACCEPTEE, REJETEE
);

CREATE TABLE IF NOT EXISTS erreurs_validation (
    id SERIAL PRIMARY KEY,
    message_id INTEGER REFERENCES messages_edi(id) ON DELETE CASCADE,
    code_erreur VARCHAR(10) NOT NULL, -- ERR-001 etc
    segment_fautif VARCHAR(50),
    description TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS audit_log (
    id SERIAL PRIMARY KEY,
    message_id INTEGER REFERENCES messages_edi(id),
    event_type VARCHAR(50),
    details JSONB,
    timestamp TIMESTAMP DEFAULT NOW()
);

-- Indexes for perf
CREATE INDEX idx_messages_num_cmd ON messages_edi(num_cmd);
CREATE INDEX idx_messages_type ON messages_edi(message_type);
CREATE INDEX idx_lignes_gtin ON lignes_commande(gtin);

-- Grant
GRANT ALL ON ALL TABLES IN SCHEMA public TO edi_user;

