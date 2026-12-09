\set ON_ERROR_STOP on

-- 관리자 계정(POSTGRES_USER)이 앱 계정 이름이면 아래 CREATE ROLE이 겹쳐 실패한다. 원인이 보이게 먼저 멈춘다.
DO $$
BEGIN
    IF current_user = 'answerfit_app' THEN
        RAISE EXCEPTION 'POSTGRES_USER에 앱 계정 이름 answerfit_app을 쓸 수 없습니다. 다른 관리자 이름으로 볼륨을 다시 만드세요.';
    END IF;
END $$;

BEGIN;
\i /answerfit/sql/production-baseline.sql
\i /answerfit/sql/local-signup-postgresql.sql
\i /answerfit/sql/interview-limit-postgresql-draft.sql
\i /answerfit/sql/answer-evaluation-postgresql.sql
\i /answerfit/sql/personality-rubric-unit-postgresql.sql
\i /answerfit/sql/document-competency-kind-postgresql.sql
\i /answerfit/sql/question-speech-choice-postgresql.sql
\i /answerfit/sql/interview-core-values-postgresql.sql
\i /answerfit/sql/question-embedding-postgresql.sql
\i /answerfit/sql/answer-experience-fits-postgresql.sql
\i /answerfit/sql/ai-token-budget-postgresql.sql
\i /answerfit/sql/error-logs-postgresql.sql
\i /answerfit/sql/pt-interview-postgresql.sql
\i /answerfit/sql/public-pt-postgresql.sql
\i /answerfit/sql/admin-roles-postgresql.sql
\i /answerfit/sql/admin-audit-logs-postgresql.sql
\i /answerfit/sql/user-daily-activities-postgresql.sql
COMMIT;

-- 알림 SQL은 자체 트랜잭션으로 실행된다.
\i /answerfit/sql/notification-postgresql.sql
\i /answerfit/sql/admin-messages-postgresql.sql

BEGIN;
\getenv app_password POSTGRES_APP_PASSWORD
CREATE ROLE answerfit_app LOGIN PASSWORD :'app_password';
GRANT USAGE ON SCHEMA public TO answerfit_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO answerfit_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO answerfit_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO answerfit_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO answerfit_app;
COMMIT;
