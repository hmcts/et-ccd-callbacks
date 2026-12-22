package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.UploadedDocument;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Et3StatementExtractorTest {

    private static final String BINARY_URL = "http://dm.example/documents/1/binary";
    private static final String CASE_ID = "1756969501994958";

    @Mock
    private DocumentManagementService documentManagementService;

    @InjectMocks
    private Et3StatementExtractor extractor;

    @Test
    void returnsNoneWhenNoStatementIsStored() {
        Et3Statement statement = extractor.extract(new CaseData(), "token", CASE_ID);

        assertThat(statement).isEqualTo(Et3Statement.none());
        verify(documentManagementService, never()).downloadFile(anyString(), anyString());
    }

    @Test
    void copiesTheOpeningOfTheContestPdf() throws IOException {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDocument(List.of(upload("statement.pdf", BINARY_URL)));
        when(documentManagementService.downloadFile(eq("token"), eq(BINARY_URL)))
                .thenReturn(pdfDocument("The respondent denies the holiday pay claim."));

        Et3Statement statement = extractor.extract(caseData, "token", CASE_ID);

        assertThat(statement.hasText()).isTrue();
        assertThat(statement.text()).contains("denies the holiday pay claim");
        assertThat(statement.pageCount()).isEqualTo(1);
        assertThat(statement.truncated()).isFalse();
        assertThat(statement.unreadable()).isFalse();
    }

    @Test
    void usesTheSelectedRespondentsStatementWhenTheFormHasNone() throws IOException {
        CaseData caseData = new CaseData();
        caseData.setEt3ChooseRespondent(DynamicFixedListType.from("1", "Jack", true));
        caseData.setRespondentCollection(List.of(
                respondent("Other", "http://dm.example/documents/other/binary"),
                respondent("Jack", BINARY_URL)));
        when(documentManagementService.downloadFile(eq("token"), eq(BINARY_URL)))
                .thenReturn(pdfDocument("Jack denies the claim."));

        Et3Statement statement = extractor.extract(caseData, "token", CASE_ID);

        assertThat(statement.text()).contains("Jack denies the claim");
        verify(documentManagementService, never())
                .downloadFile(eq("token"), eq("http://dm.example/documents/other/binary"));
    }

    @Test
    void leavesAWordFileUnread() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDocument(List.of(upload("grounds.docx", BINARY_URL)));

        Et3Statement statement = extractor.extract(caseData, "token", CASE_ID);

        assertThat(statement).isEqualTo(Et3Statement.couldNotRead());
        verify(documentManagementService, never()).downloadFile(anyString(), anyString());
    }

    @Test
    void leavesAScanUnread() throws IOException {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDocument(List.of(upload("statement.pdf", BINARY_URL)));
        when(documentManagementService.downloadFile(eq("token"), eq(BINARY_URL)))
                .thenReturn(pdfDocument(null));

        Et3Statement statement = extractor.extract(caseData, "token", CASE_ID);

        assertThat(statement).isEqualTo(Et3Statement.couldNotRead());
    }

    @Test
    void leavesTheCheckOnTheTextBoxWhenTheDownloadFails() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDocument(List.of(upload("statement.pdf", BINARY_URL)));
        when(documentManagementService.downloadFile(anyString(), anyString()))
                .thenThrow(new IllegalStateException("download failed"));

        Et3Statement statement = extractor.extract(caseData, "token", CASE_ID);

        assertThat(statement).isEqualTo(Et3Statement.couldNotRead());
    }

    @Test
    void stopsAfterThePageLimit() {
        List<String> pages = new ArrayList<>();
        for (int page = 1; page <= Et3StatementExtractor.PAGE_LIMIT + 1; page++) {
            pages.add("Page " + page);
        }

        Et3Statement statement = Et3StatementExtractor.bound(pages, pages.size());

        assertThat(statement.truncated()).isTrue();
        assertThat(statement.pageCount()).isEqualTo(Et3StatementExtractor.PAGE_LIMIT);
        assertThat(statement.text()).contains("Page 1");
        assertThat(statement.text()).contains("Page " + Et3StatementExtractor.PAGE_LIMIT);
        assertThat(statement.text()).doesNotContain("Page " + (Et3StatementExtractor.PAGE_LIMIT + 1));
    }

    @Test
    void dropsDocmosisTemplateMarkupFromTheCopiedStatement() {
        Et3Statement statement = Et3StatementExtractor.bound(List.of(
                "Reasons <<rr_hearingWithJudgeOrMembersReason>> <<$i1>> "
                        + "The dismissal was fair. <> Convert to F2F hearing"), 1);

        assertThat(statement.hasText()).isTrue();
        assertThat(statement.text()).contains("The dismissal was fair.");
        assertThat(statement.text()).contains("Convert to F2F hearing");
        assertThat(statement.text()).doesNotContain("<<");
        assertThat(statement.text()).doesNotContain(">>");
        assertThat(statement.text()).doesNotContain("<>");
    }

    @Test
    void treatsAStatementOfOnlyTemplateMarkupAsUnreadable() {
        Et3Statement statement = Et3StatementExtractor.bound(
                List.of("<<rr_hearingWithJudgeOrMembersReason>> <>"), 1);

        assertThat(statement).isEqualTo(Et3Statement.couldNotRead());
    }

    @Test
    void stopsAtTheCharacterLimit() {
        Et3Statement statement = Et3StatementExtractor.bound(
                List.of("a".repeat(Et3StatementExtractor.CHARACTER_LIMIT + 5)), 1);

        assertThat(statement.truncated()).isTrue();
        assertThat(statement.text()).hasSize(Et3StatementExtractor.CHARACTER_LIMIT);
        assertThat(statement.pageCount()).isEqualTo(1);
    }

    private static DocumentTypeItem upload(String filename, String binaryUrl) {
        UploadedDocumentType uploaded = new UploadedDocumentType();
        uploaded.setDocumentFilename(filename);
        uploaded.setDocumentBinaryUrl(binaryUrl);
        return DocumentTypeItem.fromUploadedDocument(uploaded);
    }

    private static RespondentSumTypeItem respondent(String name, String binaryUrl) {
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName(name);
        respondent.setEt3ResponseContestClaimDocument(List.of(upload("statement.pdf", binaryUrl)));
        RespondentSumTypeItem item = new RespondentSumTypeItem();
        item.setValue(respondent);
        return item;
    }

    private static UploadedDocument pdfDocument(String words) throws IOException {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            if (words != null) {
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    stream.newLineAtOffset(50, 700);
                    stream.showText(words);
                    stream.endText();
                }
            }
            document.save(out);
            return UploadedDocument.builder()
                    .content(new ByteArrayResource(out.toByteArray()))
                    .contentType("application/pdf")
                    .name("statement.pdf")
                    .build();
        }
    }
}
