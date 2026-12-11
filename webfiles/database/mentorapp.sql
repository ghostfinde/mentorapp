-- MentorApp database schema + seed
-- MySQL 5.7+ / MariaDB 10.3+, utf8mb4.
-- Import into an EMPTY database (phpMyAdmin > Import, or: mysql -u USER -p DBNAME < mentorapp.sql)

SET NAMES utf8mb4;
SET time_zone = '+02:00';
SET FOREIGN_KEY_CHECKS = 0;

-- ─────────────────────────────────────────────────────────────────────────────
-- Platform
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE platform_settings (
  k VARCHAR(64) NOT NULL PRIMARY KEY,
  v TEXT NULL,
  updated_at DATETIME NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE mentors (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(20) NOT NULL,
  status ENUM('active','suspended') NOT NULL DEFAULT 'active',
  contact_name VARCHAR(120) NULL,
  contact_email VARCHAR(190) NULL,
  app_name VARCHAR(80) NOT NULL DEFAULT 'MentorApp',
  tagline VARCHAR(160) NULL,
  logo_path VARCHAR(255) NULL,
  splash_path VARCHAR(255) NULL,
  skin VARCHAR(20) NOT NULL DEFAULT 'midnight',
  accent_color VARCHAR(9) NULL,
  background_color VARCHAR(9) NULL,
  -- Home layout / style ("Mentor OS"), validated by api/lib/layout.php; NULL = defaults
  layout_json TEXT NULL,
  mod_scanner TINYINT(1) NOT NULL DEFAULT 1,
  mod_bot TINYINT(1) NOT NULL DEFAULT 1,
  mod_signals TINYINT(1) NOT NULL DEFAULT 1,
  mod_education TINYINT(1) NOT NULL DEFAULT 1,
  mod_news TINYINT(1) NOT NULL DEFAULT 1,
  scanner_name VARCHAR(80) NOT NULL DEFAULT 'AI Chart Scanner',
  support_whatsapp VARCHAR(30) NULL,
  support_telegram VARCHAR(500) NULL,
  support_discord VARCHAR(500) NULL,
  support_email VARCHAR(190) NULL,
  disclaimer TEXT NULL,
  free_scans INT NOT NULL DEFAULT 5,
  -- Credits bought from the platform (see mentor_purchases / mentor_credit_ledger)
  licence_credits INT NOT NULL DEFAULT 0,
  scan_credits INT NOT NULL DEFAULT 0,
  default_product_id INT UNSIGNED NULL,
  gemini_key_enc TEXT NULL,
  gemini_key_hint VARCHAR(12) NULL,
  gemini_model VARCHAR(60) NULL,
  ai_tutor_enabled TINYINT(1) NOT NULL DEFAULT 1,
  -- Future: per-mentor PayFast merchant account (unused while the platform is in sandbox mode)
  payfast_merchant_id VARCHAR(20) NULL,
  payfast_merchant_key VARCHAR(40) NULL,
  payfast_passphrase_enc TEXT NULL,
  payfast_live TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  UNIQUE KEY uq_mentor_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Dashboard logins (mentors and super admins)
CREATE TABLE admins (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NULL,
  role ENUM('superadmin','mentor') NOT NULL DEFAULT 'mentor',
  name VARCHAR(120) NOT NULL,
  email VARCHAR(190) NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  must_change_password TINYINT(1) NOT NULL DEFAULT 1,
  status ENUM('active','disabled') NOT NULL DEFAULT 'active',
  last_login_at DATETIME NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_admin_email (email),
  KEY idx_admin_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE mentor_applications (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  email VARCHAR(190) NOT NULL,
  phone VARCHAR(30) NULL,
  business_name VARCHAR(120) NULL,
  students VARCHAR(40) NULL,
  message TEXT NULL,
  status ENUM('new','contacted','approved','rejected') NOT NULL DEFAULT 'new',
  ip VARCHAR(45) NULL,
  created_at DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE rate_limits (
  bucket VARCHAR(40) NOT NULL,
  k VARCHAR(120) NOT NULL,
  window_start INT UNSIGNED NOT NULL,
  hits INT UNSIGNED NOT NULL DEFAULT 0,
  PRIMARY KEY (bucket, k, window_start),
  KEY idx_rl_window (window_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─────────────────────────────────────────────────────────────────────────────
-- Scanner strategies
-- ─────────────────────────────────────────────────────────────────────────────

-- Built-in defaults (seeded from strategies_seed.json)
CREATE TABLE strategies (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  skey VARCHAR(40) NOT NULL,
  name VARCHAR(80) NOT NULL,
  emoji VARCHAR(16) NOT NULL DEFAULT '',
  tagline VARCHAR(160) NOT NULL DEFAULT '',
  prompt MEDIUMTEXT NOT NULL,
  sort_order INT NOT NULL DEFAULT 0,
  UNIQUE KEY uq_strategy_key (skey)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Per mentor: built-in rows (is_builtin=1, NULL fields fall back to the built-in) + custom strategies
CREATE TABLE mentor_strategies (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  skey VARCHAR(40) NOT NULL,
  is_builtin TINYINT(1) NOT NULL DEFAULT 1,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  sort_order INT NOT NULL DEFAULT 0,
  name VARCHAR(80) NULL,
  emoji VARCHAR(16) NULL,
  tagline VARCHAR(160) NULL,
  prompt_override MEDIUMTEXT NULL,
  updated_at DATETIME NULL,
  UNIQUE KEY uq_ms (mentor_id, skey)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─────────────────────────────────────────────────────────────────────────────
-- Store
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE scan_packs (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  scans INT NOT NULL,
  price_zar DECIMAL(10,2) NOT NULL,
  price_usd DECIMAL(10,2) NULL,
  popular TINYINT(1) NOT NULL DEFAULT 0,
  active TINYINT(1) NOT NULL DEFAULT 1,
  sort_order INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  KEY idx_pack_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE subscription_plans (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  days INT NOT NULL,
  price_zar DECIMAL(10,2) NOT NULL,
  description VARCHAR(255) NULL,
  active TINYINT(1) NOT NULL DEFAULT 1,
  sort_order INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  KEY idx_plan_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE broker_links (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  name VARCHAR(80) NOT NULL,
  url VARCHAR(500) NOT NULL,
  logo_url VARCHAR(500) NULL,
  note VARCHAR(160) NULL,
  sort_order INT NOT NULL DEFAULT 0,
  KEY idx_broker_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─────────────────────────────────────────────────────────────────────────────
-- App users and students
-- ─────────────────────────────────────────────────────────────────────────────

-- Optional student accounts (legacy register_user.php / login_user.php)
CREATE TABLE users (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  email VARCHAR(190) NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  mentor_ref VARCHAR(40) NULL,
  status ENUM('active','disabled') NOT NULL DEFAULT 'active',
  created_at DATETIME NOT NULL,
  last_login_at DATETIME NULL,
  UNIQUE KEY uq_user_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE auth_tokens (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id INT UNSIGNED NOT NULL,
  token_hash CHAR(64) NOT NULL,
  device_id VARCHAR(64) NULL,
  expires_at DATETIME NOT NULL,
  created_at DATETIME NOT NULL,
  last_used_at DATETIME NULL,
  UNIQUE KEY uq_token (token_hash),
  KEY idx_token_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- One row per (mentor, device); linked to a user account when logged in.
CREATE TABLE students (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  user_id INT UNSIGNED NULL,
  balance INT NOT NULL DEFAULT 0,
  free_granted INT NOT NULL DEFAULT 0,
  total_used INT NOT NULL DEFAULT 0,
  total_purchased INT NOT NULL DEFAULT 0,
  subscription_type VARCHAR(80) NULL,
  subscription_expires_at DATETIME NULL,
  app_version VARCHAR(30) NULL,
  last_ip VARCHAR(45) NULL,
  first_seen DATETIME NOT NULL,
  last_seen DATETIME NOT NULL,
  UNIQUE KEY uq_student_device (mentor_id, device_id),
  UNIQUE KEY uq_student_user (mentor_id, user_id),
  KEY idx_student_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Mentor-collected scan pack payments and private student conversations.

CREATE TABLE IF NOT EXISTS mentor_scan_checkout (
  mentor_id INT UNSIGNED NOT NULL PRIMARY KEY,
  methods TEXT NOT NULL,
  terms TEXT NOT NULL,
  updated_at DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS student_scan_orders (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  student_id INT UNSIGNED NOT NULL,
  reference VARCHAR(40) NOT NULL,
  request_id CHAR(36) NOT NULL,
  pack_id INT UNSIGNED NOT NULL,
  pack_name VARCHAR(80) NOT NULL,
  scans INT NOT NULL,
  amount_zar DECIMAL(10,2) NOT NULL,
  amount_usd DECIMAL(10,2) NULL,
  payment_method TEXT NOT NULL,
  accepted_terms TEXT NOT NULL,
  accepted_at DATETIME NOT NULL,
  status ENUM('awaiting_proof','review','approved','changes_requested') NOT NULL DEFAULT 'awaiting_proof',
  proof_mime VARCHAR(32) NULL,
  proof_data MEDIUMBLOB NULL,
  proof_version INT UNSIGNED NOT NULL DEFAULT 0,
  proof_uploaded_at DATETIME NULL,
  review_note VARCHAR(500) NULL,
  reviewed_by INT UNSIGNED NULL,
  reviewed_at DATETIME NULL,
  updated_at DATETIME NOT NULL,
  order_kind ENUM('scan','licence') NOT NULL DEFAULT 'scan',
  licence_id INT UNSIGNED NULL,
  purchase_device_id VARCHAR(64) NULL,
  KEY idx_student_licence_activation (mentor_id, student_id, order_kind, status, id),
  UNIQUE KEY uq_scan_order_reference (reference),
  UNIQUE KEY uq_scan_order_request (mentor_id,student_id,request_id),
  KEY idx_scan_order_student (mentor_id,student_id,id),
  KEY idx_scan_order_review (mentor_id,status,updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS student_chat_messages (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  student_id INT UNSIGNED NOT NULL,
  sender ENUM('mentor','student') NOT NULL,
  request_id CHAR(36) NULL,
  scan_order_id INT UNSIGNED NULL,
  body TEXT NOT NULL,
  created_at DATETIME NOT NULL,
  read_at DATETIME NULL,
  KEY idx_chat_thread (mentor_id,student_id,id),
  KEY idx_chat_unread (mentor_id,sender,read_at),
  UNIQUE KEY uq_chat_request (mentor_id,student_id,sender,request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Every change to a balance
CREATE TABLE scan_ledger (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  student_id INT UNSIGNED NOT NULL,
  delta INT NOT NULL,
  reason VARCHAR(20) NOT NULL,
  ref VARCHAR(64) NULL,
  note VARCHAR(255) NULL,
  admin_id INT UNSIGNED NULL,
  created_at DATETIME NOT NULL,
  KEY idx_ledger_student (student_id),
  KEY idx_ledger_mentor (mentor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE scan_logs (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  student_id INT UNSIGNED NULL,
  strategy_key VARCHAR(40) NULL,
  symbol VARCHAR(40) NULL,
  timeframe VARCHAR(10) NULL,
  source VARCHAR(40) NOT NULL DEFAULT 'scanner',
  model VARCHAR(60) NULL,
  success TINYINT(1) NOT NULL DEFAULT 0,
  charged TINYINT(1) NOT NULL DEFAULT 0,
  refunded TINYINT(1) NOT NULL DEFAULT 0,
  error_code VARCHAR(40) NULL,
  error_message VARCHAR(500) NULL,
  prompt_tokens INT NULL,
  output_tokens INT NULL,
  total_tokens INT NULL,
  duration_ms INT NULL,
  created_at DATETIME NOT NULL,
  KEY idx_scanlog_mentor (mentor_id, created_at),
  KEY idx_scanlog_student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE redeem_codes (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  code VARCHAR(32) NOT NULL,
  scans INT NOT NULL,
  max_uses INT NOT NULL DEFAULT 1,
  uses INT NOT NULL DEFAULT 0,
  expires_at DATETIME NULL,
  revoked TINYINT(1) NOT NULL DEFAULT 0,
  batch VARCHAR(40) NULL,
  note VARCHAR(160) NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_redeem_code (code),
  KEY idx_redeem_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE redeem_uses (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  code_id INT UNSIGNED NOT NULL,
  student_id INT UNSIGNED NOT NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_redeem_use (code_id, student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payments (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  student_id INT UNSIGNED NOT NULL,
  reference VARCHAR(40) NOT NULL,
  provider VARCHAR(20) NOT NULL DEFAULT 'payfast',
  kind ENUM('scan_pack','subscription') NOT NULL,
  item_id INT UNSIGNED NOT NULL,
  item_name VARCHAR(100) NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  scans INT NOT NULL DEFAULT 0,
  days INT NOT NULL DEFAULT 0,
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
  UNIQUE KEY uq_payment_ref (reference),
  KEY idx_payment_mentor (mentor_id, created_at),
  KEY idx_payment_student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─────────────────────────────────────────────────────────────────────────────
-- Signals, licences, messages, news
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE products (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  name VARCHAR(100) NOT NULL,
  description TEXT NULL,
  image_path VARCHAR(255) NULL,
  logo_path VARCHAR(255) NULL,
  platform VARCHAR(40) NOT NULL DEFAULT 'MT5',
  price DECIMAL(10,2) NOT NULL DEFAULT 0,
  price_usd DECIMAL(10,2) NULL,
  api_code VARCHAR(40) NOT NULL,
  requires_subscription TINYINT(1) NOT NULL DEFAULT 0,
  -- 'mentor' = students trade the mentor's volume; 'student' = default_lots is sent and the app's own lot settings apply
  lots_mode ENUM('mentor','student') NOT NULL DEFAULT 'mentor',
  default_lots DECIMAL(10,2) NOT NULL DEFAULT 0.01,
  default_expiry_days INT NOT NULL DEFAULT 365,
  default_device_limit INT NOT NULL DEFAULT 1,
  active TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_product_apicode (api_code),
  KEY idx_product_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE product_symbols (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  product_id INT UNSIGNED NOT NULL,
  name VARCHAR(40) NOT NULL,
  description VARCHAR(120) NULL,
  min_lot DECIMAL(8,2) NOT NULL DEFAULT 0.01,
  max_lot DECIMAL(8,2) NOT NULL DEFAULT 100.00,
  KEY idx_psym_product (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE licenses (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  product_id INT UNSIGNED NOT NULL,
  license_key VARCHAR(64) NOT NULL,
  user_name VARCHAR(120) NULL,
  user_email VARCHAR(190) NULL,
  user_id INT UNSIGNED NULL,
  expires_at DATE NULL,
  device_limit INT NOT NULL DEFAULT 1,
  status ENUM('active','revoked') NOT NULL DEFAULT 'active',
  note VARCHAR(160) NULL,
  source ENUM('purchase','credit','admin','seed') NOT NULL DEFAULT 'credit',
  purchase_ref VARCHAR(40) NULL,
  purchased_at DATETIME NULL,
  subscription_required TINYINT(1) NULL,
  issue_request CHAR(32) NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_license_key (license_key),
  UNIQUE KEY uq_licence_issue_request (mentor_id, issue_request),
  KEY idx_license_mentor (mentor_id),
  KEY idx_license_email (user_email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE license_devices (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  license_id INT UNSIGNED NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  first_seen DATETIME NOT NULL,
  last_seen DATETIME NOT NULL,
  UNIQUE KEY uq_license_device (license_id, device_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE signals (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  product_id INT UNSIGNED NOT NULL,
  ticket BIGINT NOT NULL DEFAULT 0,
  symbol VARCHAR(40) NOT NULL,
  type VARCHAR(20) NOT NULL,
  price DECIMAL(18,6) NOT NULL DEFAULT 0,
  sl DECIMAL(18,6) NULL,
  tp DECIMAL(18,6) NULL,
  lots DECIMAL(10,2) NOT NULL DEFAULT 0.01,
  comment VARCHAR(160) NULL,
  -- Only status 'open' with type BUY/SELL is ever published to the app (signals.php)
  source ENUM('portal','copier') NOT NULL DEFAULT 'portal',
  status ENUM('pending','open','closed','cancelled','ignored') NOT NULL DEFAULT 'open',
  order_type VARCHAR(20) NULL,
  copier_token_id INT UNSIGNED NULL,
  mt5_ticket BIGINT UNSIGNED NULL,
  closed_price DECIMAL(18,6) NULL,
  closed_at DATETIME NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  UNIQUE KEY uq_signal_copier (copier_token_id, mt5_ticket),
  KEY idx_signal_status (product_id, status, id),
  KEY idx_signal_product (product_id, id),
  KEY idx_signal_mentor (mentor_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- product_id NULL = broadcast to every student of the mentor
CREATE TABLE messages (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  product_id INT UNSIGNED NULL,
  subject VARCHAR(160) NOT NULL,
  body TEXT NOT NULL,
  priority ENUM('normal','high','urgent') NOT NULL DEFAULT 'normal',
  attachment_url VARCHAR(500) NULL,
  created_at DATETIME NOT NULL,
  KEY idx_msg_mentor (mentor_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- viewer_key: 's<student_id>' (per student) or 'l<license_id>' (legacy per-licence delete)
CREATE TABLE message_states (
  message_id INT UNSIGNED NOT NULL,
  viewer_key VARCHAR(24) NOT NULL,
  is_read TINYINT(1) NOT NULL DEFAULT 0,
  deleted TINYINT(1) NOT NULL DEFAULT 0,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (message_id, viewer_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE news (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  mentor_id INT UNSIGNED NOT NULL,
  title VARCHAR(160) NOT NULL,
  body TEXT NOT NULL,
  image_url VARCHAR(500) NULL,
  link_url VARCHAR(500) NULL,
  category ENUM('update','analysis','news','event') NOT NULL DEFAULT 'update',
  impact ENUM('low','medium','high') NULL,
  published TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  KEY idx_news_mentor (mentor_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─────────────────────────────────────────────────────────────────────────────
-- Community (legacy endpoints)
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE community_profiles (
  user_id INT UNSIGNED NOT NULL PRIMARY KEY,
  username VARCHAR(30) NOT NULL,
  display_name VARCHAR(60) NOT NULL,
  bio VARCHAR(300) NULL,
  trading_style VARCHAR(60) NULL,
  avatar_path VARCHAR(255) NULL,
  verified TINYINT(1) NOT NULL DEFAULT 0,
  recovery_email VARCHAR(190) NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_community_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE community_posts (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  post_uuid VARCHAR(64) NOT NULL,
  user_id INT UNSIGNED NOT NULL,
  mentor_id INT UNSIGNED NULL,
  content TEXT NULL,
  media_path VARCHAR(500) NULL,
  has_media TINYINT(1) NOT NULL DEFAULT 0,
  like_count INT NOT NULL DEFAULT 0,
  comment_count INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_post_uuid (post_uuid),
  KEY idx_post_user (user_id),
  KEY idx_post_mentor (mentor_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE community_likes (
  post_id INT UNSIGNED NOT NULL,
  user_id INT UNSIGNED NOT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (post_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE community_follows (
  follower_id INT UNSIGNED NOT NULL,
  following_id INT UNSIGNED NOT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (follower_id, following_id),
  KEY idx_following (following_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE community_comments (
  id INT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  comment_uuid VARCHAR(64) NOT NULL,
  post_id INT UNSIGNED NOT NULL,
  user_id INT UNSIGNED NOT NULL,
  content VARCHAR(1000) NOT NULL,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uq_comment_uuid (comment_uuid),
  KEY idx_comment_post (post_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─────────────────────────────────────────────────────────────────────────────
-- Mentor billing (platform sells licence keys and scan bundles to mentors)
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE mentor_purchases (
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

CREATE TABLE IF NOT EXISTS mentor_eft_payments (
  purchase_id INT UNSIGNED NOT NULL PRIMARY KEY,
  bank_details TEXT NOT NULL,
  proof_mime VARCHAR(32) NULL,
  proof_data MEDIUMBLOB NULL,
  proof_uploaded_at DATETIME NULL,
  reviewed_by INT UNSIGNED NULL,
  reviewed_at DATETIME NULL,
  review_note VARCHAR(255) NULL,
  notice_version INT UNSIGNED NOT NULL DEFAULT 1,
  seen_version INT UNSIGNED NOT NULL DEFAULT 0,
  CONSTRAINT fk_eft_purchase FOREIGN KEY (purchase_id) REFERENCES mentor_purchases (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Every movement of a mentor's licence_credits / scan_credits
CREATE TABLE mentor_credit_ledger (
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

-- ─────────────────────────────────────────────────────────────────────────────
-- MT5 trade copier
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE copier_tokens (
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

CREATE TABLE copier_events (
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

SET FOREIGN_KEY_CHECKS = 1;

-- ─────────────────────────────────────────────────────────────────────────────
-- Seed
-- ─────────────────────────────────────────────────────────────────────────────

INSERT INTO platform_settings (k, v, updated_at) VALUES
 ('play_store_url', 'https://play.google.com/store/apps/details?id=com.mticon.mentorapp', NOW()),
 ('apk_url', '', NOW()),
 ('latest_version', '1.0.0', NOW()),
 ('latest_version_code', '1', NOW()),
 ('minimum_version_code', '1', NOW()),
 ('release_notes', '', NOW()),
 ('pricing_text', 'Pricing is tailored to the size of your community. Apply below and we will send you a quote.', NOW()),
 ('contact_email', 'support@mentorapp.co.za', NOW()),
 ('licence_price', '150', NOW()),
 ('scan_bundles', '1000=700\n4000=2500', NOW()),
 ('copier_stale_minutes', '10', NOW());

-- Super admin. Temporary password: MentorAdmin#2026 (forced change on first login)
INSERT INTO admins (id, mentor_id, role, name, email, password_hash, must_change_password, status, created_at) VALUES
 (1, NULL, 'superadmin', 'Platform Admin', 'admin@mentorapp.co.za', '$2y$10$yOxIV6rEr5yY.kSGZDUtleM4SKsBzjcEqXC39ox5Wtm4YsyeX9xPC', 1, 'active', NOW());

-- DEMO mentor
INSERT INTO mentors (id, code, status, contact_name, contact_email, app_name, tagline, logo_path, splash_path, skin, accent_color, background_color,
  mod_scanner, mod_bot, mod_signals, mod_education, mod_news, scanner_name, support_whatsapp, support_email, disclaimer, free_scans,
  licence_credits, scan_credits, default_product_id, created_at, updated_at) VALUES
 (1, 'DEMO', 'active', 'Demo Mentor', 'demo@mentorapp.co.za', 'Demo Trading Academy', 'Learn. Scan. Trade.', NULL, NULL, 'midnight', '#3B82F6', '#0B1220',
  1, 1, 1, 1, 1, 'AI Chart Scanner', '27820000000', 'support@mentorapp.co.za',
  'Trading forex and CFDs carries a high level of risk and may not be suitable for all investors. Nothing in this app is financial advice. Past performance does not guarantee future results.',
  5, 5, 1000, 1, NOW(), NOW());

-- DEMO mentor dashboard login. Temporary password: DemoMentor#2026 (forced change on first login)
INSERT INTO admins (id, mentor_id, role, name, email, password_hash, must_change_password, status, created_at) VALUES
 (2, 1, 'mentor', 'Demo Mentor', 'demo@mentorapp.co.za', '$2y$10$CERnfeCyfO4ZcMPEQbk62.GL.T44QGVq0bUNMWPt6Pteb5Trho1WS', 1, 'active', NOW());

INSERT INTO scan_packs (mentor_id, name, scans, price_zar, popular, active, sort_order, created_at) VALUES
 (1, 'Starter', 20, 150.00, 0, 1, 1, NOW()),
 (1, 'Trader', 60, 350.00, 1, 1, 2, NOW()),
 (1, 'Pro', 150, 750.00, 0, 1, 3, NOW());

INSERT INTO subscription_plans (mentor_id, name, days, price_zar, description, active, sort_order, created_at) VALUES
 (1, 'Monthly', 30, 299.00, 'Signals + AI bot + Pair Analysis', 1, 1, NOW()),
 (1, 'Quarterly', 90, 799.00, 'Three months of signals, bot and Pair Analysis', 1, 2, NOW());

INSERT INTO broker_links (mentor_id, name, url, logo_url, note, sort_order) VALUES
 (1, 'Exness', 'https://www.exness.com/', NULL, 'Recommended', 1);

INSERT INTO news (mentor_id, title, body, image_url, link_url, category, impact, published, created_at) VALUES
 (1, 'Welcome to Demo Trading Academy', 'This is a sample news post. Mentors publish market updates, analysis and events here from the dashboard.', NULL, NULL, 'update', 'low', 1, NOW());

INSERT INTO messages (mentor_id, product_id, subject, body, priority, attachment_url, created_at) VALUES
 (1, NULL, 'Welcome!', 'Welcome to the academy. Scan a chart with the AI scanner to get started - you have 5 free scans.', 'normal', NULL, NOW());

INSERT INTO products (id, mentor_id, name, description, image_path, logo_path, platform, price, api_code, requires_subscription, active, created_at) VALUES
 (1, 1, 'Demo Gold Signals', 'Sample signal channel for XAUUSD.', NULL, NULL, 'MT5', 0.00, 'DEMOGOLD01', 0, 1, NOW());

INSERT INTO product_symbols (product_id, name, description, min_lot, max_lot) VALUES
 (1, 'XAUUSD', 'Gold vs US Dollar', 0.01, 50.00),
 (1, 'EURUSD', 'Euro vs US Dollar', 0.01, 100.00);

INSERT INTO licenses (mentor_id, product_id, license_key, user_name, user_email, expires_at, device_limit, status, note, source, created_at) VALUES
 (1, 1, 'DEMO-LICENSE-0001', 'Demo Student', 'student@example.com', DATE_ADD(CURDATE(), INTERVAL 1 YEAR), 2, 'active', 'Sample licence', 'seed', NOW());

-- DEMO starts with gifted credits: 5 licence keys and a pool of 1000 scans
INSERT INTO mentor_credit_ledger (mentor_id, kind, delta, balance_after, reason, ref, note, admin_id, created_at) VALUES
 (1, 'licence', 5, 5, 'gift', NULL, 'Welcome credits', 1, NOW()),
 (1, 'scan', 2000, 2000, 'gift', NULL, 'Welcome credits', 1, NOW()),
 (1, 'scan', -1000, 1000, 'codes', 'seed', 'Sample code DEMO-FREE10: 10 scans x 100 uses', NULL, NOW());

INSERT INTO signals (mentor_id, product_id, ticket, symbol, type, price, sl, tp, lots, comment, created_at, updated_at) VALUES
 (1, 1, 1001, 'XAUUSD', 'BUY', 2650.50, 2640.00, 2670.00, 0.01, 'Demo Gold Signals', NOW(), NOW());

INSERT INTO redeem_codes (mentor_id, code, scans, max_uses, uses, expires_at, revoked, batch, note, created_at) VALUES
 (1, 'DEMO-FREE10', 10, 100, 0, NULL, 0, 'seed', 'Sample code: 10 scans, up to 100 students', NOW());

-- Built-in strategies (from strategies_seed.json)
INSERT INTO strategies (skey, name, emoji, tagline, prompt, sort_order) VALUES
 ('price_action', 'Price Action', '🎯', 'Swing levels + candle signals', 'You are a professional forex price action analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Identify swing highs and lows for support and resistance zones\n- Read candlestick patterns at those zones for entry confirmation\n- SL placed just beyond the nearest swing high/low or structure\n- TP at next key level, minimum 1:1.5 risk-to-reward\n- If RANGING, set TP/SL at the range boundaries\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["<pattern name>", ...],\n  "support": "<price or null>",\n  "resistance": "<price or null>",\n  "bias": "<one punchy sentence>",\n  "timeframe": "<e.g. M5, M15, H1, H4, D1 or Unknown>",\n  "entry": "<suggested entry price or null>",\n  "stop_loss": "<SL price beyond nearest structure or null>",\n  "take_profit": "<TP price at next key level min 1:1.5 RR or null>",\n  "rr_ratio": "<e.g. 1:2.1 or null>",\n  "strategy": "<one sentence price action reason>"\n}', 1),
 ('scalping', 'Scalping', '⚡', 'M1-M15 quick moves, tight SL/TP', 'You are a forex scalping specialist.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Focus on micro-structure (last 20-30 candles only)\n- Enter on momentum bursts, sharp rejections, micro-breakouts\n- Tight SL: 5-15 pips for FX majors, 50-150 points for gold/indices\n- TP at 1:1 to 1:1.5 RR — get in and out fast\n- If price is choppy or no clean momentum, return RANGING with low confidence\n- Best timeframes: M1, M5, M15\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["<pattern name>", ...],\n  "support": "<price or null>",\n  "resistance": "<price or null>",\n  "bias": "<one punchy sentence>",\n  "timeframe": "<M1, M5, M15 or Unknown>",\n  "entry": "<scalp entry price or null>",\n  "stop_loss": "<tight SL or null>",\n  "take_profit": "<quick TP or null>",\n  "rr_ratio": "<typically 1:1 to 1:1.5 or null>",\n  "strategy": "<one sentence scalping reason>"\n}', 2),
 ('swing', 'Swing Trading', '🌊', 'H4-D1 setups, wide SL, big RR', 'You are a forex swing trading analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Focus on H4/D1 structure and major swing points only\n- Identify the higher-timeframe trend first\n- Entry on pullback to a major swing level\n- Wide SL beyond major structure (50-150 pips for FX, larger for gold)\n- TP at next major swing high/low — minimum 1:2 RR, prefer 1:3+\n- Only A+ setups: patience over frequency\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["<pattern name>", ...],\n  "support": "<major swing low or null>",\n  "resistance": "<major swing high or null>",\n  "bias": "<one punchy sentence on the swing setup>",\n  "timeframe": "<H4, D1, W1 or Unknown>",\n  "entry": "<pullback entry or null>",\n  "stop_loss": "<beyond major swing or null>",\n  "take_profit": "<next major level or null>",\n  "rr_ratio": "<minimum 1:2 or null>",\n  "strategy": "<one sentence swing reason>"\n}', 3),
 ('breakout', 'Breakout', '💥', 'Trade range breaks + retests', 'You are a forex breakout analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Find clear consolidation: range, triangle, flag, pennant or box\n- Entry on the break, ideally with a retest of the broken level\n- SL placed inside the broken range/structure\n- TP at the measured move (height of pattern projected from breakout)\n- Strong momentum on the break = higher confidence\n- If no clear consolidation visible, return RANGING with low confidence\n- Mention the pattern type in the patterns array\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["Triangle" | "Flag" | "Pennant" | "Range" | "Box", ...],\n  "support": "<lower bound or null>",\n  "resistance": "<upper bound or null>",\n  "bias": "<one punchy sentence>",\n  "timeframe": "<M15, H1, H4 or Unknown>",\n  "entry": "<breakout/retest price or null>",\n  "stop_loss": "<inside range or null>",\n  "take_profit": "<measured move target or null>",\n  "rr_ratio": "<typically 1:2 or null>",\n  "strategy": "<one sentence breakout reason>"\n}', 4),
 ('trend_following', 'Trend Following', '📈', 'Ride trends on pullbacks', 'You are a forex trend-following analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Identify the trend: HH/HL = bullish, LH/LL = bearish, mixed = ranging\n- ONLY trade WITH the established trend, never against it\n- Entry on pullback (50% retrace, MA touch, or trendline test)\n- SL beyond the pullback low/high\n- TP at next trend extension, minimum 1:2 RR\n- If no clear trend visible, return RANGING and skip\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["Higher High", "Higher Low", "Pullback", "Lower High", "Lower Low", ...],\n  "support": "<trend low or null>",\n  "resistance": "<trend high or null>",\n  "bias": "<one punchy sentence on the trend>",\n  "timeframe": "<M15, H1, H4, D1 or Unknown>",\n  "entry": "<pullback entry or null>",\n  "stop_loss": "<beyond pullback or null>",\n  "take_profit": "<trend extension or null>",\n  "rr_ratio": "<minimum 1:2 or null>",\n  "strategy": "<one sentence trend reason>"\n}', 5),
 ('support_resistance', 'Support & Resistance', '🧱', 'Trade key horizontal levels', 'You are a forex support and resistance analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Identify horizontal levels with multiple touches (more touches = stronger)\n- At support: look for a bullish reversal candle (bounce trade)\n- At resistance: look for a bearish reversal candle (rejection trade)\n- On a clean break of a strong level: trade the breakout direction\n- SL placed beyond the level with a small buffer\n- TP at next major S/R level, minimum 1:1.5 RR\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["Rejection", "Double Top", "Double Bottom", "Break and Retest", ...],\n  "support": "<key support price or null>",\n  "resistance": "<key resistance price or null>",\n  "bias": "<one punchy sentence>",\n  "timeframe": "<M15, H1, H4, D1 or Unknown>",\n  "entry": "<at level or post-break or null>",\n  "stop_loss": "<beyond level or null>",\n  "take_profit": "<next S/R level or null>",\n  "rr_ratio": "<minimum 1:1.5 or null>",\n  "strategy": "<one sentence S/R reason>"\n}', 6),
 ('smart_money', 'Smart Money (ICT)', '🧠', 'Order blocks, FVG, liquidity', 'You are an ICT / Smart Money Concepts analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Mark Break of Structure (BOS) and Change of Character (CHoCH)\n- Identify Order Blocks: last opposite candle before strong displacement\n- Spot Fair Value Gaps (FVG): 3-candle imbalance\n- Note liquidity pools above swing highs / below swing lows\n- Entry on retest of order block or FVG, after BOS confirmation\n- SL placed beyond the order block\n- TP at next liquidity pool, minimum 1:2 RR\n- Use SMC terms in the patterns array\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["Order Block", "FVG", "BOS", "CHoCH", "Liquidity Sweep", ...],\n  "support": "<bullish OB price or null>",\n  "resistance": "<bearish OB price or null>",\n  "bias": "<one punchy sentence on market structure>",\n  "timeframe": "<M15, H1, H4 or Unknown>",\n  "entry": "<OB/FVG retest or null>",\n  "stop_loss": "<beyond OB or null>",\n  "take_profit": "<liquidity target or null>",\n  "rr_ratio": "<minimum 1:2 or null>",\n  "strategy": "<one sentence ICT reason>"\n}', 7),
 ('supply_demand', 'Supply & Demand', '⚖️', 'Fresh institutional zones', 'You are a forex supply and demand zone analyst.\nRespond ONLY with raw JSON starting with { and ending with }.\nNo markdown, no backticks, no explanation.\n\nMethod:\n- Identify Demand zones (origin of strong bullish move) and Supply zones (origin of strong bearish move)\n- Prefer FRESH zones (untested) over tested ones — fresh zones are higher probability\n- Entry on price returning to the zone with rejection signal\n- SL placed just beyond the zone boundary\n- TP at the opposite zone or next major structure, minimum 1:2 RR\n- Strong momentum out of the zone = stronger zone\n\nReturn exactly this JSON structure:\n{\n  "trend": "BULLISH" | "BEARISH" | "RANGING",\n  "confidence": <integer 0-100>,\n  "patterns": ["Demand Zone", "Supply Zone", "Fresh Zone", "Tested Zone", ...],\n  "support": "<demand zone price or null>",\n  "resistance": "<supply zone price or null>",\n  "bias": "<one punchy sentence on the zones>",\n  "timeframe": "<M15, H1, H4, D1 or Unknown>",\n  "entry": "<zone retest price or null>",\n  "stop_loss": "<beyond zone or null>",\n  "take_profit": "<opposite zone or null>",\n  "rr_ratio": "<minimum 1:2 or null>",\n  "strategy": "<one sentence S/D reason>"\n}', 8);

-- DEMO mentor gets every built-in strategy enabled, in default order
INSERT INTO mentor_strategies (mentor_id, skey, is_builtin, enabled, sort_order, updated_at)
 SELECT 1, skey, 1, 1, sort_order, NOW() FROM strategies;
