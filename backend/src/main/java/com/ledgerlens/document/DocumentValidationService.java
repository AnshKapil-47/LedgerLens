package com.ledgerlens.document;

import com.ledgerlens.config.StorageProperties;
import com.ledgerlens.exception.ApplicationException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentValidationService {

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "application/x-pdf"
    );

    private final StorageProperties storageProperties;

    public DocumentValidationService(StorageProperties storageProperties) {
        this.storageProperties = storageProperties;
    }

    public ValidatedDocument validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApplicationException("EMPTY_FILE", "Uploaded file is empty", HttpStatus.BAD_REQUEST);
        }

        if (file.getSize() > storageProperties.getMaxFileSizeBytes()) {
            throw new ApplicationException(
                    "FILE_TOO_LARGE",
                    "Uploaded file exceeds maximum allowed size of " + storageProperties.getMaxFileSizeBytes() + " bytes",
                    HttpStatus.PAYLOAD_TOO_LARGE
            );
        }

        String sanitizedFilename = sanitizeFilename(file.getOriginalFilename());
        if (!sanitizedFilename.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new ApplicationException("INVALID_FILE_EXTENSION", "Only .pdf files are supported", HttpStatus.BAD_REQUEST);
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new ApplicationException("INVALID_CONTENT_TYPE", "Declared content type must be application/pdf", HttpStatus.BAD_REQUEST);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ApplicationException("FILE_READ_ERROR", "Unable to read uploaded file", HttpStatus.BAD_REQUEST);
        }

        if (bytes.length == 0) {
            throw new ApplicationException("EMPTY_FILE", "Uploaded file is empty", HttpStatus.BAD_REQUEST);
        }

        if (!hasPdfSignature(bytes)) {
            throw new ApplicationException("INVALID_PDF_SIGNATURE", "File does not have a valid PDF signature", HttpStatus.BAD_REQUEST);
        }

        int pageCount = validatePdfStructure(bytes);
        String sha256 = computeSha256(bytes);

        return new ValidatedDocument(sanitizedFilename, "application/pdf", bytes.length, pageCount, sha256, bytes);
    }

    private int validatePdfStructure(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new ApplicationException("PDF_ENCRYPTED", "Encrypted PDFs are not supported", HttpStatus.BAD_REQUEST);
            }
            int pages = document.getNumberOfPages();
            if (pages <= 0) {
                throw new ApplicationException("EMPTY_PDF", "PDF contains no pages", HttpStatus.BAD_REQUEST);
            }
            if (pages > storageProperties.getMaxPageCount()) {
                throw new ApplicationException(
                        "PAGE_LIMIT_EXCEEDED",
                        "PDF page count (" + pages + ") exceeds maximum allowed (" + storageProperties.getMaxPageCount() + ")",
                        HttpStatus.BAD_REQUEST
                );
            }
            return pages;
        } catch (InvalidPasswordException ex) {
            throw new ApplicationException("PDF_ENCRYPTED", "Encrypted PDFs are not supported", HttpStatus.BAD_REQUEST);
        } catch (ApplicationException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ApplicationException("CORRUPT_PDF", "Uploaded file is not a valid or readable PDF", HttpStatus.BAD_REQUEST);
        }
    }

    private boolean hasPdfSignature(byte[] bytes) {
        if (bytes.length < PDF_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (bytes[i] != PDF_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    public String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "invoice.pdf";
        }
        String baseName = originalFilename.replace('\\', '/');
        int lastSlash = baseName.lastIndexOf('/');
        if (lastSlash >= 0) {
            baseName = baseName.substring(lastSlash + 1);
        }
        String cleaned = baseName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (cleaned.isBlank() || cleaned.equals(".") || cleaned.equals("..")) {
            return "invoice.pdf";
        }
        if (cleaned.length() <= 200) {
            return cleaned;
        }
        // Truncate the base name but keep the extension, otherwise a long (legitimate) "....pdf" would lose ".pdf"
        // and be rejected by the extension check that runs on the sanitized name.
        int dot = cleaned.lastIndexOf('.');
        String extension = dot >= 0 && cleaned.length() - dot <= 10 ? cleaned.substring(dot) : "";
        return cleaned.substring(0, 200 - extension.length()) + extension;
    }

    public String computeSha256(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public record ValidatedDocument(
            String sanitizedFileName,
            String contentType,
            long fileSizeBytes,
            int pageCount,
            String sha256,
            byte[] content
    ) {
    }
}
