package uk.gov.hmcts.reform.et.syaapi.controllers;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageView;
import uk.gov.hmcts.reform.et.syaapi.annotation.ApiResponseGroup;
import uk.gov.hmcts.reform.et.syaapi.model.Et3CoverageCitizenRequest;
import uk.gov.hmcts.reform.et.syaapi.service.Et3CitizenCoverageService;

import static org.springframework.http.ResponseEntity.ok;
import static uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants.AUTHORIZATION;

/**
 * Read-only coverage check for the citizen ET3. It does not change the case and does not block submit.
 */
@RestController
@RequestMapping("/et3")
@RequiredArgsConstructor
public class Et3CitizenCoverageController {

    private final Et3CitizenCoverageService et3CitizenCoverageService;

    /**
     * Labels for the response the citizen is about to submit.
     *
     * @param authorisation the citizen bearer token
     * @param request the case id and the contest answer
     * @return coverage labels, or a status that tells the page to skip the table
     */
    @PostMapping("/coverage")
    @Operation(summary = "Advisory ET3 coverage check for the citizen response. Does not save the case.")
    @ApiResponseGroup
    public ResponseEntity<Et3CoverageView> coverage(
        @RequestHeader(AUTHORIZATION) String authorisation,
        @RequestBody Et3CoverageCitizenRequest request
    ) {
        return ok(et3CitizenCoverageService.check(authorisation, request));
    }
}
