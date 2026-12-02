\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN
    IF current_database() <> 'ai_chatbot_dev' THEN
        RAISE EXCEPTION 'PhoBERT demo registration requires ai_chatbot_dev';
    END IF;
END $$;
-- Register the exact artifact version; no invented training hash, metrics, or active-model switch.
INSERT INTO public.model_versions(version) VALUES ('phobert-joint-v1')
ON CONFLICT (version) DO NOTHING;
COMMIT;
SELECT id, version FROM public.model_versions WHERE version = 'phobert-joint-v1';
