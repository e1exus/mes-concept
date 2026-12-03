CREATE TABLE executions (
  id BIGSERIAL PRIMARY KEY,
  work_id BIGINT NOT NULL REFERENCES works(id),
  creator_id BIGINT NOT NULL REFERENCES employees(id),
  date DATE NOT NULL,
  start_time TIME NOT NULL,
  end_time TIME NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PROPOSED',
  cancel_reason TEXT,
  CHECK (end_time > start_time)
);

CREATE TABLE execution_participants (
  execution_id BIGINT NOT NULL REFERENCES executions(id),
  employee_id BIGINT NOT NULL REFERENCES employees(id),
  accepted BOOLEAN,
  PRIMARY KEY (execution_id, employee_id)
);

CREATE INDEX idx_executions_work ON executions(work_id);
CREATE INDEX idx_execution_participants_employee
    ON execution_participants(employee_id);