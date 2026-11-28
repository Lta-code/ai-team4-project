-- Run explicitly as the authorized development role with scoped INSERT grants.
\set ON_ERROR_STOP on
\set VERBOSITY terse
\encoding UTF8
BEGIN;
SET LOCAL search_path = public, pg_catalog;
SET LOCAL statement_timeout = '10s';
SET LOCAL lock_timeout = '5s';
SELECT set_config('be10.execution_mode', 'DEVELOPMENT_IMPORT', true) AS ignored_mode,
       set_config('be10.expected_database', 'ai_chatbot_dev', true) AS ignored_database,
       set_config('be10.expected_role', 'ai_chatbot_app', true) AS ignored_role
\gset
\ir electronics-retail-v2.1.0.sql
\ir apply-demo-seed.sql
SELECT current_setting('be10.result')::jsonb AS verified_transaction_result;
COMMIT;
\echo BE10_DEMO_SEED_COMMITTED
