package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.client.CcdSubmitEventParams;
import uk.gov.hmcts.ecm.common.model.helper.TribunalOffice;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiVettingPendingResult;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et1AiVettingResult;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingPendingResultRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.referencedata.jpaservice.JpaVenueService;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;

@ExtendWith(MockitoExtension.class)
class Et1AiVettingServiceTest {

    private static final String CASE_ID = "1756969501994958";
    private static final long CASE_REFERENCE = 1_756_969_501_994_958L;
    private static final String ADMIN_TOKEN = "Bearer admin-token";

    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private Et1DocumentReaderService documentReaderService;
    @Mock
    private CcdClient ccdClient;
    @Mock
    private AdminUserService adminUserService;
    @Mock
    private JpaVenueService jpaVenueService;
    @Mock
    private AiVettingPendingResultRepository pendingResultRepository;
    @Mock
    private AiJobQueueService jobQueueService;
    @Mock
    private FeatureToggleService featureToggleService;

    private ObjectMapper objectMapper;
    private Et1AiVettingService aiVettingService;

    @BeforeEach
    void setUp() {
        AiGatewayProperties aiGatewayProperties = new AiGatewayProperties();
        aiGatewayProperties.setEnabled(true);
        aiGatewayProperties.setSubscriptionKey("test-key");

        objectMapper = new ObjectMapper();
        Et1VettingPromptBuilder promptBuilder = new Et1VettingPromptBuilder();

        lenient().when(featureToggleService.isEt1VettingAiEnabled(any())).thenReturn(true);

        aiVettingService = new Et1AiVettingService(
                aiGatewayProperties,
                aiGatewayClient,
                promptBuilder,
                documentReaderService,
                objectMapper,
                ccdClient,
                adminUserService,
                jpaVenueService,
                pendingResultRepository,
                featureToggleService,
                null,
                jobQueueService
        );
    }

