-- AI CHATBOT | PostgreSQL schema | MVP single-store
-- Based on "Đặc tả Bài Toán", version 2.0 (30/10/2026), Chapter 7.
-- Target: PostgreSQL 15+. Execute in an existing EMPTY database.
-- Works as a Flyway V1 migration. No DROP/CASCADE operations.
-- IDs use gen_random_uuid() (built into modern PostgreSQL).
-- Timestamp columns are timestamptz; display timezone is an application concern.

-- 1. Guest sessions ----------------------------------------------------------
CREATE TABLE customer_sessions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    public_token_hash   VARCHAR(128) NOT NULL UNIQUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_customer_sessions_token_hash
        CHECK (public_token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_customer_sessions_expiry
        CHECK (expires_at > created_at)
);

-- 2. Staff and admins --------------------------------------------------------
CREATE TABLE staff_users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    role            VARCHAR(20) NOT NULL,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_staff_users_email CHECK (email = BTRIM(email) AND email <> ''),
    CONSTRAINT ck_staff_users_password_hash CHECK (BTRIM(password_hash) <> ''),
    CONSTRAINT ck_staff_users_role CHECK (role IN ('STAFF', 'ADMIN'))
);
-- Case-insensitive email uniqueness; application should also lowercase emails.
CREATE UNIQUE INDEX uq_staff_users_email_ci ON staff_users (LOWER(email));

-- 3. Conversation state ------------------------------------------------------
CREATE TABLE conversations (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_session_id  UUID NOT NULL REFERENCES customer_sessions(id) ON DELETE RESTRICT,
    assigned_staff_id    UUID REFERENCES staff_users(id) ON DELETE RESTRICT,
    status               VARCHAR(24) NOT NULL DEFAULT 'BOT_ACTIVE',
    last_message_seq     BIGINT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_conversations_status CHECK (
        status IN ('BOT_ACTIVE', 'WAITING_AGENT', 'AGENT_ACTIVE', 'CLOSED')
    ),
    CONSTRAINT ck_conversations_seq CHECK (last_message_seq >= 0),
    -- An agent is required ONLY when AGENT_ACTIVE. CLOSED may retain the former assignee.
    CONSTRAINT ck_conversations_assignee CHECK (
        (status = 'AGENT_ACTIVE' AND assigned_staff_id IS NOT NULL)
        OR (status IN ('BOT_ACTIVE', 'WAITING_AGENT') AND assigned_staff_id IS NULL)
        OR status = 'CLOSED'
    ),
    CONSTRAINT ck_conversations_dates CHECK (updated_at >= created_at)
);
CREATE INDEX ix_conversations_status_updated
    ON conversations (status, updated_at DESC);
CREATE INDEX ix_conversations_session_created
    ON conversations (customer_session_id, created_at DESC);

