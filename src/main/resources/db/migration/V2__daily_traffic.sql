-- How many bytes the app has sent out on each day.
CREATE TABLE daily_traffic (
  day        DATE PRIMARY KEY,
  sent_bytes BIGINT NOT NULL
);
