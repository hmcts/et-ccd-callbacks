package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.et.common.model.ccd.Address;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantHearingPreference;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantIndType;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantType;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.VettingJurisdictionCodesType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.service.referencedata.jpaservice.JpaVenueService;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.EmploymentRightsActService.NOT_APPLICABLE;

@ExtendWith(MockitoExtension.class)
class Et1VettingServiceMultipleTest {

    @Mock
    private TornadoService tornadoService;
    @Mock
    private JpaVenueService jpaVenueService;
    @Mock
    private EmploymentRightsActService employmentRightsActService;

    @InjectMocks
    private Et1VettingService et1VettingService;

    private CaseDetails leadCaseDetails;
    private MultipleData multipleData;

    @BeforeEach
    void setUp() {
        CaseData leadCaseData = new CaseData();
        leadCaseData.setEthosCaseReference("6000001/2026");
        leadCaseData.setManagingOffice("Manchester");

        ClaimantIndType claimantIndType = new ClaimantIndType();
        claimantIndType.setClaimantFirstNames("Jane");
        claimantIndType.setClaimantLastName("Doe");
        leadCaseData.setClaimantIndType(claimantIndType);

        ClaimantType claimantType = new ClaimantType();
        Address address = new Address();
        address.setAddressLine1("10 High Street");
        claimantType.setClaimantAddressUK(address);
        leadCaseData.setClaimantType(claimantType);

        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Acme Ltd");
        respondent.setRespondentAddress(address);
        RespondentSumTypeItem respondentItem = new RespondentSumTypeItem();
        respondentItem.setValue(respondent);
        leadCaseData.setRespondentCollection(List.of(respondentItem));

        ClaimantHearingPreference pref = new ClaimantHearingPreference();
        pref.setReasonableAdjustments(YES);
        pref.setReasonableAdjustmentsDetail("Wheelchair access");
        pref.setHearingPreferences(List.of("Video", "Phone"));
        leadCaseData.setClaimantHearingPreference(pref);

        DocumentType et1Doc = new DocumentType();
        et1Doc.setTypeOfDocument("ET1");
        et1Doc.setUploadedDocument(UploadedDocumentType.builder()
                .documentBinaryUrl("http://dm-store/documents/et1-id/binary")
                .documentFilename("ET1.pdf")
                .build());
        DocumentTypeItem docItem = new DocumentTypeItem();
        docItem.setValue(et1Doc);
        leadCaseData.setDocumentCollection(List.of(docItem));

        JurCodesType jurCode = new JurCodesType();
        jurCode.setJuridictionCodesList("ADT");
        JurCodesTypeItem jurItem = new JurCodesTypeItem();
        jurItem.setValue(jurCode);
        leadCaseData.setJurCodesCollection(List.of(jurItem));

        leadCaseDetails = new CaseDetails();
        leadCaseDetails.setCaseId("1700000000000002");
        leadCaseDetails.setCaseData(leadCaseData);

        multipleData = new MultipleData();
        multipleData.setManagingOffice("Manchester");
    }

    @Test
    void initialiseMultipleEt1Vetting_appendsAdditionalClaimantsLinkAndHydratesFromLead() {
        when(employmentRightsActService.isEraOctober2026(leadCaseDetails.getCaseData())).thenReturn(false);

        et1VettingService.initialiseMultipleEt1Vetting(multipleData, leadCaseDetails, "1700000000000001");

        assertThat(multipleData.getEt1VettingBeforeYouStart())
                .contains("/documents/et1-id/binary")
                .contains("/cases/case-details/1700000000000001#Cases")
                .contains("View list of additional claimants (opens in new tab)");
        assertThat(multipleData.getEt1VettingClaimantDetailsMarkUp()).contains("Jane Doe");
        assertThat(multipleData.getEt1VettingRespondentDetailsMarkUp()).contains("Acme Ltd");
        assertThat(multipleData.getEt1VettingRespondentAcasDetails1()).contains("Acme Ltd");
        assertThat(multipleData.getEt1VettingEra()).isEqualTo(NOT_APPLICABLE);
        assertThat(multipleData.getEt1ReasonableAdjustmentsQuestion()).isEqualTo(YES);
        assertThat(multipleData.getEt1ReasonableAdjustmentsTextArea()).isEqualTo("Wheelchair access");
        assertThat(multipleData.getEt1VideoHearingQuestion()).isEqualTo(YES);
        assertThat(multipleData.getEt1VideoHearingTextArea()).isNull();
        assertThat(multipleData.getExistingJurisdictionCodes()).contains("ADT");
    }