-- 4. Durable messages --------------------------------------------------------
CREATE TABLE messages (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id        UUID NOT NULL REFERENCES conversations(id) ON DELETE RESTRICT,
    replied_to_message_id  UUID,
    client_message_id      UUID NOT NULL,
    sequence_no            BIGINT NOT NULL,
    sender_type            VARCHAR(16) NOT NULL,
    sender_staff_user_id   UUID REFERENCES staff_users(id) ON DELETE RESTRICT,
    content                TEXT NOT NULL,
    -- SHA-256 over the canonical customer-request payload. Supports retry checks.
    request_payload_hash   CHAR(64),
    created_at             TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_messages_conversation_seq UNIQUE (conversation_id, sequence_no),
    CONSTRAINT uq_messages_conversation_client UNIQUE (conversation_id, client_message_id),
    -- Required so a self-FK can enforce that replied-to messages belong to SAME conversation.
    CONSTRAINT uq_messages_conversation_id UNIQUE (conversation_id, id),
    CONSTRAINT ck_messages_seq CHECK (sequence_no > 0),
    CONSTRAINT ck_messages_sender CHECK (
        sender_type IN ('CUSTOMER', 'BOT', 'STAFF', 'SYSTEM')
    ),
    CONSTRAINT ck_messages_staff_attribution CHECK (
        (sender_type = 'STAFF' AND sender_staff_user_id IS NOT NULL)
        OR (sender_type <> 'STAFF' AND sender_staff_user_id IS NULL)
    ),
    -- 4000 is an MVP implementation limit, not a length prescribed by the specification.
    CONSTRAINT ck_messages_content CHECK (
        LENGTH(BTRIM(content)) BETWEEN 1 AND 4000
    ),
    CONSTRAINT ck_messages_payload_hash CHECK (
        request_payload_hash IS NULL
        OR request_payload_hash ~ '^[0-9a-f]{64}$'
    ),
    CONSTRAINT ck_messages_customer_hash CHECK (
        sender_type <> 'CUSTOMER' OR request_payload_hash IS NOT NULL
    ),
    CONSTRAINT fk_messages_reply_same_conversation
        FOREIGN KEY (conversation_id, replied_to_message_id)
        REFERENCES messages (conversation_id, id) ON DELETE RESTRICT
);
-- uq_messages_conversation_seq also supports GET /messages?afterSeq=N.
CREATE INDEX ix_messages_replied_to
    ON messages (replied_to_message_id) WHERE replied_to_message_id IS NOT NULL;

-- 5. Model release registry --------------------------------------------------
CREATE TABLE model_versions (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version                VARCHAR(40) NOT NULL UNIQUE,
    training_dataset_hash  VARCHAR(128),
    metrics_json           JSONB NOT NULL DEFAULT '{}'::JSONB,
    active                 BOOLEAN NOT NULL DEFAULT FALSE,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_model_versions_version CHECK (BTRIM(version) <> ''),
    CONSTRAINT ck_model_versions_metrics CHECK (JSONB_TYPEOF(metrics_json) = 'object')
);
-- Enforces AT MOST one active model; not AT LEAST one.
CREATE UNIQUE INDEX uq_model_versions_single_active
    ON model_versions ((1)) WHERE active IS TRUE;

-- 6. ML predictions / bot's decision ----------------------------------------
CREATE TABLE intent_predictions (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id         UUID NOT NULL UNIQUE REFERENCES messages(id) ON DELETE RESTRICT,
    model_version_id   UUID NOT NULL REFERENCES model_versions(id) ON DELETE RESTRICT,
    intent_code        VARCHAR(40) NOT NULL,
    confidence         NUMERIC(6,5) NOT NULL,
    decision           VARCHAR(20) NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_intent_predictions_intent CHECK (
        intent_code IN ('PRODUCT_SEARCH', 'PRODUCT_INFO', 'SHIPPING_POLICY',
                        'RETURN_POLICY', 'HUMAN_SUPPORT', 'OTHER')
    ),
    CONSTRAINT ck_intent_predictions_confidence CHECK (
        confidence BETWEEN 0 AND 1
    ),
    CONSTRAINT ck_intent_predictions_decision CHECK (
        decision IN ('AUTO_REPLY', 'HANDOFF', 'CLARIFY')
    )
);
CREATE INDEX ix_intent_predictions_model ON intent_predictions(model_version_id);

-- 7. Catalog -----------------------------------------------------------------
CREATE TABLE products (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sku              VARCHAR(80) NOT NULL UNIQUE,
    name             VARCHAR(255) NOT NULL,
    category         VARCHAR(120),
    price            NUMERIC(12,2),
    stock_qty        INTEGER,
    attributes_json  JSONB NOT NULL DEFAULT '{}'::JSONB,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_products_sku CHECK (BTRIM(sku) <> ''),
    CONSTRAINT ck_products_name CHECK (BTRIM(name) <> ''),
    -- NULL price/stock means UNKNOWN; the bot must not invent missing facts.
    CONSTRAINT ck_products_price CHECK (price IS NULL OR price >= 0),
    CONSTRAINT ck_products_stock CHECK (stock_qty IS NULL OR stock_qty >= 0),
    CONSTRAINT ck_products_attributes CHECK (JSONB_TYPEOF(attributes_json) = 'object'),
    CONSTRAINT ck_products_dates CHECK (updated_at >= created_at)
);
CREATE INDEX ix_products_active_category_price
    ON products (category, price) WHERE is_active IS TRUE;

