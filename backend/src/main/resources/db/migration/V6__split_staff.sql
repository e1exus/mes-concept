ALTER TABLE executions DROP CONSTRAINT executions_creator_id_fkey;
ALTER TABLE execution_participants DROP CONSTRAINT execution_participants_employee_id_fkey;
ALTER TABLE execution_results DROP CONSTRAINT execution_results_employee_id_fkey;

ALTER TABLE event_log ADD COLUMN staff_event_id BIGINT UNIQUE;
