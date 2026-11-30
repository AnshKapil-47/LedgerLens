package com.ledgerlens.document;

import com.ledgerlens.config.OcrProperties;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class TesseractOcrService implements OcrService {

    private static final Logger log = LoggerFactory.getLogger(TesseractOcrService.class);

    private static final int MAX_CAPTURED_STDOUT_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CAPTURED_STDERR_BYTES = 64 * 1024;
    private static final Executor DRAIN_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final OcrProperties ocrProperties;

    public TesseractOcrService(OcrProperties ocrProperties) {
        this.ocrProperties = ocrProperties;
    }

    @Override
    public String extractTextFromPage(Path pdfPath, int pageNumber) {
        Path tempImage = null;
        try {
            tempImage = renderPageToTempPng(pdfPath, pageNumber);
            return runTesseractProcess(tempImage, pageNumber);
        } catch (DocumentProcessingException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new DocumentProcessingException("OCR_RENDER_FAILED",
                    "Failed to render page " + pageNumber + " for OCR", ex);
        } finally {
            if (tempImage != null) {
                try {
                    Files.deleteIfExists(tempImage);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup
                }
            }
        }
    }

    private Path renderPageToTempPng(Path pdfPath, int pageNumber) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            PDFRenderer renderer = new PDFRenderer(document);
            BufferedImage image = renderer.renderImageWithDPI(pageNumber - 1, ocrProperties.getDpi(), ImageType.RGB);
            Path tempPng = Files.createTempFile("ledgerlens-ocr-p" + pageNumber + "-", ".png");
            ImageIO.write(image, "png", tempPng.toFile());
            return tempPng;
        }
    }

    protected String runTesseractProcess(Path imagePath, int pageNumber) {
        List<String> command = new ArrayList<>();
        command.add(ocrProperties.getTesseractPath());
        command.add(imagePath.toAbsolutePath().toString());
        command.add("stdout");
        command.add("-l");
        command.add(ocrProperties.getLanguage());
        if (ocrProperties.getTessdataPath() != null && !ocrProperties.getTessdataPath().isBlank()) {
            command.add("--tessdata-dir");
            command.add(ocrProperties.getTessdataPath());
        }

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(false);

        Process process;
        try {
            process = pb.start();
        } catch (IOException ex) {
            log.warn("Tesseract executable unavailable at '{}': {}", ocrProperties.getTesseractPath(), ex.getMessage());
            throw new DocumentProcessingException("OCR_UNAVAILABLE",
                    "Tesseract OCR is not installed or not found at path: " + ocrProperties.getTesseractPath(), ex);
        }

        // Drain both pipes concurrently WHILE the process runs. Waiting first and reading afterwards can deadlock
        // once the child fills an OS pipe buffer. Captured output is capped; excess is read and discarded.
        CompletableFuture<byte[]> stdoutFuture = drainAsync(process.getInputStream(), MAX_CAPTURED_STDOUT_BYTES);
        CompletableFuture<byte[]> stderrFuture = drainAsync(process.getErrorStream(), MAX_CAPTURED_STDERR_BYTES);

        try {
            boolean finished = process.waitFor(ocrProperties.getTimeoutSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                killProcessTree(process);
                throw new DocumentProcessingException("OCR_TIMEOUT",
                        "Tesseract OCR timed out after " + ocrProperties.getTimeoutSeconds() + "s on page " + pageNumber);
            }

            String stdout = new String(awaitDrain(stdoutFuture), StandardCharsets.UTF_8).trim();
            String stderr = new String(awaitDrain(stderrFuture), StandardCharsets.UTF_8).trim();

            if (process.exitValue() != 0) {
                log.warn("Tesseract exited with code {} on page {}: {}", process.exitValue(), pageNumber, stderr);
                if (stderr.toLowerCase().contains("failed loading language") || stderr.toLowerCase().contains("tessdata")) {
                    throw new DocumentProcessingException("OCR_LANGUAGE_UNSUPPORTED",
                            "OCR language '" + ocrProperties.getLanguage() + "' or tessdata is unavailable", null);
                }
                throw new DocumentProcessingException("OCR_FAILED",
                        "Tesseract OCR failed on page " + pageNumber + " (exit code " + process.exitValue() + ")");
            }

            return stdout;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            killProcessTree(process);
            throw new DocumentProcessingException("OCR_INTERRUPTED", "OCR execution was interrupted on page " + pageNumber, ex);
        } catch (IOException ex) {
            throw new DocumentProcessingException("OCR_IO_ERROR", "Failed reading Tesseract OCR output on page " + pageNumber, ex);
        }
    }

    private static CompletableFuture<byte[]> drainAsync(InputStream in, int maxCapture) {
        return CompletableFuture.supplyAsync(() -> {
            ByteArrayOutputStream captured = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            try (in) {
                int n;
                while ((n = in.read(buffer)) != -1) {
                    int room = maxCapture - captured.size();
                    if (room > 0) {
                        captured.write(buffer, 0, Math.min(n, room));
                    }
                    // Anything beyond the cap is read and discarded so the child can never block on a full pipe.
                }
            } catch (IOException ignored) {
                // Stream closed because the process was killed; return what was captured.
            }
            return captured.toByteArray();
        }, DRAIN_EXECUTOR);
    }

    private static byte[] awaitDrain(CompletableFuture<byte[]> future) throws IOException, InterruptedException {
        try {
            return future.get(5, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IOException("Could not read process output", ex);
        }
    }

    private static void killProcessTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
