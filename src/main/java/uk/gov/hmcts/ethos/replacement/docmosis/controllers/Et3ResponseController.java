package uk.gov.hmcts.ethos.replacement.docmosis.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.ethos.replacement.docmosis.constants.ET3ResponseConstants;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et3ResponseHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.FlagsImageHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.PhoneNumberValidator;
import uk.gov.hmcts.ethos.replacement.docmosis.service.CaseManagementForCaseWorkerService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.Et3ResponseService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiJobQueueService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.noc.AmendRepresentativeContactService;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.util.MimeTypeUtils.APPLICATION_JSON_VALUE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.CallbackRespHelper.getCallbackRespEntityErrors;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.CallbackRespHelper.getCallbackRespEntityNoErrors;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et3ResponseHelper.ET3_RESPONSE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et3ResponseHelper.generateEventHyperlinks;


/**
 * REST controller for the ET3 Response pages, formats data appropriately for rendering on the front end.
 */
@Slf4j
@RequestMapping("/et3Response")
@RestController
public class Et3ResponseController {
    private final Et3ResponseService et3ResponseService;
    private final CaseManagementForCaseWorkerService caseManagementForCaseWorkerService;
    private final AmendRepresentativeContactService amendRepresentativeContactService;
    private final Et3CoverageService et3CoverageService;
    private final boolean et3CoverageEnabled;
    private final AiJobQueueService jobQueueService;

    @Autowired
    public Et3ResponseController(
            Et3ResponseService et3ResponseService,
            CaseManagementForCaseWorkerService caseManagementForCaseWorkerService,
            AmendRepresentativeContactService amendRepresentativeContactService,
            Et3CoverageService et3CoverageService,
            @Value("${et3-coverage.enabled:false}") boolean et3CoverageEnabled,
            @Autowired(required = false) AiJobQueueService jobQueueService) {
        this.et3ResponseService = et3ResponseService;
        this.caseManagementForCaseWorkerService = caseManagementForCaseWorkerService;
        this.amendRepresentativeContactService = amendRepresentativeContactService;
        this.et3CoverageService = et3CoverageService;
        this.et3CoverageEnabled = et3CoverageEnabled;
        this.jobQueueService = jobQueueService;
    }

    /**
     * Called at the start of the ET3 Response journey.
     * Sets hidden inset fields to YES to enable inset text functionality in ExUI.
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  used for authorization
     * @return Callback response entity with case data attached.
     */
    @PostMapping(value = "/aboutToStart", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "initialize data for et3 response")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> initEt3Response(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        caseData.setEt3ResponseShowInset(YES);
        caseData.setEt3ResponseNameShowInset(YES);
        caseData.setEt3ResponseClaimantName(Et3ResponseHelper.formatClaimantNameForHtml(caseData));
        List<String> errors = Et3ResponseHelper.createDynamicListSelection(caseData);

        return getCallbackRespEntityErrors(errors, caseData);
    }

    @PostMapping(value = "/validateRespondent", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "validate dates are correct for employment")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> validateRespondent(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.validateRespondents(caseData, ccdRequest.getEventId());
        Et3ResponseHelper.reloadDataOntoEt3(caseData, ccdRequest.getEventId());

        return getCallbackRespEntityErrors(errors, caseData);
    }


    /**
     * Called when trying to submit on the ET3 Employment Dates page.
     * Validates start and end dates.
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  used for authorization
     * @return Callback response entity with case data and errors attached.
     */
    @PostMapping(value = "/midEmploymentDates", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "validate dates are correct for employment")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> midEmploymentDates(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.validateEmploymentDates(caseData);

        return getCallbackRespEntityErrors(errors, caseData);
    }

    /**
     * Called when trying to continue from the ET3 representative contact details page.
     * Validates the representative's telephone number.
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  used for authorization
     * @return Callback response entity with case data and errors attached.
     */
    @PostMapping(value = "/midValidatePhoneNumber", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "validate representative telephone number")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> midValidatePhoneNumber(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = PhoneNumberValidator.validatePhoneNumber(caseData.getEt3ResponsePhone());

        return getCallbackRespEntityErrors(errors, caseData);
    }

    /**
     * Called when trying to continue from the ET3 Respondent Address page.
     * Validates that a postcode has been entered.
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  used for authorization
     * @return Callback response entity with case data and errors attached.
     */
    @PostMapping(value = "/midRespondentAddress", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "validate a postcode has been entered for the respondent address")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> midRespondentAddress(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.validateRespondentAddress(caseData);

        return getCallbackRespEntityErrors(errors, caseData);
    }

