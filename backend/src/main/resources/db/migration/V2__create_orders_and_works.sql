CREATE TABLE orders (
   id BIGSERIAL PRIMARY KEY,
   source VARCHAR(100) NOT NULL,
   boat_model VARCHAR(200) NOT NULL,
   configuration TEXT NOT NULL,
   description TEXT,
   deadline DATE NOT NULL,
   status VARCHAR(30) NOT NULL
);

CREATE TABLE works (
  id BIGSERIAL PRIMARY KEY,
  order_id BIGINT NOT NULL REFERENCES orders(id),
  stage VARCHAR(200) NOT NULL,
  title VARCHAR(200) NOT NULL,
  description TEXT,
  deadline DATE,
  min_participants INTEGER NOT NULL CHECK (min_participants >= 1),
  status VARCHAR(30) NOT NULL
);

CREATE INDEX idx_works_order_id ON works(order_id);
CREATE INDEX idx_event_log_order_id ON event_log(order_id);
CREATE INDEX idx_event_log_work_id ON event_log(work_id);