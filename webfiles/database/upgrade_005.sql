-- MentorApp upgrade 005: unread bank transfer activity for the super-admin queue.
-- Run once after upgrade_004.sql. New installs already include both columns.

ALTER TABLE mentor_eft_payments
  ADD COLUMN notice_version INT UNSIGNED NOT NULL DEFAULT 1,
  ADD COLUMN seen_version INT UNSIGNED NOT NULL DEFAULT 0;
