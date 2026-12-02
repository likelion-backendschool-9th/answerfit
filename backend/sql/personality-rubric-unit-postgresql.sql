-- 인성 문제은행 질문의 평가 기준 능력단위(#115). 인성 면접을 열기 전에 적용하고, 관리자가 인성 질문마다 U1~U4를 지정한다.
ALTER TABLE questions ADD COLUMN IF NOT EXISTS rubric_unit_id varchar(10);
