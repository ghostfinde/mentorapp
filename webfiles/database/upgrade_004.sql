-- MentorApp upgrade 004: private proof of payment and review records for mentor bank transfers.
-- Run after upgrade_003.sql. New installs already include this table.

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS mentor_eft_payments (
  purchase_id INT UNSIGNED NOT NULL PRIMARY KEY,
  bank_details TEXT NOT NULL,
  proof_mime VARCHAR(32) NULL,
  proof_data MEDIUMBLOB NULL,
  proof_uploaded_at DATETIME NULL,
  reviewed_by INT UNSIGNED NULL,
  reviewed_at DATETIME NULL,
  review_note VARCHAR(255) NULL,
  CONSTRAINT fk_eft_purchase FOREIGN KEY (purchase_id) REFERENCES mentor_purchases (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
