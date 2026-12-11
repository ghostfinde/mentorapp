-- Licence purchases use the existing payment-proof and review workflow.
ALTER TABLE student_scan_orders
  ADD COLUMN order_kind ENUM('scan','licence') NOT NULL DEFAULT 'scan',
  ADD COLUMN licence_id INT UNSIGNED NULL,
  ADD COLUMN purchase_device_id VARCHAR(64) NULL,
  ADD KEY idx_student_licence_activation (mentor_id, student_id, order_kind, status, id);