    /**
     * Called when trying to continue from the ET3 Contest Claim Reason page.
     * Validates that a reason or document has been provided.
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  used for authorization
     * @return Callback response entity with case data and errors attached.
     */
    @PostMapping(value = "/midContestClaimReason", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "validate a reason has been given for contesting the claim")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> midContestClaimReason(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.validateContestClaimReason(caseData);
        if (errors.isEmpty()) {
            addCoverageMarkdown(ccdRequest, caseData, userToken);
        }

        return getCallbackRespEntityErrors(errors, caseData);
    }

    private void addCoverageMarkdown(CCDRequest ccdRequest, CaseData caseData, String userToken) {
        if (!et3CoverageEnabled || !YES.equals(caseData.getEt3ResponseRespondentContestClaim())) {
            return;
        }
        String coverage = et3CoverageService.markdown(
                caseData, ccdRequest.getCaseDetails().getCaseId(), userToken);
        if (coverage != null && !coverage.isBlank()) {
            String current = caseData.getEt3Date();
            if (current != null && current.contains(Et3CoverageService.COVERAGE_MARKDOWN_MARK)) {
                Et3CoverageService.clearCoverageMarkdown(caseData);
                current = caseData.getEt3Date();
            }
            if (current == null || current.isBlank()) {
                caseData.setEt3Date(coverage);
            } else {
                caseData.setEt3Date(current + "\r\n\r\n" + coverage);
            }
        }
    }

    /**
     * Called when trying to continue from the ET3 Employer's Contract Claim details page.
     * Validates that details or a document have been provided.
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  used for authorization
     * @return Callback response entity with case data and errors attached.
     */
    @PostMapping(value = "/midEmployerClaimDetails", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "validate details have been given for the employer's contract claim")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> midEmployerClaimDetails(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.validateEmployerClaimDetails(caseData);

        return getCallbackRespEntityErrors(errors, caseData);
    }

