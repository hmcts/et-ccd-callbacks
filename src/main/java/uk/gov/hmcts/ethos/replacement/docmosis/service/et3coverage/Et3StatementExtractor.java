package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.UploadedDocument;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Copies the opening of the section 6 statement into text. It does not judge the defence.
 * A failure here leaves the typed box as the only ET3 input.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class Et3StatementExtractor {

    static final int PAGE_LIMIT = 20;
    static final int CHARACTER_LIMIT = 30_000;
    private static final String PDF_SUFFIX = ".pdf";

    private final DocumentManagementService documentManagementService;

    /**
     * Copies the contest-claim PDF for the caseworker check.
     * The open form is used first, then the respondent selected for vetting, then the first stored response.
     *
     * @param caseData the case open in ExUI
     * @param userToken the caseworker bearer token, used only to download the file
     * @param caseId the case id, used only in the failure log
     * @return the copied words, or an empty or unreadable statement
     */
    public Et3Statement extract(CaseData caseData, String userToken, String caseId) {
        UploadedDocumentType document = contestDocument(caseData);
        if (document == null) {
            return Et3Statement.none();
        }
        if (!isPdfName(document.getDocumentFilename())) {
            return Et3Statement.couldNotRead();
        }
        if (userToken == null || userToken.isBlank()) {
            log.warn("Statement extract skipped for case {} (no user token)", caseId);
            return Et3Statement.couldNotRead();
        }
        try {
            return readDownloaded(document, userToken);
        } catch (IOException | RuntimeException ex) {
            log.warn("Statement extract failed for case {} ({})", caseId, ex.getClass().getSimpleName());
            return Et3Statement.couldNotRead();
        }
    }

    /**
     * Keeps the opening pages, then stops at the character limit.
     *
     * @param pageTexts one entry per page, in order
     * @param totalPages pages in the file, which may be more than {@code pageTexts}
     * @return the bounded statement
     */
    static Et3Statement bound(List<String> pageTexts, int totalPages) {
        if (pageTexts == null || pageTexts.isEmpty()) {
            return Et3Statement.couldNotRead();
        }
        int lastPage = Math.min(pageTexts.size(), PAGE_LIMIT);
        boolean truncated = totalPages > lastPage;
        StringBuilder text = new StringBuilder();
        int pagesRead = 0;
        for (int index = 0; index < lastPage; index++) {
            String pageText = pageTexts.get(index) == null
                    ? ""
                    : Et3StatementText.withoutTemplateMarkup(pageTexts.get(index)).strip();
            pagesRead = index + 1;
            if (pageText.isEmpty()) {
                continue;
            }
            int separator = text.isEmpty() ? 0 : 1;
            int room = CHARACTER_LIMIT - text.length() - separator;
            if (room <= 0) {
                truncated = true;
                pagesRead = index;
                break;
            }
            if (!text.isEmpty()) {
                text.append('\n');
            }
            if (pageText.length() > room) {
                text.append(pageText, 0, room);
                truncated = true;
                break;
            }
            text.append(pageText);
        }
        if (text.isEmpty()) {
            return Et3Statement.couldNotRead();
        }
        return new Et3Statement(text.toString(), truncated, pagesRead, false);
    }

    private Et3Statement readDownloaded(UploadedDocumentType document, String userToken) throws IOException {
        UploadedDocument downloaded = documentManagementService.downloadFile(
                userToken, document.getDocumentBinaryUrl());
        if (downloaded == null || downloaded.getContent() == null || !isPdfContent(downloaded.getContentType())) {
            return Et3Statement.couldNotRead();
        }
        byte[] bytes;
        try (InputStream input = downloaded.getContent().getInputStream()) {
            bytes = input.readAllBytes();
        }
        return readPdf(bytes);
    }

    private static Et3Statement readPdf(byte[] bytes) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            int totalPages = pdf.getNumberOfPages();
            if (totalPages == 0) {
                return Et3Statement.couldNotRead();
            }
            PDFTextStripper stripper = new PDFTextStripper();
            int lastPage = Math.min(totalPages, PAGE_LIMIT);
            List<String> pageTexts = new ArrayList<>();
            for (int page = 1; page <= lastPage; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pageTexts.add(stripper.getText(pdf));
            }
            return bound(pageTexts, totalPages);
        }
    }

    private static UploadedDocumentType contestDocument(CaseData caseData) {
        if (caseData == null) {
            return null;
        }
        UploadedDocumentType formDocument = firstUpload(caseData.getEt3ResponseContestClaimDocument());
        if (formDocument != null) {
            return formDocument;
        }
        String selectedName = selectedName(caseData);
        if (selectedName != null) {
            RespondentSumType selected = respondentNamed(caseData, selectedName);
            if (selected == null) {
                return null;
            }
            return firstUpload(selected.getEt3ResponseContestClaimDocument());
        }
        if (caseData.getRespondentCollection() == null) {
            return null;
        }
        for (RespondentSumTypeItem item : caseData.getRespondentCollection()) {
            if (item == null || item.getValue() == null) {
                continue;
            }
            UploadedDocumentType upload = firstUpload(item.getValue().getEt3ResponseContestClaimDocument());
            if (upload != null) {
                return upload;
            }
        }
        return null;
    }

    private static String selectedName(CaseData caseData) {
        if (caseData.getEt3ChooseRespondent() == null) {
            return null;
        }
        String label = caseData.getEt3ChooseRespondent().getSelectedLabel();
        if (label == null || label.isBlank()) {
            return null;
        }
        return label.trim();
    }

    private static RespondentSumType respondentNamed(CaseData caseData, String name) {
        if (caseData.getRespondentCollection() == null) {
            return null;
        }
        for (RespondentSumTypeItem item : caseData.getRespondentCollection()) {
            if (item == null || item.getValue() == null || item.getValue().getRespondentName() == null) {
                continue;
            }
            if (name.equals(item.getValue().getRespondentName().trim())) {
                return item.getValue();
            }
        }
        return null;
    }

    private static UploadedDocumentType firstUpload(List<DocumentTypeItem> documents) {
        if (documents == null) {
            return null;
        }
        for (DocumentTypeItem item : documents) {
            if (item == null || item.getValue() == null || item.getValue().getUploadedDocument() == null) {
                continue;
            }
            UploadedDocumentType upload = item.getValue().getUploadedDocument();
            if (upload.getDocumentBinaryUrl() != null && !upload.getDocumentBinaryUrl().isBlank()) {
                return upload;
            }
        }
        return null;
    }

    private static boolean isPdfName(String filename) {
        if (filename == null || filename.isBlank()) {
            return true;
        }
        return filename.strip().toLowerCase(Locale.ROOT).endsWith(PDF_SUFFIX);
    }

    private static boolean isPdfContent(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return true;
        }
        String type = contentType.toLowerCase(Locale.ROOT);
        return type.contains("pdf") || type.contains("octet-stream");
    }
}
