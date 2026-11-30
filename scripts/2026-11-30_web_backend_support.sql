-- B1/B7/B8/B9/B13/B15 after develop merge. PostgreSQL; safe to rerun. Does not reset data or add enum CHECKs.
BEGIN;
ALTER TABLE products ADD COLUMN IF NOT EXISTS color varchar(100);
ALTER TABLE products ADD COLUMN IF NOT EXISTS description text;
ALTER TABLE products ADD COLUMN IF NOT EXISTS label_printed_at timestamptz;
ALTER TABLE products ADD COLUMN IF NOT EXISTS label_printed_by uuid;
ALTER TABLE products ADD COLUMN IF NOT EXISTS donated_to_organization_id uuid;
ALTER TABLE brands ADD COLUMN IF NOT EXISTS country varchar(100);
ALTER TABLE organization_profiles ADD COLUMN IF NOT EXISTS verification_note text;
ALTER TABLE accounts ADD COLUMN IF NOT EXISTS ban_suggestion_dismissed_at timestamptz;
ALTER TABLE accounts ADD COLUMN IF NOT EXISTS ban_suggestion_dismissed_by uuid;

CREATE INDEX IF NOT EXISTS idx_products_unprinted_labels
    ON products (warehouse_id, created_at, id) WHERE label_printed_at IS NULL;

-- Existing develop stores ship-back tracking/status. Reuse those columns.
-- Allow the new GHN_RECIPIENT value without reintroducing enum CHECK constraints.
ALTER TABLE return_requests DROP CONSTRAINT IF EXISTS return_requests_ship_back_payment_method_check;
CREATE INDEX IF NOT EXISTS idx_return_ship_back_tracking
    ON return_requests (ship_back_tracking_code) WHERE ship_back_tracking_code IS NOT NULL;

-- Recover the already-stored consignment description for legacy products only.
-- Existing product descriptions, including intentionally empty strings, are preserved.
UPDATE products p
SET description = f.description
FROM consignment_receipts receipt
JOIN consignment_forms f ON f.id = receipt.consignment_form_id
WHERE p.consignment_receipt_id = receipt.id AND p.description IS NULL;

-- W2: repair ONLY the known demo request if it still has the obsolete payload.
-- address/contactPhone are editable profile data, not legal-change fields.
UPDATE organization_legal_change_requests r
SET proposed_changes = jsonb_build_object(
    'legalName', p.legal_name || ' - Chi nhánh cộng đồng',
    'representative', jsonb_build_object('position', 'Giám đốc điều hành'))
FROM organization_profiles p
WHERE r.id = '2c000000-0000-4000-8000-000000000001'::uuid
  AND r.organization_id = p.account_id
  AND r.organization_id = '2a000000-0000-4000-8000-000000000031'::uuid
  AND r.status = 'PENDING'
  AND r.proposed_changes ?| ARRAY['address', 'contactPhone'];
COMMIT;
