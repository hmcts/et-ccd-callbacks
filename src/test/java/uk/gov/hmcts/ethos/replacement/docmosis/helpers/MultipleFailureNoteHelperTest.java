package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import uk.gov.hmcts.ecm.common.exceptions.DocumentManagementException;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.CloseDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelParent;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.PreAcceptDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.RejectDataModel;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.MultipleErrors;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.naming.NameNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;

class MultipleFailureNoteHelperTest {

    @Test
    void resolveTrackingKey_scopesVettingAcceptAndRejectSeparately() {
        UpdateCaseMsg vettingMsg = buildMsg("6000005", "6000082/2026", Et1VettingDataModel.builder().build());
        UpdateCaseMsg acceptMsg = buildMsg("6000005", "6000082/2026", PreAcceptDataModel.builder().build());
        UpdateCaseMsg rejectMsg = buildMsg("6000005", "6000082/2026", RejectDataModel.builder().build());
        UpdateCaseMsg closeMsg = buildMsg("6000005", "6000082/2026", CloseDataModel.builder().build());

        assertThat(MultipleFailureNoteHelper.resolveTrackingKey(vettingMsg)).isEqualTo("6000005:VET");
        assertThat(MultipleFailureNoteHelper.resolveTrackingKey(acceptMsg)).isEqualTo("6000005:ACC");
        assertThat(MultipleFailureNoteHelper.resolveTrackingKey(rejectMsg)).isEqualTo("6000005:REJ");
        assertThat(MultipleFailureNoteHelper.resolveTrackingKey(closeMsg)).isEqualTo("6000005");
        assertThat(MultipleFailureNoteHelper.resolveTrackingKey(null)).isNull();
    }

    @Test
    void resolveTrackingKey_truncatesLongMultipleRefToFitColumn() {
        UpdateCaseMsg longRefMsg = buildMsg(
                "1234567890123456789012345", "6000082/2026", Et1VettingDataModel.builder().build());

        String key = MultipleFailureNoteHelper.resolveTrackingKey(longRefMsg);

        assertThat(key).hasSize(25).endsWith(":VET");
    }

    @Test
    void allTrackingKeys_returnsBaseAndAllScopedKeys() {
        assertThat(MultipleFailureNoteHelper.allTrackingKeys("6000005"))
                .containsExactly("6000005", "6000005:VET", "6000005:ACC", "6000005:REJ");
        assertThat(MultipleFailureNoteHelper.allTrackingKeys(" ")).isEmpty();
    }

    @Test
    void buildFailureDescription_vettingDocumentErrorContainsCaseRefAndNoPii() {
        UpdateCaseMsg msg = buildMsg("6000005", "6000082/2026", Et1VettingDataModel.builder().build());
        DocumentManagementException docEx = new DocumentManagementException(
                "Failed for Grayson Becker <grayson@example.com>", new IOException("timeout"));

        String description = MultipleFailureNoteHelper.buildFailureDescription(msg, docEx);

        assertThat(description).isEqualTo(
                "6000082/2026 failed on vetting (failed to generate or save the ET1 Vetting document)"
                        + " - please vet this case manually.");
        assertThat(description).doesNotContain("Grayson", "grayson@example.com");
    }

