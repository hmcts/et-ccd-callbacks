package uk.gov.hmcts.ethos.replacement.docmosis.controllers.multiples;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import uk.gov.hmcts.et.common.model.multiples.MultipleCallbackResponse;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.et.common.model.multiples.MultipleRequest;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleEt1VettingService;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.CallbackRespHelper.getMultipleCallbackRespEntity;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/multiples/et1Vetting")
public class MultipleEt1VettingController {

    public static final String PROCESSING_COMPLETE_TEXT = "<hr><h2>Do this next</h2>"
            + "<p>Individual claimant cases are being updated to Vetted in the background as part of a batch update. "
            + "If any case fails to update, the case reference and reason will be added to Multiple Note "
            + "so you can re-run ET1 Vetting (Multiple) or vet the individual cases manually.</p>"
            + "<p>Once all claimant cases have updated to Vetted, <strong>Accept/Reject Multiple</strong> "
            + "will become available from Next step, or you can "
            + "<a href=\"/cases/case-details/%s/trigger/createReferral/createReferral1\">"
            + "refer the multiple</a>.</p>";

    public static final String QUEUE_FAILED_TEXT = "<hr><h2>Action required</h2>"
            + "<p>The ET1 Vetting details have been saved on this multiple, but individual claimant cases "
            + "could not be queued for background update.</p>"
            + "<p>Please run <a href=\"/cases/case-details/%s/trigger/et1Vetting/et1Vetting1\">"
            + "ET1 Vetting (Multiple)</a> again, or vet the individual claimant cases manually.</p>";

    private final MultipleEt1VettingService multipleEt1VettingService;

    @PostMapping(value = "/aboutToStart", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Initialise ET1 case vetting on a multiple shell")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json",
                    schema = @Schema(implementation = MultipleCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<MultipleCallbackResponse> aboutToStart(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String userToken,
            @RequestBody MultipleRequest multipleRequest) {
        MultipleDetails multipleDetails = multipleRequest.getCaseDetails();
        log.info("MULTIPLE ET1 VETTING ABOUT TO START ---> {}", multipleDetails.getCaseId());

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.initialiseEt1Vetting(multipleDetails, userToken, errors);
        return getMultipleCallbackRespEntity(errors, multipleDetails);
    }

    @PostMapping(value = "/jurisdictionCodes", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Validate jurisdiction codes and populate track allocation on a multiple shell")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully"),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<MultipleCallbackResponse> jurisdictionCodes(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String userToken,
            @RequestBody MultipleRequest multipleRequest) {
        MultipleDetails multipleDetails = multipleRequest.getCaseDetails();
        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.processJurisdictionCodes(multipleDetails, userToken, errors);
        return getMultipleCallbackRespEntity(errors, multipleDetails);
    }

    @PostMapping(value = "/et1HearingVenue", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Return listing details and hearing venues on a multiple shell")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully"),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<MultipleCallbackResponse> et1HearingVenue(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String userToken,
            @RequestBody MultipleRequest multipleRequest) {
        MultipleDetails multipleDetails = multipleRequest.getCaseDetails();
        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.processHearingVenue(multipleDetails, userToken, errors);
        return getMultipleCallbackRespEntity(errors, multipleDetails);
    }

    @PostMapping(value = "/aboutToSubmit", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Generates ET1 Vetting PDF on multiple shell and triggers background vetting of child cases")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully"),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<MultipleCallbackResponse> aboutToSubmit(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String userToken,
            @RequestBody MultipleRequest multipleRequest) {
        MultipleDetails multipleDetails = multipleRequest.getCaseDetails();
        log.info("MULTIPLE ET1 VETTING ABOUT TO SUBMIT ---> {}", multipleDetails.getCaseId());

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.aboutToSubmit(multipleDetails, userToken, errors);
        return getMultipleCallbackRespEntity(errors, multipleDetails);
    }

    @PostMapping(value = "/submitted", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Display next steps after Multiple ET1 Vetting")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json",
                    schema = @Schema(implementation = MultipleCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<MultipleCallbackResponse> submitted(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String userToken,
            @RequestBody MultipleRequest multipleRequest) {
        MultipleDetails multipleDetails = multipleRequest.getCaseDetails();
        boolean queued = multipleEt1VettingService.queueSingleCaseVetting(multipleDetails, userToken);
        String caseId = multipleDetails.getCaseId();
        String confirmationBody = queued
                ? String.format(PROCESSING_COMPLETE_TEXT, caseId)
                : String.format(QUEUE_FAILED_TEXT, caseId);
        return ResponseEntity.ok(MultipleCallbackResponse.builder()
                .data(multipleDetails.getCaseData())
                .confirmation_body(confirmationBody)
                .build());
    }
}
