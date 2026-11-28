-- Explicit test verification. Pass -v be10_official=1 to load the bundled demo data.
-- psql -X -w -v ON_ERROR_STOP=1 -f scripts/seed/verify-demo-seed.sql
\set ON_ERROR_STOP on
\set VERBOSITY terse
\encoding UTF8
BEGIN;
SET LOCAL search_path = public, pg_catalog;
SET LOCAL statement_timeout = '10s';
\if :{?be10_official}
\ir electronics-retail-v2.1.0.sql
\else
-- ASCII transport avoids Windows psql getenv/locale corrupting Vietnamese text.
\getenv be10_dataset_base64 BE10_SEED_DATASET_BASE64
\if :{?be10_dataset_base64}
\else
\echo BE10_MISSING_DATASET_ENVIRONMENT
\quit 3
\endif
SELECT set_config('be10.dataset', convert_from(decode(:'be10_dataset_base64','base64'),'UTF8'), true) AS ignored_dataset
\gset
\endif
SELECT set_config('be10.execution_mode', 'TEST_VERIFICATION', true) AS ignored_mode,
       set_config('be10.expected_database', 'ai_chatbot_test', true) AS ignored_database,
       set_config('be10.expected_role', 'ai_chatbot_test_app', true) AS ignored_role
\gset
\ir apply-demo-seed.sql
SELECT current_setting('be10.result')::jsonb AS first_run_transaction_result;
\ir apply-demo-seed.sql
SELECT current_setting('be10.result')::jsonb AS rerun_transaction_result;
ROLLBACK;
\echo BE10_VERIFICATION_ROLLED_BACK_NO_COMMITTED_SEED
