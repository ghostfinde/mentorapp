-- MentorApp upgrade 002: mentor billing (licence credits, scan pool), MT5 trade copier, signal status/source.
-- Run ONCE on a database imported from the first mentorapp.sql (phpMyAdmin > SQL tab, or Import this file).
-- New installs: just import mentorapp.sql (it already contains everything below).

SET NAMES utf8mb4;
SET time_zone = '+02:00';

ALTER TABLE mentors
  ADD COLUMN licence_credits INT NOT NULL DEFAULT 0 AFTER free_scans,
  ADD COLUMN scan_credits INT NOT NULL DEFAULT 0 AFTER licence_credits,
  ADD COLUMN default_product_id INT UNSIGNED NULL AFTER scan_credits;

ALTER TABLE products
  ADD COLUMN lots_mode ENUM('mentor','student') NOT NULL DEFAULT 'mentor' AFTER requires_subscription,
  ADD COLUMN default_lots DECIMAL(10,2) NOT NULL DEFAULT 0.01 AFTER lots_mode,
  ADD COLUMN default_expiry_days INT NOT NULL DEFAULT 365 AFTER default_lots,
  ADD COLUMN default_device_limit INT NOT NULL DEFAULT 1 AFTER default_expiry_days;

ALTER TABLE licenses
  ADD COLUMN source ENUM('purchase','credit','admin','seed') NOT NULL DEFAULT 'credit' AFTER note,
  ADD COLUMN purchase_ref VARCHAR(40) NULL AFTER source,
  ADD COLUMN purchased_at DATETIME NULL AFTER purchase_ref;
UPDATE licenses SET source = 'admin';

ALTER TABLE signals
  ADD COLUMN source ENUM('portal','copier') NOT NULL DEFAULT 'portal' AFTER comment,
  ADD COLUMN status ENUM('pending','open','closed','cancelled','ignored') NOT NULL DEFAULT 'open' AFTER source,
  ADD COLUMN order_type VARCHAR(20) NULL AFTER status,
  ADD COLUMN copier_token_id INT UNSIGNED NULL AFTER order_type,
  ADD COLUMN mt5_ticket BIGINT UNSIGNED NULL AFTER copier_token_id,
  ADD COLUMN closed_price DECIMAL(18,6) NULL AFTER mt5_ticket,
  ADD COLUMN closed_at DATETIME NULL AFTER closed_price,
  ADD UNIQUE KEY uq_signal_copier (copier_token_id, mt5_ticket),
  ADD KEY idx_signal_status (product_id, status, id);

CREATE TABLE IF NOT EXISTS mentor_purchases (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  admin_id INT UNSIGNED NULL,
  reference VARCHAR(40) NOT NULL,
  kind ENUM('licences','scan_bundle') NOT NULL,
  product_id INT UNSIGNED NULL,
  quantity INT NOT NULL DEFAULT 1,
  unit_price DECIMAL(10,2) NOT NULL,
  scans INT NOT NULL DEFAULT 0,
  amount DECIMAL(10,2) NOT NULL,
  expiry_days INT NULL,
  device_limit INT NULL,
  item_name VARCHAR(100) NOT NULL,
  status ENUM('PENDING','COMPLETE','FAILED','CANCELLED') NOT NULL DEFAULT 'PENDING',
  sandbox TINYINT(1) NOT NULL DEFAULT 1,
  pf_payment_id VARCHAR(40) NULL,
  pf_status VARCHAR(20) NULL,
  amount_gross DECIMAL(10,2) NULL,
  itn_payload TEXT NULL,
  itn_error VARCHAR(255) NULL,
  credited_at DATETIME NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  UNIQUE KEY uq_mpurchase_ref (reference),
  KEY idx_mpurchase_mentor (mentor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS mentor_credit_ledger (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  kind ENUM('licence','scan') NOT NULL,
  delta INT NOT NULL,
  balance_after INT NOT NULL,
  reason VARCHAR(30) NOT NULL,
  ref VARCHAR(64) NULL,
  note VARCHAR(255) NULL,
  admin_id INT UNSIGNED NULL,
  created_at DATETIME NOT NULL,
  KEY idx_mcl_mentor (mentor_id, kind, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS copier_tokens (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  token_hash CHAR(64) NOT NULL,
  token_hint VARCHAR(12) NOT NULL,
  product_id INT UNSIGNED NULL,
  status ENUM('active','revoked') NOT NULL DEFAULT 'active',
  last_heartbeat_at DATETIME NULL,
  last_ip VARCHAR(45) NULL,
  last_info TEXT NULL,
  created_at DATETIME NOT NULL,
  revoked_at DATETIME NULL,
  UNIQUE KEY uq_copier_token (token_hash),
  KEY idx_copier_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS copier_events (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  token_id INT UNSIGNED NOT NULL,
  signal_id INT UNSIGNED NULL,
  event VARCHAR(10) NOT NULL,
  ticket BIGINT UNSIGNED NOT NULL,
  symbol VARCHAR(40) NULL,
  type VARCHAR(20) NULL,
  volume DECIMAL(10,2) NULL,
  price DECIMAL(18,6) NULL,
  sl DECIMAL(18,6) NULL,
  tp DECIMAL(18,6) NULL,
  comment VARCHAR(160) NULL,
  result VARCHAR(20) NOT NULL,
  message VARCHAR(255) NULL,
  created_at DATETIME NOT NULL,
  KEY idx_cev_mentor (mentor_id, id),
  KEY idx_cev_token (token_id, ticket)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO platform_settings (k, v, updated_at) VALUES
 ('licence_price', '150', NOW()),
 ('scan_bundles', '1000=700\n4000=2500', NOW()),
 ('copier_stale_minutes', '10', NOW())
ON DUPLICATE KEY UPDATE k = k;

UPDATE platform_settings SET v = 'support@mentorapp.co.za', updated_at = NOW() WHERE k = 'contact_email' AND v IN ('', 'hello@mentorapp.co.za');

-- Existing mentors start with an EMPTY scan pool and 0 licence credits. New students of a mentor with an empty pool get
-- 0 free scans. Super admin: gift credits under "Credits & purchases" after upgrading. The DEMO mentor gets a starter pool:
UPDATE mentors SET scan_credits = scan_credits + 1000, licence_credits = licence_credits + 5, default_product_id = COALESCE(default_product_id, 1) WHERE code = 'DEMO';
INSERT INTO mentor_credit_ledger (mentor_id, kind, delta, balance_after, reason, ref, note, admin_id, created_at)
 SELECT id, 'scan', 1000, scan_credits, 'gift', 'upgrade_002', 'Starter pool', NULL, NOW() FROM mentors WHERE code = 'DEMO';
INSERT INTO mentor_credit_ledger (mentor_id, kind, delta, balance_after, reason, ref, note, admin_id, created_at)
 SELECT id, 'licence', 5, licence_credits, 'gift', 'upgrade_002', 'Starter credits', NULL, NOW() FROM mentors WHERE code = 'DEMO';
