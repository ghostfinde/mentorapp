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
  body TEXT NOT NULL,
  created_at DATETIME NOT NULL,
  read_at DATETIME NULL,
  KEY idx_chat_thread (mentor_id,student_id,id),
  KEY idx_chat_unread (mentor_id,sender,read_at),
  UNIQUE KEY uq_chat_request (mentor_id,student_id,sender,request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
