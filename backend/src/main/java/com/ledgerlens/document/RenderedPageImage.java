package com.ledgerlens.document;

/** A rendered PDF page, kept with its explicit 1-based source page number. */
public record RenderedPageImage(int pageNumber, String mimeType, byte[] data) {

    @Override
    public String toString() {
        return "RenderedPageImage[page=" + pageNumber + ", mimeType=" + mimeType + ", bytes=" + (data == null ? 0 : data.length) + "]";
    }
}
