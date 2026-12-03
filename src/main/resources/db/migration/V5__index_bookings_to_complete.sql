-- Serves the scheduled completion of paid bookings that have ended (status CONFIRMED, end_at <= now).
CREATE INDEX ix_bookings_confirmed_end ON bookings (end_at) WHERE status = 'CONFIRMED';
