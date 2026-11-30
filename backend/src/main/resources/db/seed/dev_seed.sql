-- Controlled Development-Only Seed Data (DEMO FIXTURES ONLY)
-- Do NOT execute in production environments.
-- Scenarios included:
--   1. Clean invoice matching PO-2026-001 (Acme Cloud Services Inc.)
--   2. Invoice with amount discrepancy against PO-2026-002 (Northwind Office Supplies Ltd.)
--   3. Multiple invoices referencing the same PO-2026-002 (partial invoice split)

INSERT INTO vendors (vendor_code, legal_name, display_name, email, phone, tax_identifier, tax_identifier_type, city, state, postal_code, country_code, status, created_at, updated_at, version)
VALUES
    ('DEMO-VEND-001', 'Acme Cloud Services Inc.', 'Acme Cloud', 'billing@acmecloud.example', '+1-555-0101', 'US-94-1000001', 'EIN', 'San Francisco', 'CA', '94105', 'US', 'ACTIVE', NOW(), NOW(), 0),
    ('DEMO-VEND-002', 'Northwind Office Supplies Ltd.', 'Northwind Supplies', 'ap@northwind.example', '+1-555-0102', 'US-94-1000002', 'EIN', 'Seattle', 'WA', '98101', 'US', 'ACTIVE', NOW(), NOW(), 0),
    ('DEMO-VEND-003', 'Contoso Logistics GmbH', 'Contoso Logistics', 'invoices@contoso.example', '+49-30-5550103', 'DE123456789', 'VAT', 'Berlin', 'BE', '10115', 'DE', 'PENDING', NOW(), NOW(), 0)
ON CONFLICT (vendor_code) DO NOTHING;

INSERT INTO purchase_orders (vendor_id, po_number, po_date, expected_delivery_date, status, currency_code, subtotal_amount, tax_amount, shipping_amount, discount_amount, total_amount, notes, created_at, updated_at, version)
VALUES
    ((SELECT id FROM vendors WHERE vendor_code = 'DEMO-VEND-001'), 'DEMO-PO-2026-001', '2026-11-01', '2026-11-15', 'ISSUED', 'USD', 1000.0000, 80.0000, 0.0000, 0.0000, 1080.0000, 'DEMO: Annual cloud compute reservation', NOW(), NOW(), 0),
    ((SELECT id FROM vendors WHERE vendor_code = 'DEMO-VEND-002'), 'DEMO-PO-2026-002', '2026-11-05', '2026-11-20', 'PARTIALLY_INVOICED', 'USD', 500.0000, 40.0000, 20.0000, 0.0000, 560.0000, 'DEMO: Office hardware & supplies', NOW(), NOW(), 0),
    ((SELECT id FROM vendors WHERE vendor_code = 'DEMO-VEND-003'), 'DEMO-PO-2026-003', '2026-11-10', '2026-11-25', 'DRAFT', 'EUR', 2000.0000, 380.0000, 50.0000, 0.0000, 2430.0000, 'DEMO: Freight forwarding contract', NOW(), NOW(), 0)
ON CONFLICT (vendor_id, po_number) DO NOTHING;

INSERT INTO purchase_order_items (purchase_order_id, line_number, item_code, description, quantity, unit_of_measure, unit_price, tax_rate, tax_amount, line_subtotal, line_total, created_at, updated_at)
VALUES
    ((SELECT id FROM purchase_orders WHERE po_number = 'DEMO-PO-2026-001'), 1, 'CLD-GPU-01', 'Managed Compute Cluster (Monthly)', 10.0000, 'UNIT', 100.0000, 8.0000, 80.0000, 1000.0000, 1080.0000, NOW(), NOW()),
    ((SELECT id FROM purchase_orders WHERE po_number = 'DEMO-PO-2026-002'), 1, 'OFF-MON-27', '27-inch Ergonomic Monitor', 2.0000, 'EA', 200.0000, 8.0000, 32.0000, 400.0000, 432.0000, NOW(), NOW()),
    ((SELECT id FROM purchase_orders WHERE po_number = 'DEMO-PO-2026-002'), 2, 'OFF-DOC-01', 'USB-C Docking Station', 1.0000, 'EA', 100.0000, 8.0000, 8.0000, 100.0000, 108.0000, NOW(), NOW()),
    ((SELECT id FROM purchase_orders WHERE po_number = 'DEMO-PO-2026-003'), 1, 'LOG-FRT-EU', 'EU Pallet Freight', 4.0000, 'PALLET', 500.0000, 19.0000, 380.0000, 2000.0000, 2380.0000, NOW(), NOW())
