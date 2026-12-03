CREATE TABLE employees (
  id BIGSERIAL PRIMARY KEY,
  name VARCHAR(200) NOT NULL
);

CREATE TABLE availability (
     id BIGSERIAL PRIMARY KEY,
     employee_id BIGINT NOT NULL REFERENCES employees(id),
     date DATE NOT NULL,
     start_time TIME NOT NULL,
     end_time TIME NOT NULL,
     CHECK (end_time > start_time)
);

CREATE INDEX idx_availability_employee_date ON availability(employee_id, date);