-- V3: Rename users.username to employee_id, add name, failed_attempts, lock_until
-- Add created_by to sales, price_history, and stock_movements for audit traceability

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns 
        WHERE table_name = 'users' AND column_name = 'username'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns 
        WHERE table_name = 'users' AND column_name = 'employee_id'
    ) THEN
        ALTER TABLE users RENAME COLUMN username TO employee_id;
    END IF;
END $$;

ALTER TABLE users ADD COLUMN IF NOT EXISTS employee_id VARCHAR(30);
ALTER TABLE users ADD COLUMN IF NOT EXISTS name VARCHAR(255);
ALTER TABLE users ADD COLUMN IF NOT EXISTS failed_attempts INT DEFAULT 0;
ALTER TABLE users ADD COLUMN IF NOT EXISTS lock_until TIMESTAMP;

UPDATE users SET name = employee_id WHERE name IS NULL;

ALTER TABLE sales ADD COLUMN IF NOT EXISTS created_by VARCHAR(255);
ALTER TABLE price_history ADD COLUMN IF NOT EXISTS created_by VARCHAR(255);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS created_by VARCHAR(255);