    @Test
    void buildFailureDescription_accept422ContainsClearReasonAndNoRawBody() {
        UpdateCaseMsg msg = buildMsg("6000005", "6000083/2026", PreAcceptDataModel.builder().build());
        HttpClientErrorException ex = HttpClientErrorException.create(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "Unprocessable Entity",
                HttpHeaders.EMPTY,
                "{\"claimant\":\"Sensitive Name\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);

        String description = MultipleFailureNoteHelper.buildFailureDescription(msg, ex);

        assertThat(description).isEqualTo(
                "6000083/2026 failed on accept (case is not in a valid state or failed validation)"
                        + " - please accept this case manually.");
        assertThat(description).doesNotContain("Sensitive Name");
    }

    @Test
    void buildFailureDescription_rejectNotFoundAndOtherHttpStatuses() {
        UpdateCaseMsg rejectMsg = buildMsg("6000005", "6000084/2026", RejectDataModel.builder().build());

        assertThat(MultipleFailureNoteHelper.buildFailureDescription(rejectMsg, new NameNotFoundException("missing")))
                .isEqualTo("6000084/2026 failed on reject (case could not be found)"
                        + " - please reject this case manually.");

        assertThat(MultipleFailureNoteHelper.mapFailureReason(httpClientError(HttpStatus.BAD_REQUEST)))
                .isEqualTo("invalid case update request");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(httpClientError(HttpStatus.FORBIDDEN)))
                .isEqualTo("authorisation failed when updating the case");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(httpClientError(HttpStatus.NOT_FOUND)))
                .isEqualTo("case could not be found");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(httpClientError(HttpStatus.CONFLICT)))
                .isEqualTo("case was updated by another process at the same time");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(httpClientError(HttpStatus.TOO_MANY_REQUESTS)))
                .isEqualTo("case update was rejected by the system");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(
                HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "err",
                        HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8)))
                .isEqualTo("a system or document service error occurred");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(new ResourceAccessException("conn refused")))
                .isEqualTo("a system or document service error occurred");
        assertThat(MultipleFailureNoteHelper.mapFailureReason(new IllegalStateException("boom")))
                .isEqualTo("an unexpected error occurred");
    }

    @Test
    void buildFailureDescription_legacyModelReturnsUnprocessableMessage() {
        UpdateCaseMsg closeMsg = buildMsg("6000005", "6000082/2026", CloseDataModel.builder().build());

        assertThat(MultipleFailureNoteHelper.buildFailureDescription(closeMsg, new IOException("io")))
                .isEqualTo(MultipleFailureNoteHelper.UNPROCESSABLE_MESSAGE);
    }

    @Test
    void appendFailuresToMultipleNote_preservesExistingNoteAndDeduplicates() {
        MultipleErrors err1 = new MultipleErrors();
        err1.setEthoscaseref("6000082/2026");
        err1.setDescription(
                "6000082/2026 failed on vetting (case could not be found) - please vet this case manually.");

        MultipleErrors duplicate = new MultipleErrors();
        duplicate.setEthoscaseref("6000082/2026");
        duplicate.setDescription(
                "6000082/2026 failed on vetting (case could not be found) - please vet this case manually.");

        MultipleErrors fallback = new MultipleErrors();
        fallback.setEthoscaseref("6000083/2026");
        fallback.setDescription(MultipleFailureNoteHelper.UNPROCESSABLE_MESSAGE);

        String existing = "Additional claimant cases failed to create for the following claimant(s):\n- Row 2";
        String updated = MultipleFailureNoteHelper.appendFailuresToMultipleNote(
                existing, Et1VettingDataModel.builder().build(), List.of(err1, duplicate, fallback));

        assertThat(updated).isEqualTo(
                existing
                        + "\n\nET1 Vetting failed for the following case(s):\n"
                        + "- 6000082/2026 failed on vetting (case could not be found)"
                        + " - please vet this case manually.\n"
                        + "- 6000083/2026 failed on vetting (an unexpected error occurred)"
                        + " - please vet this case manually.");
    }

    @Test
    void appendFailuresToMultipleNote_acceptRejectHeaderWhenBlankExistingNote() {
        MultipleErrors err = new MultipleErrors();
        err.setEthoscaseref("6000085/2026");
        err.setDescription(
                "6000085/2026 failed on accept (case is not in a valid state or failed validation)"
                        + " - please accept this case manually.");

        String updated = MultipleFailureNoteHelper.appendFailuresToMultipleNote(
                null, PreAcceptDataModel.builder().build(), List.of(err));

        assertThat(updated).isEqualTo(
                "Accept/Reject failed for the following case(s):\n"
                        + "- 6000085/2026 failed on accept (case is not in a valid state or failed validation)"
                        + " - please accept this case manually.");
    }

    private UpdateCaseMsg buildMsg(String multipleRef, String ethosRef,
                                   DataModelParent model) {
        UpdateCaseMsg msg = new UpdateCaseMsg();
        msg.setMultipleRef(multipleRef);
        msg.setEthosCaseReference(ethosRef);
        msg.setDataModelParent(model);
        return msg;
    }

    private HttpClientErrorException httpClientError(HttpStatus status) {
        return HttpClientErrorException.create(
                status, status.getReasonPhrase(), HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
    }
}