ON CONFLICT (purchase_order_id, line_number) DO NOTHING;

-- Demo Invoices (guarded by storage_key check for idempotency)
INSERT INTO invoices (invoice_number, normalized_invoice_number, vendor_id, invoice_date, due_date, purchase_order_reference, currency_code, subtotal_amount, tax_amount, shipping_amount, discount_amount, total_amount, processing_status, decision_status, source_file_name, storage_key, file_content_type, file_size_bytes, file_sha256, created_at, updated_at, version)
SELECT 'DEMO-INV-1001', 'DEMOINV1001', v.id, '2026-11-16', '2026-12-16', 'DEMO-PO-2026-001', 'USD', 1000.0000, 80.0000, 0.0000, 0.0000, 1080.0000, 'NOT_STARTED', 'PENDING', 'demo-acme-inv-1001.pdf', 'demo/acme/demo-inv-1001.pdf', 'application/pdf', 102400, 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', NOW(), NOW(), 0
FROM vendors v
WHERE v.vendor_code = 'DEMO-VEND-001'
  AND NOT EXISTS (SELECT 1 FROM invoices WHERE storage_key = 'demo/acme/demo-inv-1001.pdf');

INSERT INTO invoices (invoice_number, normalized_invoice_number, vendor_id, invoice_date, due_date, purchase_order_reference, currency_code, subtotal_amount, tax_amount, shipping_amount, discount_amount, total_amount, processing_status, decision_status, source_file_name, storage_key, file_content_type, file_size_bytes, file_sha256, created_at, updated_at, version)
SELECT 'DEMO-INV-2001', 'DEMOINV2001', v.id, '2026-11-18', '2026-12-18', 'DEMO-PO-2026-002', 'USD', 450.0000, 36.0000, 20.0000, 0.0000, 506.0000, 'NOT_STARTED', 'PENDING', 'demo-northwind-inv-2001.pdf', 'demo/northwind/demo-inv-2001.pdf', 'application/pdf', 98304, 'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb', NOW(), NOW(), 0
FROM vendors v
WHERE v.vendor_code = 'DEMO-VEND-002'
  AND NOT EXISTS (SELECT 1 FROM invoices WHERE storage_key = 'demo/northwind/demo-inv-2001.pdf');

INSERT INTO invoices (invoice_number, normalized_invoice_number, vendor_id, invoice_date, due_date, purchase_order_reference, currency_code, subtotal_amount, tax_amount, shipping_amount, discount_amount, total_amount, processing_status, decision_status, source_file_name, storage_key, file_content_type, file_size_bytes, file_sha256, created_at, updated_at, version)
SELECT 'DEMO-INV-2002', 'DEMOINV2002', v.id, '2026-11-22', '2026-12-22', 'DEMO-PO-2026-002', 'USD', 100.0000, 8.0000, 0.0000, 0.0000, 108.0000, 'NOT_STARTED', 'PENDING', 'demo-northwind-inv-2002.pdf', 'demo/northwind/demo-inv-2002.pdf', 'application/pdf', 81920, 'cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc', NOW(), NOW(), 0
FROM vendors v
WHERE v.vendor_code = 'DEMO-VEND-002'
  AND NOT EXISTS (SELECT 1 FROM invoices WHERE storage_key = 'demo/northwind/demo-inv-2002.pdf');

INSERT INTO invoice_items (invoice_id, line_number, item_code, description, quantity, unit_of_measure, unit_price, tax_rate, tax_amount, line_subtotal, line_total, created_at, updated_at)
VALUES
    ((SELECT id FROM invoices WHERE storage_key = 'demo/acme/demo-inv-1001.pdf'), 1, 'CLD-GPU-01', 'Managed Compute Cluster (Monthly)', 10.0000, 'UNIT', 100.0000, 8.0000, 80.0000, 1000.0000, 1080.0000, NOW(), NOW()),
    ((SELECT id FROM invoices WHERE storage_key = 'demo/northwind/demo-inv-2001.pdf'), 1, 'OFF-MON-27', '27-inch Ergonomic Monitor (Discrepancy Price)', 2.0000, 'EA', 225.0000, 8.0000, 36.0000, 450.0000, 486.0000, NOW(), NOW()),
    ((SELECT id FROM invoices WHERE storage_key = 'demo/northwind/demo-inv-2002.pdf'), 1, 'OFF-DOC-01', 'USB-C Docking Station', 1.0000, 'EA', 100.0000, 8.0000, 8.0000, 100.0000, 108.0000, NOW(), NOW())
ON CONFLICT (invoice_id, line_number) DO NOTHING;