-- 8. Approved knowledge base -------------------------------------------------
CREATE TABLE faqs (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    intent_code      VARCHAR(40) NOT NULL,
    -- Added to resolve the documented ambiguous-FAQ issue, e.g. SHIPPING_FEE vs SHIPPING_TIME.
    subtopic         VARCHAR(80) NOT NULL,
    question         TEXT NOT NULL,
    answer_template  TEXT NOT NULL,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_faqs_intent CHECK (
        intent_code IN ('PRODUCT_SEARCH', 'PRODUCT_INFO', 'SHIPPING_POLICY',
                        'RETURN_POLICY', 'HUMAN_SUPPORT', 'OTHER')
    ),
    CONSTRAINT ck_faqs_subtopic CHECK (BTRIM(subtopic) <> ''),
    CONSTRAINT ck_faqs_content CHECK (
        BTRIM(question) <> '' AND BTRIM(answer_template) <> ''
    )
);
-- One currently approved answer per intent + subtopic. Historic inactive rows may coexist.
CREATE UNIQUE INDEX uq_faqs_active_intent_subtopic
    ON faqs (intent_code, subtopic) WHERE is_active IS TRUE;

-- 9. Agent handoff audit -----------------------------------------------------
CREATE TABLE handoff_events (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id  UUID NOT NULL REFERENCES conversations(id) ON DELETE RESTRICT,
    staff_user_id    UUID REFERENCES staff_users(id) ON DELETE RESTRICT,
    reason           VARCHAR(100),
    event_type       VARCHAR(24) NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_handoff_events_type CHECK (
        event_type IN ('REQUESTED', 'CLAIMED', 'RETURNED', 'CLOSED')
    ),
    CONSTRAINT ck_handoff_events_actor CHECK (
        event_type NOT IN ('CLAIMED', 'RETURNED') OR staff_user_id IS NOT NULL
    )
);
CREATE INDEX ix_handoff_events_conversation_created
    ON handoff_events (conversation_id, created_at DESC);

-- 10. Anonymized and permission-checked training examples -------------------
CREATE TABLE training_examples (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    text              TEXT NOT NULL,
    intent_code       VARCHAR(40) NOT NULL,
    split             VARCHAR(12) NOT NULL,
    source_type       VARCHAR(20) NOT NULL,
    consent_verified  BOOLEAN NOT NULL DEFAULT FALSE,
    dataset_version   VARCHAR(40) NOT NULL,
    CONSTRAINT ck_training_examples_text CHECK (BTRIM(text) <> ''),
    CONSTRAINT ck_training_examples_intent CHECK (
        intent_code IN ('PRODUCT_SEARCH', 'PRODUCT_INFO', 'SHIPPING_POLICY',
                        'RETURN_POLICY', 'HUMAN_SUPPORT', 'OTHER')
    ),
    CONSTRAINT ck_training_examples_split CHECK (split IN ('train', 'val', 'test')),
    CONSTRAINT ck_training_examples_source CHECK (
        source_type IN ('synthetic', 'permitted_real')
    ),
    CONSTRAINT ck_training_examples_permission CHECK (
        source_type <> 'permitted_real' OR consent_verified IS TRUE
    ),
    CONSTRAINT ck_training_examples_dataset CHECK (BTRIM(dataset_version) <> '')
);
CREATE INDEX ix_training_examples_dataset_split
    ON training_examples (dataset_version, split, intent_code);
