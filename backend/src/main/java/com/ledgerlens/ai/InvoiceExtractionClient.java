package com.ledgerlens.ai;

public interface InvoiceExtractionClient {

    AiExtractionResponse extractInvoice(AiExtractionRequest request);
}
