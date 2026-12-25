ALTER TABLE orders ADD COLUMN customer_accepted BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN cancel_reason TEXT;

CREATE TABLE execution_results (
  id BIGSERIAL PRIMARY KEY,
  execution_id BIGINT NOT NULL UNIQUE REFERENCES executions(id),
  employee_id BIGINT NOT NULL REFERENCES employees(id),
  result VARCHAR(20) NOT NULL
      CHECK (result IN ('NOT_STARTED', 'WORKED', 'COMPLETED')),
  report TEXT,
  reason TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);