    @Test
    void initialiseMultipleEt1Vetting_videoHearingNeitherPopulatesNoAndAssistanceDetails() {
        when(employmentRightsActService.isEraOctober2026(leadCaseDetails.getCaseData())).thenReturn(false);
        ClaimantHearingPreference pref = leadCaseDetails.getCaseData().getClaimantHearingPreference();
        pref.setHearingPreferences(List.of("Neither"));
        pref.setHearingAssistance("No reliable internet connection");

        et1VettingService.initialiseMultipleEt1Vetting(multipleData, leadCaseDetails, "1700000000000001");

        assertThat(multipleData.getEt1VideoHearingQuestion()).isEqualTo(NO);
        assertThat(multipleData.getEt1VideoHearingTextArea()).isEqualTo("No reliable internet connection");
    }

    @Test
    void initialiseMultipleEt1Vetting_videoHearingPhoneOnlyPopulatesNo() {
        when(employmentRightsActService.isEraOctober2026(leadCaseDetails.getCaseData())).thenReturn(false);
        ClaimantHearingPreference pref = leadCaseDetails.getCaseData().getClaimantHearingPreference();
        pref.setHearingPreferences(List.of("Phone"));
        pref.setHearingAssistance(null);

        et1VettingService.initialiseMultipleEt1Vetting(multipleData, leadCaseDetails, "1700000000000001");

        assertThat(multipleData.getEt1VideoHearingQuestion()).isEqualTo(NO);
        assertThat(multipleData.getEt1VideoHearingTextArea()).isNull();
    }

    @Test
    void initialiseMultipleEt1Vetting_missingHearingPreferencesLeavesVideoHearingUnset() {
        when(employmentRightsActService.isEraOctober2026(leadCaseDetails.getCaseData())).thenReturn(false);
        leadCaseDetails.getCaseData().getClaimantHearingPreference().setHearingPreferences(null);

        et1VettingService.initialiseMultipleEt1Vetting(multipleData, leadCaseDetails, "1700000000000001");

        assertThat(multipleData.getEt1VideoHearingQuestion()).isNull();
        assertThat(multipleData.getEt1VideoHearingTextArea()).isNull();
    }

    @Test
    void populateEt1TrackAllocationHtmlForMultiple_combinesLeadAndVettingCodes() {
        VettingJurisdictionCodesType addedCode = new VettingJurisdictionCodesType();
        addedCode.setEt1VettingJurCodeList("DAG");
        VettingJurCodesTypeItem addedItem = new VettingJurCodesTypeItem();
        addedItem.setValue(addedCode);
        multipleData.setVettingJurisdictionCodeCollection(List.of(addedItem));

        String html = et1VettingService.populateEt1TrackAllocationHtml(
                multipleData, leadCaseDetails.getCaseData().getJurCodesCollection());

        assertThat(multipleData.getTrackType()).isEqualTo("Open");
        assertThat(html).contains("Open");
    }

    @Test
    void clearEt1FieldsFromCaseData_clearsMarkupFieldsOnMultipleData() {
        multipleData.setEt1VettingBeforeYouStart("markup");
        multipleData.setTrackAllocation("track");
        multipleData.setEt1AddressDetails("addr");

        et1VettingService.clearEt1FieldsFromCaseData(multipleData);

        assertThat(multipleData.getEt1VettingBeforeYouStart()).isNull();
        assertThat(multipleData.getTrackAllocation()).isNull();
        assertThat(multipleData.getEt1AddressDetails()).isNull();
    }

    @Test
    void setEraFieldsForMultiple_setsNotApplicableWhenPreEra() {
        when(employmentRightsActService.isEraOctober2026(leadCaseDetails.getCaseData())).thenReturn(false);
        multipleData.setEt1VettingEraAssessmentMarkUp("markup");

        et1VettingService.setEraFieldsForMultiple(multipleData, leadCaseDetails.getCaseData());

        assertThat(multipleData.getEt1VettingEra()).isEqualTo(NOT_APPLICABLE);
        assertThat(multipleData.getEt1VettingEraAssessmentMarkUp()).isNull();
    }

    @Test
    void setEraFieldsForMultiple_preservesEraAnswerWhenPostEra() {
        when(employmentRightsActService.isEraOctober2026(leadCaseDetails.getCaseData())).thenReturn(true);
        multipleData.setEt1VettingEra(YES);
        multipleData.setEt1VettingEraAssessmentMarkUp("markup");

        et1VettingService.setEraFieldsForMultiple(multipleData, leadCaseDetails.getCaseData());

        assertThat(multipleData.getEt1VettingEra()).isEqualTo(YES);
        assertThat(multipleData.getEt1VettingEraAssessmentMarkUp()).isNull();
    }
}
