-- MentorApp upgrade 003: per-mentor app layout & style ("Mentor OS" home screen).
-- Run ONCE after upgrade_002.sql (phpMyAdmin > Import). New installs: mentorapp.sql already contains it.

SET NAMES utf8mb4;

ALTER TABLE mentors
  ADD COLUMN layout_json TEXT NULL AFTER background_color;

-- NULL means "all defaults" (command template, aurora background, glass cards, ...); nothing else to migrate.
