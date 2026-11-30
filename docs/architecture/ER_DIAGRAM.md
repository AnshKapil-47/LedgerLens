# LedgerLens — Entity Relationship Diagram (Phase 2)

```mermaid
erDiagram
    VENDORS ||--o{ PURCHASE_ORDERS : "issues / receives"
    VENDORS ||--o{ INVOICES : "submits (nullable)"
    PURCHASE_ORDERS ||--|{ PURCHASE_ORDER_ITEMS : "contains"
    INVOICES ||--o{ INVOICE_ITEMS : "contains"
    INVOICES ||--o{ INVOICE_PO_MATCHES : "matched in"
    PURCHASE_ORDERS ||--o{ INVOICE_PO_MATCHES : "matched by"
    INVOICE_ITEMS ||--o{ INVOICE_ITEM_PO_ITEM_MATCHES : "allocated in"
    PURCHASE_ORDER_ITEMS ||--o{ INVOICE_ITEM_PO_ITEM_MATCHES : "allocated to"
    INVOICES ||--o{ PROCESSING_RUNS : "executes"
    PROCESSING_RUNS ||--o{ VALIDATION_CHECKS : "produces"
    INVOICES ||--o{ REVIEW_ACTIONS : "reviewed by"
    PROCESSING_RUNS ||--o{ REVIEW_ACTIONS : "context for (optional)"

    VENDORS {
        bigint id PK
        varchar vendor_code UK
        varchar legal_name
        varchar display_name
        varchar email
        varchar tax_identifier
        varchar country_code
        varchar status
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }

    PURCHASE_ORDERS {
        bigint id PK
        bigint vendor_id FK
        varchar po_number
        date po_date
        date expected_delivery_date
        varchar status
        varchar currency_code
        numeric subtotal_amount
        numeric tax_amount
        numeric total_amount
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }

    PURCHASE_ORDER_ITEMS {
        bigint id PK
        bigint purchase_order_id FK
        integer line_number
        varchar item_code
        varchar description
        numeric quantity
        numeric unit_price
        numeric tax_rate
        numeric line_total
        timestamptz created_at
        timestamptz updated_at
    }

    INVOICES {
        bigint id PK
        varchar invoice_number
        varchar normalized_invoice_number
        bigint vendor_id FK
        date invoice_date
        date due_date
        varchar purchase_order_reference
        varchar currency_code
        numeric total_amount
        varchar processing_status
        varchar decision_status
        varchar source_file_name
        varchar storage_key
        varchar file_sha256
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }

    INVOICE_ITEMS {
        bigint id PK
        bigint invoice_id FK
        integer line_number
        varchar item_code
        varchar description
        numeric quantity
        numeric unit_price
        numeric tax_rate
        numeric line_total
        timestamptz created_at
        timestamptz updated_at
    }

    INVOICE_PO_MATCHES {
        bigint id PK
        bigint invoice_id FK
        bigint purchase_order_id FK
        varchar match_status
        varchar matching_method
        numeric match_score
        numeric matched_amount
        text explanation
        timestamptz created_at
        timestamptz updated_at
    }

    INVOICE_ITEM_PO_ITEM_MATCHES {
        bigint id PK
        bigint invoice_item_id FK
        bigint purchase_order_item_id FK
        numeric matched_quantity
        numeric matched_amount
        varchar match_status
        timestamptz created_at
        timestamptz updated_at
    }

    PROCESSING_RUNS {
        bigint id PK
        bigint invoice_id FK
        integer run_number
        varchar trigger_type
        varchar status
        timestamptz started_at
        timestamptz completed_at
        varchar error_code
        timestamptz created_at
    }

    VALIDATION_CHECKS {
        bigint id PK
        bigint processing_run_id FK
        varchar check_code
        varchar check_name
        varchar result
        varchar severity
        jsonb evidence
        timestamptz created_at
    }

    REVIEW_ACTIONS {
        bigint id PK
        bigint invoice_id FK
        bigint processing_run_id FK
        varchar action_type
        varchar reviewer_name
        text comments
        jsonb action_details
        timestamptz created_at
    }

    AUDIT_EVENTS {
        bigint id PK
        varchar event_type
        varchar entity_type
        bigint entity_id
        varchar actor_type
        varchar actor_reference
        jsonb event_payload
        timestamptz occurred_at
    }
```
