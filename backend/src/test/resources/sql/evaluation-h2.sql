create table if not exists answer_evaluations (
                question_id bigint primary key references interview_questions(id),
                status varchar(20) not null, accuracy_score smallint, nonverbal_score smallint, total_score smallint,
                overall_comment text, interviewer_tip text, nonverbal_comment text,
                study_keywords text array, missing_keywords text array, matched_keywords text array,
                llm_model varchar(50), prompt_version varchar(30), error_message varchar(500),
                evaluated_at timestamp with time zone, created_at timestamp with time zone not null,
                updated_at timestamp with time zone not null);
alter table answer_evaluations add column if not exists rubric_version varchar(100);
alter table answer_evaluations add column if not exists thread_result text;
alter table answer_evaluations add column if not exists attempts smallint default 0 not null;
alter table answer_evaluations add column if not exists available_at timestamp with time zone default current_timestamp not null;
alter table answer_evaluations add column if not exists lease_token varchar(36);
