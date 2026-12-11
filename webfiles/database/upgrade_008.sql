-- Per-key subscription policy and retry-safe one-at-a-time issuance.
-- NULL policy preserves the product policy on keys that already exist.
ALTER TABLE licenses
  ADD COLUMN subscription_required TINYINT(1) NULL,
  ADD COLUMN issue_request CHAR(32) NULL,
  ADD UNIQUE KEY uq_licence_issue_request (mentor_id, issue_request);
