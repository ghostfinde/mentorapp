-- Optional USD retail prices and USD payment snapshots. Existing orders retain their rand amounts.
ALTER TABLE scan_packs ADD COLUMN price_usd DECIMAL(10,2) NULL AFTER price_zar;
ALTER TABLE products ADD COLUMN price_usd DECIMAL(10,2) NULL AFTER price;
ALTER TABLE student_scan_orders ADD COLUMN amount_usd DECIMAL(10,2) NULL AFTER amount_zar;