    @Test
    void processQueuedCase_persistsResultInDbAndConsumesDuringStartEvent() throws Exception {
        CaseDetails submittedCase = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000001/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseId(CASE_REFERENCE);
        submitEvent.setCaseData(submittedCase.getCaseData());

        String aiJson = """
                {
                  "canServeClaim": {"canServe": "Yes"},
                  "confidence": "HIGH",
                  "executiveSummaryMarkdown": "### ET1 Vetting Summary\\n- **Claimant**: Test"
                }
                """;
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_TOKEN);
        when(ccdClient.retrieveCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID))
                .thenReturn(submitEvent);
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), anyString()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList())).thenReturn(aiJson);

        CaseDetails eventCaseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000001/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        eventCaseDetails.setCaseId(CASE_ID);

        CCDRequest ccdRequest = new CCDRequest();
        ccdRequest.setCaseDetails(eventCaseDetails);

        when(pendingResultRepository.save(any(AiVettingPendingResult.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(ccdClient.startEventForCase(eq(ADMIN_TOKEN), eq(ENGLANDWALES_CASE_TYPE_ID),
                anyString(), eq(CASE_ID), eq("et1Vetting")))
                .thenAnswer(invocation -> {
                    // Simulate another AKS replica handling /initialiseEt1Vetting by reading from DB
                    ArgumentCaptor<AiVettingPendingResult> savedCaptor =
                            ArgumentCaptor.forClass(AiVettingPendingResult.class);
                    verify(pendingResultRepository).save(savedCaptor.capture());
                    when(pendingResultRepository.findById(CASE_REFERENCE))
                            .thenReturn(Optional.of(savedCaptor.getValue()), Optional.empty());

                    aiVettingService.vetClaimAndPrepopulate(eventCaseDetails, null);
                    return ccdRequest;
                });

        boolean succeeded = aiVettingService.processQueuedCase(CASE_REFERENCE, ENGLANDWALES_CASE_TYPE_ID);

        assertThat(succeeded).isTrue();
        verify(pendingResultRepository).deleteByExpiresAtBefore(any(Instant.class));
        verify(aiGatewayClient, times(1)).generateContent(anyString(), anyString(), anyList());
        verify(ccdClient).submitEventForCase(any(CcdSubmitEventParams.class));
        assertThat(eventCaseDetails.getCaseData().getEt1VettingCanServeClaimYesOrNo()).isEqualTo("Yes");
    }

    @Test
    void vetClaimAndPrepopulate_ignoresExpiredDbResultAndCallsAiGateway() throws Exception {
        Et1AiVettingResult stale = new Et1AiVettingResult();
        stale.setConfidence("LOW");
        AiVettingPendingResult expiredRow = AiVettingPendingResult.create(
                CASE_REFERENCE,
                objectMapper.writeValueAsString(stale),
                Instant.now().minusSeconds(60)
        );
        when(pendingResultRepository.findById(CASE_REFERENCE)).thenReturn(Optional.of(expiredRow));
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), any()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList())).thenReturn("""
                {
                  "canServeClaim": {"canServe": "Yes"},
                  "confidence": "HIGH",
                  "executiveSummaryMarkdown": "### ET1 Vetting Summary\\n- **Claimant**: Fresh"
                }
                """);

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000002/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);

        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        verify(pendingResultRepository).delete(expiredRow);
        verify(aiGatewayClient, times(1)).generateContent(anyString(), anyString(), anyList());
        assertThat(caseDetails.getCaseData().getEt1VettingCanServeClaimYesOrNo()).isEqualTo("Yes");
        assertThat(caseDetails.getCaseData().getEt1VettingAdditionalInformationTextArea())
                .contains("Confidence: HIGH");
    }

    @Test
    void skipsAiVetting_whenLaunchDarklyDisabledForManagingOffice() throws Exception {
        when(featureToggleService.isEt1VettingAiEnabled("Manchester")).thenReturn(false);

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000003/2026")
                .withManagingOffice("Manchester")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);

        aiVettingService.vetClaimInBackground(caseDetails, "Bearer user-token");
        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        verify(aiGatewayClient, never()).generateContent(anyString(), anyString(), anyList());
        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
    }

    @Test
    void vetClaimAndPrepopulate_appliesFullVettingResultFieldsAndBanner() throws Exception {
        Et1AiVettingResult fullResult = Et1AiVettingResult.builder()
                .canServeClaim(Et1AiVettingResult.CanServeClaimAssessment.builder()
                        .canServe("No")
                        .reason("Missing postcode")
                        .notes("Rule 12(1)(b) incomplete respondent address")
                        .build())
                .acasAssessments(List.of(
                        Et1AiVettingResult.AcasAssessment.builder()
                                .respondentNumber(1).hasCertificate("Yes").isExempt("No").build(),
                        Et1AiVettingResult.AcasAssessment.builder()
                                .respondentNumber(2).hasCertificate("No").isExempt("Yes").build(),
                        Et1AiVettingResult.AcasAssessment.builder()
                                .respondentNumber(3).hasCertificate("Yes").isExempt("No").build(),
                        Et1AiVettingResult.AcasAssessment.builder()
                                .respondentNumber(4).hasCertificate("No").isExempt("No").build(),
                        Et1AiVettingResult.AcasAssessment.builder()
                                .respondentNumber(5).hasCertificate("Yes").isExempt("No").build(),
                        Et1AiVettingResult.AcasAssessment.builder()
                                .respondentNumber(6).hasCertificate("No").isExempt("Yes").build()
                ))
                .et1VettingEra("Yes")
                .substantiveDefects(Et1AiVettingResult.SubstantiveDefectsAssessment.builder()
                        .defectsList(List.of("rule121a", "rule121b", "rule121c", "rule121d",
                                "rule121da", "rule121e", "rule121f"))
                        .rule121aTextArea("No jurisdiction note")
                        .rule121bTextArea("Abuse of process note")
                        .rule121cTextArea("No EC number note")
                        .rule121dTextArea("Exemption may not apply")
                        .rule121daTextArea("Rule 12(1)(da) EC mismatch")
                        .rule121eTextArea("Rule 12(1)(e) claimant mismatch")
                        .rule121fTextArea("Rule 12(1)(f) respondent mismatch")
                        .generalNotes("Substantive defects summary")
                        .build())
                .jurisdictionAssessment(Et1AiVettingResult.JurisdictionAssessment.builder()
                        .areCodesCorrect("No")
                        .suggestedJurisdictionCodes(List.of("UDL", "ADT(ST)", "INVALID_CODE"))
                        .details("Add UDL and ADT(ST)")
                        .generalNotes("Jurisdiction notes")
                        .build())
                .trackAllocation(Et1AiVettingResult.TrackAllocationAssessment.builder()
                        .isTrackCorrect("No")
                        .suggestedTrack("Open")
                        .whyChangeTrackAllocation("Discrimination claim requires Open track")
                        .generalNotes("Track notes")
                        .build())
                .locationAndVenue(Et1AiVettingResult.LocationAndVenueAssessment.builder()
                        .isLocationCorrect("No")
                        .suggestedOffice("Leeds")
                        .whyChangeOffice("Closer to claimant")
                        .generalNotes("Location notes")
                        .suggestHearingVenue("Yes")
                        .suggestedHearingVenue("Leeds")
                        .hearingVenueGeneralNotes("Venue notes")
                        .build())
                .furtherQuestions(Et1AiVettingResult.FurtherQuestionsAssessment.builder()
                        .isGovOrMajorEmployer("Yes")
                        .hasReasonableAdjustments("Yes")
                        .reasonableAdjustmentsDetails("Hearing loop")
                        .videoHearingPreference("No")
                        .videoHearingDetails("Prefers in-person")
                        .generalNotes("Further questions notes")
                        .build())
                .judicialReferrals(Et1AiVettingResult.JudicialReferralAssessment.builder()
                        .referralsToJudge(List.of("aClaimOfInterimRelief", "aStatutoryAppeal",
                                "anAllegationOfCommissionOfSexualOffence", "insolvency",
                                "jurisdictionsUnclear", "lengthOfService",
                                "potentiallyLinkedCasesInTheEcm", "rule50Issues",
                                "anotherReasonForJudicialReferral"))
                        .claimOfInterimReliefNotes("Interim relief")
                        .statutoryAppealNotes("Statutory appeal")
                        .sexualOffenceNotes("Sexual offence")
                        .insolvencyNotes("Insolvency")
                        .jurisdictionsUnclearNotes("Unclear")
                        .lengthOfServiceNotes("Under 2 years")
                        .potentiallyLinkedCasesNotes("Linked")
                        .rule50IssuesNotes("Rule 50")
                        .anotherReasonNotes("Another")
                        .generalNotes("Judge notes")
                        .build())
                .rejOrVpReferrals(Et1AiVettingResult.RejOrVpReferralAssessment.builder()
                        .referralsToRejOrVp(List.of("vexatiousLitigantOrder", "aNationalSecurityIssue",
                                "nationalMultipleOrPresidentialOrder", "transferToOtherRegion",
                                "serviceAbroad", "aSensitiveIssue", "anyPotentialConflict",
                                "anotherReasonREJOrVP"))
                        .vexatiousLitigantOrderNotes("Vexatious")
                        .nationalSecurityNotes("Security")
                        .nationalMultipleNotes("Multiple")
                        .transferToOtherRegionNotes("Transfer")
                        .serviceAbroadNotes("Abroad")
                        .sensitiveIssueNotes("Sensitive")
                        .potentialConflictNotes("Conflict")
                        .anotherReasonNotes("Another REJ")
                        .generalNotes("REJ notes")
                        .build())
                .otherReferrals(Et1AiVettingResult.OtherReferralAssessment.builder()
                        .otherReferrals(List.of("claimOutOfTime", "multipleClaim",
                                "employmentStatusIssues", "pidJurisdictionRegulator",
                                "videoHearingPreference", "rule50IssuesOtherFactors",
                                "otherRelevantFactors"))
                        .claimOutOfTimeNotes("Out of time")
                        .multipleClaimNotes("Multiple claim")
                        .employmentStatusIssuesNotes("Worker status")
                        .pidRegulatorNotes("PID")
                        .videoHearingNotes("Video")
                        .rule50Notes("Rule 50")
                        .anotherReasonNotes("Other")
                        .generalNotes("Other referral notes")
                        .build())
                .confidence("HIGH")
                .executiveSummaryMarkdown("### ET1 Vetting Summary\n"
                        + "- **Claimant**: Jane Doe with `UDL`\n"
                        + "**Key Issues:**\n"
                        + "* Check Rule 12\n\n"
                        + "Paragraph text.")
                .itemsRequiringReview(List.of("Verify **ACAS** certificate manually"))
                .build();

        when(pendingResultRepository.findById(CASE_REFERENCE)).thenReturn(Optional.empty());
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), any()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList()))
                .thenReturn("[" + objectMapper.writeValueAsString(fullResult) + "]");

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000004/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        caseDetails.getCaseData().setEt1VettingBeforeYouStart("<p>Existing banner</p>");

        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        CaseData data = caseDetails.getCaseData();
        assertThat(data.getEt1VettingCanServeClaimYesOrNo()).isEqualTo("No");
        assertThat(data.getEt1VettingAcasCertIsYesOrNo1()).isEqualTo("Yes");
        assertThat(data.getEt1VettingAcasCertExemptYesOrNo2()).isEqualTo("Yes");
        assertThat(data.getEt1VettingAcasCertIsYesOrNo6()).isEqualTo("No");
        assertThat(data.getSubstantiveDefectsList()).contains("rule121a", "rule121 da");
        assertThat(data.getRule121daTextArea()).contains("Rule 13(1)(e)");
        assertThat(data.getSuggestAnotherTrack()).isEqualTo("Open");
        assertThat(data.getEt1VettingBeforeYouStart())
                .contains("ET1 Vetting Summary</h4>")
                .contains("<strong>Claimant</strong>")
                .contains("<code>UDL</code>")
                .contains("<p>Existing banner</p>");
        assertThat(data.getEt1VettingAdditionalInformationTextArea())
                .contains("Items Requiring Double-Checking / Unable to Answer:")
                .contains("Verify ACAS certificate manually");
    }

    @Test
    void vetClaimAndPrepopulate_handlesBlankArrayAndMalformedJsonGracefully() {
        when(pendingResultRepository.findById(CASE_REFERENCE)).thenReturn(Optional.empty());
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), any()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList()))
                .thenReturn("[]")
                .thenReturn("\"not-an-object\"")
                .thenReturn("{invalid-json");

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000005/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);

        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");
        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");
        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        assertThat(caseDetails.getCaseData().getEt1VettingCanServeClaimYesOrNo()).isNull();
    }

    @Test
    void vetClaimInBackground_skipsUnassignedOffice() {
        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000006/2026")
                .withManagingOffice("Unassigned")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);

        aiVettingService.vetClaimInBackground(caseDetails, "Bearer user-token");

        verify(aiGatewayClient, never()).generateContent(anyString(), anyString(), anyList());
    }

    @Test
    void vetClaimInBackground_handlesFailurePathsAndInMemoryCacheFallback() throws Exception {
        Et1AiVettingService noDbService = new Et1AiVettingService(
                new uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties(),
                aiGatewayClient,
                new Et1VettingPromptBuilder(),
                documentReaderService,
                objectMapper
        );
        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000007/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        noDbService.vetClaimInBackground(null, "Bearer user-token");
        noDbService.vetClaimInBackground(caseDetails, "Bearer user-token");
        noDbService.vetClaimAndPrepopulate(null, "Bearer user-token");
        noDbService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        CaseDetails noTypeCase = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000008/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        noTypeCase.setCaseId(CASE_ID);
        noTypeCase.setCaseTypeId("");
        aiVettingService.vetClaimInBackground(noTypeCase, "Bearer user-token");

        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_TOKEN);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseId(CASE_REFERENCE);
        submitEvent.setCaseData(caseDetails.getCaseData());
        when(ccdClient.retrieveCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID))
                .thenReturn(submitEvent);
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), anyString()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList())).thenReturn(null);
        boolean succeeded = aiVettingService.processQueuedCase(CASE_REFERENCE, ENGLANDWALES_CASE_TYPE_ID);

        assertThat(succeeded).isFalse();
        verify(ccdClient, never()).submitEventForCase(any(CcdSubmitEventParams.class));
    }

    @Test
    void vetClaimAndPrepopulate_handlesYesPathsAndBlankOptionalSections() throws Exception {
        Et1AiVettingResult yesResult = Et1AiVettingResult.builder()
                .canServeClaim(Et1AiVettingResult.CanServeClaimAssessment.builder().canServe("Yes").build())
                .et1VettingEra("No")
                .jurisdictionAssessment(Et1AiVettingResult.JurisdictionAssessment.builder()
                        .areCodesCorrect("Yes").build())
                .trackAllocation(Et1AiVettingResult.TrackAllocationAssessment.builder()
                        .isTrackCorrect("Yes").build())
                .locationAndVenue(Et1AiVettingResult.LocationAndVenueAssessment.builder()
                        .isLocationCorrect("Yes").suggestHearingVenue("No").build())
                .furtherQuestions(Et1AiVettingResult.FurtherQuestionsAssessment.builder()
                        .isGovOrMajorEmployer("No")
                        .hasReasonableAdjustments("No")
                        .videoHearingPreference("Yes")
                        .build())
                .confidence("MEDIUM")
                .build();

        when(pendingResultRepository.findById(CASE_REFERENCE))
                .thenThrow(new RuntimeException("DB read error"));
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), any()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList()))
                .thenReturn(objectMapper.writeValueAsString(yesResult));

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000009/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);

        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        CaseData data = caseDetails.getCaseData();
        assertThat(data.getEt1VettingCanServeClaimYesOrNo()).isEqualTo("Yes");
        assertThat(data.getAreTheseCodesCorrect()).isEqualTo("Yes");
        assertThat(data.getIsTrackAllocationCorrect()).isEqualTo("Yes");
        assertThat(data.getIsLocationCorrect()).isEqualTo("Yes");
        assertThat(data.getEt1SuggestHearingVenue()).isEqualTo("No");
        assertThat(data.getEt1VettingBeforeYouStart()).contains("Evaluation Confidence:");
    }

    @Test
    void vetClaimAndPrepopulate_exercisesEmptyReferralsEraTracksVenuesAndMissingAcasWarning() throws Exception {
        Et1AiVettingResult emptyReferralsResult = Et1AiVettingResult.builder()
                .et1VettingEra("Not applicable")
                .substantiveDefects(Et1AiVettingResult.SubstantiveDefectsAssessment.builder()
                        .defectsList(List.of()).build())
                .jurisdictionAssessment(Et1AiVettingResult.JurisdictionAssessment.builder()
                        .areCodesCorrect("No")
                        .suggestedJurisdictionCodes(List.of("ZNON"))
                        .build())
                .trackAllocation(Et1AiVettingResult.TrackAllocationAssessment.builder()
                        .isTrackCorrect("No")
                        .suggestedTrack("Short")
                        .build())
                .locationAndVenue(Et1AiVettingResult.LocationAndVenueAssessment.builder()
                        .isLocationCorrect("No")
                        .suggestedOffice("Leeds")
                        .suggestHearingVenue("Yes")
                        .suggestedHearingVenue("Leeds ET")
                        .build())
                .judicialReferrals(Et1AiVettingResult.JudicialReferralAssessment.builder()
                        .referralsToJudge(List.of()).build())
                .rejOrVpReferrals(Et1AiVettingResult.RejOrVpReferralAssessment.builder()
                        .referralsToRejOrVp(List.of()).build())
                .otherReferrals(Et1AiVettingResult.OtherReferralAssessment.builder()
                        .otherReferrals(List.of()).build())
                .confidence("LOW")
                .build();

        when(jpaVenueService.getVenues(TribunalOffice.LEEDS))
                .thenReturn(List.of(DynamicValueType.create("LEEDS_ET", "Leeds ET")));
        when(pendingResultRepository.findById(CASE_REFERENCE)).thenReturn(Optional.empty());
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), any()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList()))
                .thenReturn(objectMapper.writeValueAsString(emptyReferralsResult));

        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Acme Ltd");
        respondent.setRespondentAcasQuestion("Yes");
        respondent.setAcasCertificateReceiptDate("2026-10-01");
        respondent.setAcasCertificateIssueDate("2026-10-15");
        RespondentSumTypeItem respondentItem = new RespondentSumTypeItem();
        respondentItem.setId("1");
        respondentItem.setValue(respondent);

        UploadedDocumentType et1Doc = new UploadedDocumentType();
        et1Doc.setDocumentFilename("ET1.pdf");
        DocumentType docType = new DocumentType();
        docType.setTypeOfDocument("ET1");
        docType.setUploadedDocument(et1Doc);
        DocumentTypeItem docItem = new DocumentTypeItem();
        docItem.setId("1");
        docItem.setValue(docType);

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000010/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        caseDetails.getCaseData().setEt1VettingEraAssessmentMarkUp("ERA triggered");
        caseDetails.getCaseData().setRespondentCollection(List.of(respondentItem));
        caseDetails.getCaseData().setDocumentCollection(List.of(docItem));

        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        CaseData data = caseDetails.getCaseData();
        assertThat(data.getEt1VettingEra()).isEqualTo("Not applicable");
        assertThat(data.getSuggestAnotherTrack()).isEqualTo("Short");
        assertThat(data.getEt1HearingVenues().getValue().getCode()).isEqualTo("LEEDS_ET");
        assertThat(data.getEt1VettingAcasCertGeneralNote())
                .contains("No ACAS Certificate document is attached");
    }

    @Test
    void processQueuedCase_recordsDurationAndSuccessRunMetrics() throws Exception {
        CaseDetails submittedCase = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000012/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseId(CASE_REFERENCE);
        submitEvent.setCaseData(submittedCase.getCaseData());

        String aiJson = """
                {
                  "canServeClaim": {"canServe": "Yes"},
                  "confidence": "HIGH",
                  "executiveSummaryMarkdown": "Summary"
                }
                """;
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_TOKEN);
        when(ccdClient.retrieveCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID))
                .thenReturn(submitEvent);
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), anyString()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList())).thenReturn(aiJson);

        CaseDetails eventCaseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000012/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        eventCaseDetails.setCaseId(CASE_ID);
        CCDRequest startedRequest = new CCDRequest();
        startedRequest.setCaseDetails(eventCaseDetails);
        when(ccdClient.startEventForCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID, "et1Vetting"))
                .thenReturn(startedRequest);

        AiGatewayProperties properties = new AiGatewayProperties();
        properties.setEnabled(true);
        properties.setSubscriptionKey("test-key");
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        Et1AiVettingService serviceWithMetrics = new Et1AiVettingService(
                properties,
                aiGatewayClient,
                new Et1VettingPromptBuilder(),
                documentReaderService,
                objectMapper,
                ccdClient,
                adminUserService,
                jpaVenueService,
                pendingResultRepository,
                featureToggleService,
                meterRegistry,
                jobQueueService
        );

        boolean succeeded = serviceWithMetrics.process(CASE_REFERENCE, ENGLANDWALES_CASE_TYPE_ID);

        assertThat(succeeded).isTrue();
        assertThat(serviceWithMetrics.getJobType()).isEqualTo(AiJobType.ET1_VETTING);
        assertThat(meterRegistry.counter("et.ai.runs", "job_type", "et1_vetting", "outcome", "success").count())
                .isEqualTo(1.0);
        assertThat(meterRegistry.timer("et.ai.duration", "job_type", "et1_vetting", "outcome", "success").count())
                .isEqualTo(1L);
    }

    @Test
    void vetClaimInBackground_enqueuesEt1VettingJobWhenQueueServicePresent() {
        AiGatewayProperties properties = new AiGatewayProperties();
        properties.setEnabled(true);
        properties.setSubscriptionKey("test-key");

        CaseDetails submittedCase = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000013/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        submittedCase.setCaseId(CASE_ID);

        Et1AiVettingService queuedService = new Et1AiVettingService(
                properties,
                aiGatewayClient,
                new Et1VettingPromptBuilder(),
                documentReaderService,
                objectMapper,
                ccdClient,
                adminUserService,
                jpaVenueService,
                pendingResultRepository,
                featureToggleService,
                new SimpleMeterRegistry(),
                jobQueueService
        );
        queuedService.vetClaimInBackground(submittedCase, ADMIN_TOKEN);

        verify(jobQueueService).enqueueIfAbsent(CASE_ID, ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING);
        verify(aiGatewayClient, never()).generateContent(anyString(), anyString(), anyList());
    }

    @Test
    void processQueuedCase_retrievesCaseVetsAndSubmitsEvent() throws Exception {
        CaseDetails retrievedCase = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000014/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseId(CASE_REFERENCE);
        submitEvent.setCaseData(retrievedCase.getCaseData());

        String aiJson = """
                {
                  "canServeClaim": {"canServe": "Yes"},
                  "confidence": "HIGH",
                  "executiveSummaryMarkdown": "Summary"
                }
                """;
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_TOKEN);
        when(ccdClient.retrieveCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID))
                .thenReturn(submitEvent);
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), anyString()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList())).thenReturn(aiJson);

        CaseDetails eventCaseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000014/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        eventCaseDetails.setCaseId(CASE_ID);
        CCDRequest startedRequest = new CCDRequest();
        startedRequest.setCaseDetails(eventCaseDetails);
        when(ccdClient.startEventForCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID, "et1Vetting"))
                .thenReturn(startedRequest);

        boolean succeeded = aiVettingService.processQueuedCase(CASE_REFERENCE, ENGLANDWALES_CASE_TYPE_ID);

        assertThat(succeeded).isTrue();
        verify(ccdClient).submitEventForCase(any(CcdSubmitEventParams.class));
    }

    @Test
    void vetClaimAndPrepopulate_mapsFastTrackToShortTrack() throws Exception {
        Et1AiVettingResult fastTrackResult = Et1AiVettingResult.builder()
                .trackAllocation(Et1AiVettingResult.TrackAllocationAssessment.builder()
                        .isTrackCorrect("No")
                        .suggestedTrack("Fast Track")
                        .build())
                .confidence("HIGH")
                .build();

        when(pendingResultRepository.findById(CASE_REFERENCE)).thenReturn(Optional.empty());
        when(documentReaderService.findClaimDocumentAttachments(any(CaseData.class), any()))
                .thenReturn(List.of());
        when(aiGatewayClient.generateContent(anyString(), anyString(), anyList()))
                .thenReturn(objectMapper.writeValueAsString(fastTrackResult));

        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withSingleCaseType()
                .withEthosCaseReference("6000015/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);

        aiVettingService.vetClaimAndPrepopulate(caseDetails, "Bearer user-token");

        assertThat(caseDetails.getCaseData().getSuggestAnotherTrack()).isEqualTo("Short");
    }

    @Test
    void vetClaimInBackground_skipsMultipleAndNullCaseTypes() {
        CaseDetails multipleCase = CaseDataBuilder.builder()
                .withMultipleCaseType("6000001")
                .withEthosCaseReference("6000016/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        multipleCase.setCaseId(CASE_ID);

        CaseDetails nullTypeCase = CaseDataBuilder.builder()
                .withEthosCaseReference("6000017/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        nullTypeCase.setCaseId(CASE_ID);

        aiVettingService.vetClaimInBackground(multipleCase, ADMIN_TOKEN);
        aiVettingService.vetClaimInBackground(nullTypeCase, ADMIN_TOKEN);
        aiVettingService.vetClaimAndPrepopulate(multipleCase, ADMIN_TOKEN);
        aiVettingService.vetClaimAndPrepopulate(nullTypeCase, ADMIN_TOKEN);

        verify(jobQueueService, never()).enqueueIfAbsent(anyString(), anyString(), any());
        verify(aiGatewayClient, never()).generateContent(anyString(), anyString(), anyList());
    }

    @Test
    void processQueuedCase_skipsMultipleCaseAndReturnsTrue() throws Exception {
        CaseDetails multipleCase = CaseDataBuilder.builder()
                .withMultipleCaseType("6000001")
                .withEthosCaseReference("6000018/2026")
                .withManagingOffice("Leeds")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseId(CASE_REFERENCE);
        submitEvent.setCaseData(multipleCase.getCaseData());

        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_TOKEN);
        when(ccdClient.retrieveCase(ADMIN_TOKEN, ENGLANDWALES_CASE_TYPE_ID, "EMPLOYMENT", CASE_ID))
                .thenReturn(submitEvent);

        boolean result = aiVettingService.processQueuedCase(CASE_REFERENCE, ENGLANDWALES_CASE_TYPE_ID);

        assertThat(result).isTrue();
        verify(aiGatewayClient, never()).generateContent(anyString(), anyString(), anyList());
        verify(ccdClient, never()).submitEventForCase(any(CcdSubmitEventParams.class));
    }
}
