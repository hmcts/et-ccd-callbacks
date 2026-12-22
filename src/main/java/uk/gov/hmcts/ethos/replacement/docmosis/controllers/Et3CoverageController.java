package uk.gov.hmcts.ethos.replacement.docmosis.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import uk.gov.hmcts.et.common.model.ccd.CCDCallbackResponse;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageService;
import java.util.List;
import static org.springframework.util.MimeTypeUtils.APPLICATION_JSON_VALUE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.CallbackRespHelper.getCallbackRespEntityErrors;

/**
 * Caseworker callback that asks the local coverage checker for ET3 labels.
 * The labels come back as warnings. This callback does not change the case.
 */
@Slf4j
@RestController
@RequestMapping("/et3-coverage")
@RequiredArgsConstructor
public class Et3CoverageController {

    private final Et3CoverageService et3CoverageService;

    /**
     * About-to-submit hook for a future caseworker event.
     *
     * @param ccdRequest the open case
     * @param userToken the caseworker bearer token, used only to read the statement of case
     * @return the same case data, plus coverage warnings
     */
    @PostMapping(value = "/aboutToSubmit", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "asks the coverage checker for ET3 labels")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json",
                    schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> aboutToSubmit(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {
        CaseDetails caseDetails = ccdRequest == null ? null : ccdRequest.getCaseDetails();
        if (caseDetails == null || caseDetails.getCaseData() == null) {
            return getCallbackRespEntityErrors(List.of("The case data is missing."), new CaseData());
        }
        CaseData caseData = caseDetails.getCaseData();
        String caseId = caseDetails.getCaseId();
        log.info("ET3 coverage check for case {}", caseId);
        List<String> warnings = et3CoverageService.check(caseData, caseId, userToken);
        return ResponseEntity.ok(CCDCallbackResponse.builder()
                .data(caseData)
                .warnings(warnings)
                .errors(List.of())
                .build());
    }
}
