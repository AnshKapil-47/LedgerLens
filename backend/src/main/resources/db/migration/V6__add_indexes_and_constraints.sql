-- Purchase Orders & Items
CREATE INDEX idx_purchase_orders_vendor_id ON purchase_orders (vendor_id);
CREATE INDEX idx_purchase_orders_status ON purchase_orders (status);
CREATE INDEX idx_po_items_purchase_order_id ON purchase_order_items (purchase_order_id);

-- Invoices & Items
CREATE INDEX idx_invoices_vendor_id ON invoices (vendor_id);
CREATE INDEX idx_invoices_processing_status ON invoices (processing_status);
CREATE INDEX idx_invoices_decision_status ON invoices (decision_status);
CREATE INDEX idx_invoices_invoice_number ON invoices (invoice_number);
CREATE INDEX idx_invoices_normalized_invoice_number ON invoices (normalized_invoice_number);
CREATE INDEX idx_invoices_file_sha256 ON invoices (file_sha256);
CREATE INDEX idx_invoice_items_invoice_id ON invoice_items (invoice_id);

-- Matching Tables
CREATE INDEX idx_invoice_po_matches_invoice_id ON invoice_po_matches (invoice_id);
CREATE INDEX idx_invoice_po_matches_po_id ON invoice_po_matches (purchase_order_id);
CREATE INDEX idx_item_match_invoice_item_id ON invoice_item_po_item_matches (invoice_item_id);
CREATE INDEX idx_item_match_po_item_id ON invoice_item_po_item_matches (purchase_order_item_id);

-- Processing & Validation
CREATE INDEX idx_processing_runs_invoice_id ON processing_runs (invoice_id);
CREATE INDEX idx_processing_runs_created_at ON processing_runs (created_at);
CREATE INDEX idx_validation_checks_run_id ON validation_checks (processing_run_id);
CREATE INDEX idx_validation_checks_severity ON validation_checks (severity);

-- Review & Audit
CREATE INDEX idx_review_actions_invoice_id ON review_actions (invoice_id);
CREATE INDEX idx_audit_events_entity_occurred_at ON audit_events (entity_type, entity_id, occurred_at);
CREATE INDEX idx_audit_events_occurred_at ON audit_events (occurred_at);
