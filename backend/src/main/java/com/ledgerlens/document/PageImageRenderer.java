package com.ledgerlens.document;

import com.ledgerlens.config.AiProperties;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Service;

/**
 * Renders selected PDF pages to PNG/JPEG for the vision model. Memory is bounded three ways, all failing with a
 * clear {@link DocumentProcessingException} instead of truncating the document: page count, pixels per page
 * (computed from the page size BEFORE any bitmap is allocated), and encoded bytes per image / in total.
 */
@Service
public class PageImageRenderer {

    private final AiProperties.Vision config;

    public PageImageRenderer(AiProperties aiProperties) {
        this.config = aiProperties.getVision();
    }

    public List<RenderedPageImage> render(Path pdfPath, List<Integer> pageNumbers) {
        if (pageNumbers.isEmpty()) {
            return List.of();
        }
        if (pageNumbers.size() > config.getMaxPages()) {
            throw new DocumentProcessingException("VISION_PAGE_LIMIT_EXCEEDED",
                    pageNumbers.size() + " scanned pages exceed the vision limit of " + config.getMaxPages() + " pages per document");
        }
        String format = "jpeg".equalsIgnoreCase(config.getImageFormat()) || "jpg".equalsIgnoreCase(config.getImageFormat())
                ? "jpeg" : "png";
        String mime = "jpeg".equals(format) ? "image/jpeg" : "image/png";
        float scale = config.getRenderDpi() / 72f;

        List<RenderedPageImage> images = new ArrayList<>(pageNumbers.size());
        long totalBytes = 0;
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int pageNumber : pageNumbers) {
                if (pageNumber < 1 || pageNumber > document.getNumberOfPages()) {
                    throw new DocumentProcessingException("VISION_RENDER_FAILED", "Page " + pageNumber + " does not exist");
                }
                PDRectangle box = document.getPage(pageNumber - 1).getCropBox();
                long pixels = (long) Math.ceil(box.getWidth() * scale) * (long) Math.ceil(box.getHeight() * scale);
                if (pixels > config.getMaxPixelsPerPage()) {
                    throw new DocumentProcessingException("VISION_IMAGE_TOO_LARGE",
                            "Page " + pageNumber + " would render to " + pixels + " pixels at " + config.getRenderDpi()
                                    + " DPI (limit " + config.getMaxPixelsPerPage() + ")");
                }
                BufferedImage image = renderer.renderImageWithDPI(pageNumber - 1, config.getRenderDpi(), ImageType.RGB);
                byte[] data;
                try {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (!ImageIO.write(image, format, out)) {
                        throw new DocumentProcessingException("VISION_RENDER_FAILED", "No image writer for format " + format);
                    }
                    data = out.toByteArray();
                } finally {
                    image.flush();
                }
                if (data.length > config.getMaxBytesPerImage()) {
                    throw new DocumentProcessingException("VISION_IMAGE_TOO_LARGE",
                            "Rendered page " + pageNumber + " is " + data.length + " bytes (limit " + config.getMaxBytesPerImage() + ")");
                }
                totalBytes += data.length;
                if (totalBytes > config.getMaxTotalBytes()) {
                    throw new DocumentProcessingException("VISION_IMAGE_TOO_LARGE",
                            "Rendered page images exceed the total limit of " + config.getMaxTotalBytes() + " bytes");
                }
                images.add(new RenderedPageImage(pageNumber, mime, data));
            }
        } catch (IOException ex) {
            throw new DocumentProcessingException("VISION_RENDER_FAILED", "Failed to render PDF pages for AI vision", ex);
        }
        return images;
    }
}
