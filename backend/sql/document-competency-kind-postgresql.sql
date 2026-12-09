-- #108: 직무기술서에서 뽑은 항목을 직무역량(JOB_SKILL)과 핵심가치(CORE_VALUE)로 나눈다. 기존 행은 직무역량이다.
ALTER TABLE document_competencies ADD COLUMN IF NOT EXISTS kind VARCHAR(20) NOT NULL DEFAULT 'JOB_SKILL';
