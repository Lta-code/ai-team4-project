-- Additive snapshot only: no history backfill, catalog writes or existing ACL changes.
ALTER TABLE public.messages ADD COLUMN response_metadata JSONB;
ALTER TABLE public.messages ADD CONSTRAINT ck_bot_response_metadata CHECK (
    response_metadata IS NULL OR (
        sender_type = 'BOT' AND jsonb_typeof(response_metadata) = 'object'
        AND octet_length(response_metadata::text) <= 32768
    )
);
-- The runtime role already has table SELECT and column-specific INSERT.
-- Grant only INSERT on the new column; no UPDATE, DELETE or broader table privilege.
GRANT INSERT(response_metadata) ON public.messages TO ai_chatbot_app;
