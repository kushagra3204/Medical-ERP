CREATE UNIQUE INDEX unique_active_email
ON users(email)
WHERE is_active = true;

CREATE UNIQUE INDEX unique_active_mobile
ON users(mobile)
WHERE is_active = true;