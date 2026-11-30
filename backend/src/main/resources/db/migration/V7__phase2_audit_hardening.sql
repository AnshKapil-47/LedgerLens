-- Phase 2 Audit Follow-up Hardening

-- 1. Protect audit_events against accidental UPDATE or DELETE
CREATE OR REPLACE FUNCTION prevent_audit_event_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'audit_events is append-only; % operations are prohibited', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prevent_audit_event_mutation
    BEFORE UPDATE OR DELETE ON audit_events
    FOR EACH ROW
    EXECUTE FUNCTION prevent_audit_event_mutation();

-- 2. Enforce consistent parent (invoice_id, purchase_order_id) header match for line-level matches
CREATE OR REPLACE FUNCTION check_item_match_parent_consistency()
RETURNS TRIGGER AS $$
DECLARE
    v_invoice_id BIGINT;
    v_po_id BIGINT;
BEGIN
    SELECT invoice_id INTO v_invoice_id FROM invoice_items WHERE id = NEW.invoice_item_id;
    SELECT purchase_order_id INTO v_po_id FROM purchase_order_items WHERE id = NEW.purchase_order_item_id;

    IF NOT EXISTS (
        SELECT 1 FROM invoice_po_matches
        WHERE invoice_id = v_invoice_id AND purchase_order_id = v_po_id
    ) THEN
        RAISE EXCEPTION 'Line-level match requires an existing invoice_po_matches header for invoice_id=% and purchase_order_id=%', v_invoice_id, v_po_id;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_check_item_match_parent_consistency
    BEFORE INSERT OR UPDATE ON invoice_item_po_item_matches
    FOR EACH ROW
    EXECUTE FUNCTION check_item_match_parent_consistency();

-- 3. Protect processing_runs and their validation_checks from accidental deletion
CREATE OR REPLACE FUNCTION prevent_processing_run_delete()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'processing_runs cannot be deleted to preserve audit and validation history';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prevent_processing_run_delete
    BEFORE DELETE ON processing_runs
    FOR EACH ROW
    EXECUTE FUNCTION prevent_processing_run_delete();
