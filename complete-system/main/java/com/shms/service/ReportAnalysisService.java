package com.shms.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;

public class ReportAnalysisService {
    public String analyze(File file, String contentType) {
        if (file == null || !file.exists()) {
            return "Report file could not be read. Please upload again.";
        }
        if (contentType != null && contentType.equalsIgnoreCase("application/pdf")) {
            try (PDDocument document = Loader.loadPDF(file)) {
                String text = new PDFTextStripper().getText(document);
                if (text == null || text.isBlank()) {
                    return disclaimer("The PDF was uploaded, but no readable text was found. Scanned reports may require OCR.");
                }
                String snippet = text.replaceAll("\\s+", " ").trim();
                if (snippet.length() > 600) {
                    snippet = snippet.substring(0, 600) + "...";
                }
                return disclaimer("Readable PDF text was extracted. Key text preview: " + snippet);
            } catch (Exception ex) {
                return disclaimer("The PDF was stored, but text extraction failed. A doctor should review the original report.");
            }
        }
        return disclaimer("The image/report was stored successfully. Automatic OCR is not configured, so please ask a doctor to review the file.");
    }

    private String disclaimer(String message) {
        return message + " This is a preliminary explanation only and is not a diagnosis, prescription, or medical conclusion.";
    }
}