    @PostMapping(value = "/submitSection", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Saves answers to the given specific respondent and "
            + "adds attached documents, if any, to the case doc collection.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> submitSection(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        if (ET3_RESPONSE.equals(ccdRequest.getEventId())) {
            List<String> phoneNumberErrors = PhoneNumberValidator.validatePhoneNumber(caseData.getEt3ResponsePhone());
            if (!phoneNumberErrors.isEmpty()) {
                return getCallbackRespEntityErrors(phoneNumberErrors, caseData);
            }
        }
        Et3ResponseHelper.addEt3DataToRespondent(caseData, ccdRequest.getEventId());
        List<String> errors = new ArrayList<>();
        if (ET3_RESPONSE.equals(ccdRequest.getEventId())) {
            try {
                amendRepresentativeContactService.updateRepresentativeContactDetails(
                        userToken, caseData, ccdRequest.getCaseDetails().getCaseId());
            }  catch (GenericServiceException gse) {
                errors.add(gse.getMessage());
            }
        }
        Et3ResponseHelper.resetEt3FormFields(caseData);
        Et3CoverageService.clearCoverageMarkdown(caseData);
        return getCallbackRespEntityErrors(errors, caseData);
    }

    @PostMapping(value = "/sectionComplete", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "display the next steps after ET3 response section")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
                content = {
                    @Content(mediaType = "application/json",
                            schema = @Schema(implementation = CCDCallbackResponse.class))
                }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> sectionComplete(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseDetails caseDetails = ccdRequest.getCaseDetails();
        String ccdId = caseDetails.getCaseId();
        return ResponseEntity.ok(CCDCallbackResponse.builder()
                .data(caseDetails.getCaseData())
                .confirmation_body(generateEventHyperlinks(caseDetails.getCaseData(), ccdId))
                .build());
    }

    /**
     * Generates ET3 Response document and add the ET3 Fields to each respondent.
     *
     * @param ccdRequest generic request from CCD
     * @param userToken  authentication token to verify the user
     * @return Callback response entity with case data attached.
     */
    @PostMapping(value = "/aboutToSubmit", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Save answers to the given specific respondent")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> aboutToSubmit(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        DocumentInfo documentInfo = et3ResponseService.generateEt3ResponseDocument(caseData, userToken,
                ccdRequest.getCaseDetails().getCaseTypeId(), ccdRequest.getEventId());
        et3ResponseService.saveEt3Response(caseData, documentInfo);
        et3ResponseService.saveRelatedDocumentsToDocumentCollection(caseData);
        FlagsImageHelper.buildFlagsImageFileName(ccdRequest.getCaseDetails().getCaseTypeId(), caseData);
        Et3ResponseHelper.resetEt3FormFields(caseData);
        caseManagementForCaseWorkerService.setNextListedDate(caseData);
        caseManagementForCaseWorkerService.updateWorkAllocationField(new ArrayList<>(), caseData);
        enqueueProcessing(ccdRequest);

        return getCallbackRespEntityNoErrors(caseData);
    }

    private void enqueueProcessing(CCDRequest ccdRequest) {
        if (!et3CoverageEnabled || jobQueueService == null || ccdRequest.getCaseDetails() == null) {
            return;
        }
        jobQueueService.enqueueOrRequeueTerminal(
                ccdRequest.getCaseDetails().getCaseId(),
                ccdRequest.getCaseDetails().getCaseTypeId(),
                AiJobType.ET3_PROCESSING);
    }

    /**
     * Generates the confirmation page for the ET3 response journey, with instructions on what to do next.
     *
     * @param ccdRequest generic request from CCD
     * @param userToken  authentication token to verify the user
     * @return this will return and display a message to the user on the next steps.
     */
    @PostMapping(value = "/processingComplete", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "display the next steps after ET3 response submission")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> processingComplete(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        return ResponseEntity.ok(CCDCallbackResponse.builder()
                .data(ccdRequest.getCaseDetails().getCaseData())
                .confirmation_header(ET3ResponseConstants.ET3_COMPLETE_HEADER)
                .confirmation_body(ET3ResponseConstants.ET3_COMPLETE_BODY)
                .build());
    }

    @PostMapping(value = "/startSubmitEt3", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "start et3 submission")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> startSubmitEt3(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.et3SubmitRespondents(caseData);
        return getCallbackRespEntityErrors(errors, caseData);
    }

    @PostMapping(value = "/reloadSubmitData", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "reloads the data onto the case for submission")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> reloadSubmitData(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        Et3ResponseHelper.reloadSubmitOntoEt3(caseData);
        return getCallbackRespEntityNoErrors(caseData);
    }

    @PostMapping(value = "/downloadDraft/aboutToStart", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "reloads the data onto the case for submission")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> downloadDraftAboutToStart(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        List<String> errors = Et3ResponseHelper.createDynamicListSelection(caseData);
        return getCallbackRespEntityErrors(errors, caseData);
    }

    @PostMapping(value = "/downloadDraft/aboutToSubmit", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "reloads the data onto the case for submission")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> downloadDraftAboutToSubmit(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        DocumentInfo documentInfo = et3ResponseService.generateEt3ResponseDocument(caseData, userToken,
                ccdRequest.getCaseDetails().getCaseTypeId(), ccdRequest.getEventId());
        documentInfo.setMarkUp(documentInfo.getMarkUp().replace("Document",
                "Draft ET3 - " + caseData.getSubmitEt3Respondent().getSelectedLabel()));
        caseData.setDocMarkUp(documentInfo.getMarkUp());
        return getCallbackRespEntityNoErrors(caseData);
    }

    @PostMapping(value = "/downloadDraft/submitted", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "reloads the data onto the case for submission")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Accessed successfully",
            content = {
                @Content(mediaType = "application/json", schema = @Schema(implementation = CCDCallbackResponse.class))
            }),
        @ApiResponse(responseCode = "400", description = "Bad Request"),
        @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    public ResponseEntity<CCDCallbackResponse> downloadDraftSubmitted(
            @RequestBody CCDRequest ccdRequest,
            @RequestHeader("Authorization") String userToken) {

        CaseData caseData = ccdRequest.getCaseDetails().getCaseData();
        String ccdId = ccdRequest.getCaseDetails().getCaseId();
        return ResponseEntity.ok(CCDCallbackResponse.builder()
                .data(caseData)
                .confirmation_body(ET3ResponseConstants.GENERATED_DOCUMENT_URL + caseData.getDocMarkUp()
                                   + "\r\n\r\n" + generateEventHyperlinks(caseData, ccdId))
                .build());
    }
}
