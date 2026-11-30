-- Phase 7: the dashboard filters invoices by upload time (created_at) and sorts "recent invoices" by it.
-- V6 indexed vendor, processing status, decision status and number lookups but not created_at.
-- All other dashboard access paths are already covered: processing_runs(invoice_id) and
-- uq_processing_runs_invoice_run_number, validation_checks(processing_run_id), invoices(vendor_id/decision_status).
CREATE INDEX idx_invoices_created_at ON invoices (created_at);
