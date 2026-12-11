-- Mentor quick contact channels and purchase proof messages.
ALTER TABLE mentors
  ADD COLUMN support_telegram VARCHAR(500) NULL,
  ADD COLUMN support_discord VARCHAR(500) NULL;
ALTER TABLE student_chat_messages
  ADD COLUMN scan_order_id INT UNSIGNED NULL;
