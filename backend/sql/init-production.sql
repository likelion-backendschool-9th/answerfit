\set ON_ERROR_STOP on

BEGIN;
\i /answerfit/sql/production-baseline.sql
\i /answerfit/sql/local-signup-postgresql.sql
\i /answerfit/sql/interview-limit-postgresql-draft.sql
\i /answerfit/sql/answer-evaluation-postgresql.sql
\i /answerfit/sql/personality-rubric-unit-postgresql.sql
COMMIT;

-- 알림 SQL은 자체 트랜잭션으로 실행된다.
\i /answerfit/sql/notification-postgresql.sql

BEGIN;
\getenv app_password POSTGRES_APP_PASSWORD
CREATE ROLE answerfit_app LOGIN PASSWORD :'app_password';
GRANT USAGE ON SCHEMA public TO answerfit_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO answerfit_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO answerfit_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO answerfit_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO answerfit_app;
COMMIT;
