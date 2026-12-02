-- Add Customer accounts independently of staff_users and existing Guest credentials.
CREATE TABLE public.customers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name VARCHAR(120) NOT NULL CHECK (length(btrim(full_name)) BETWEEN 1 AND 120),
    username VARCHAR(30) NOT NULL UNIQUE CHECK (username ~ '^[a-z0-9][a-z0-9_.-]{2,29}$'),
    email VARCHAR(255) NOT NULL UNIQUE CHECK (email = lower(btrim(email)) AND position('@' in email) > 1),
    password_hash VARCHAR(100) NOT NULL CHECK (password_hash ~ '^\$2[aby]\$[0-9]{2}\$[./A-Za-z0-9]{53}$'),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE public.customer_login_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID NOT NULL REFERENCES public.customers(id) ON DELETE RESTRICT,
    token_hash CHAR(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at > created_at),
    revoked_at TIMESTAMPTZ,
    UNIQUE(id, customer_id)
);
CREATE INDEX ix_customer_login_sessions_account ON public.customer_login_sessions(customer_id, expires_at);
ALTER TABLE public.customer_sessions
    ADD COLUMN customer_id UUID REFERENCES public.customers(id) ON DELETE RESTRICT,
    ADD COLUMN account_session_id UUID,
    ADD CONSTRAINT ck_guest_customer_binding CHECK ((customer_id IS NULL) = (account_session_id IS NULL)),
    ADD CONSTRAINT fk_guest_account_session FOREIGN KEY (account_session_id, customer_id)
        REFERENCES public.customer_login_sessions(id, customer_id) ON DELETE RESTRICT;
CREATE INDEX ix_guest_customer_identity ON public.customer_sessions(customer_id) WHERE customer_id IS NOT NULL;

-- Keep the runtime role limited to the new feature's operations. Never grant staff role mutations.
GRANT SELECT ON public.customers, public.customer_login_sessions TO ai_chatbot_app;
GRANT INSERT(full_name, username, email, password_hash) ON public.customers TO ai_chatbot_app;
GRANT INSERT(customer_id, token_hash, expires_at) ON public.customer_login_sessions TO ai_chatbot_app;
GRANT UPDATE(revoked_at) ON public.customer_login_sessions TO ai_chatbot_app;
GRANT SELECT(customer_id, account_session_id), INSERT(customer_id, account_session_id),
      UPDATE(customer_id, account_session_id) ON public.customer_sessions TO ai_chatbot_app;
