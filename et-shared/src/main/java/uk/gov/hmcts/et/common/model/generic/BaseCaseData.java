package uk.gov.hmcts.et.common.model.generic;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bundle.Bundle;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.ReferralTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.CaseLocation;
import uk.gov.hmcts.et.common.model.ccd.types.DigitalCaseFileType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;

import java.util.List;

/**
 * Data common to single and multiple cases.
 */
@Getter
@Setter
public class BaseCaseData {
    // Update claimant email
    @JsonProperty("currentClaimantEmail")
    private String currentClaimantEmail;
    @JsonProperty("newClaimantEmail")
    private String newClaimantEmail;

    // Update respondent email
    @JsonProperty("respondentEmailUpdateSelection")
    private DynamicFixedListType respondentEmailUpdateSelection;
    @JsonProperty("currentRespondentEmail")
    private String currentRespondentEmail;
    @JsonProperty("newRespondentEmail")
    private String newRespondentEmail;

    //Referral
    @JsonProperty("referralCollection")
    private List<ReferralTypeItem> referralCollection;
    @JsonProperty("referralHearingDetails")
    private String referralHearingDetails;
    @JsonProperty("selectReferral")
    private DynamicFixedListType selectReferral;
    //Referral Type
    @JsonProperty("referCaseTo")
    private String referCaseTo;
    @JsonProperty("referentEmail")
    private String referentEmail;
    @JsonProperty("isUrgent")
    private String isUrgent;
    @JsonProperty("referralSubject")
    private String referralSubject;
    @JsonProperty("referralSubjectSpecify")
    private String referralSubjectSpecify;
    @JsonProperty("referralDetails")
    private String referralDetails;
    @JsonProperty("referralDocument")
    private List<DocumentTypeItem> referralDocument;
    @JsonProperty("referralInstruction")
    private String referralInstruction;
    @JsonProperty("referredBy")
    private String referredBy;
    @JsonProperty("referralDate")
    private String referralDate;

    //Referral Update
    @JsonProperty("updateReferralNumber")
    private String updateReferralNumber;
    @JsonProperty("updateReferCaseTo")
    private String updateReferCaseTo;
    @JsonProperty("updateReferentEmail")
    private String updateReferentEmail;
    @JsonProperty("updateIsUrgent")
    private String updateIsUrgent;
    @JsonProperty("updateReferralSubject")
    private String updateReferralSubject;
    @JsonProperty("updateReferralSubjectSpecify")
    private String updateReferralSubjectSpecify;
    @JsonProperty("updateReferralDetails")
    private String updateReferralDetails;
    @JsonProperty("updateReferralDocument")
    private List<DocumentTypeItem> updateReferralDocument;
    @JsonProperty("updateReferralInstruction")
    private String updateReferralInstruction;

    //Referral Reply
    @JsonProperty("hearingAndReferralDetails")
    private String hearingAndReferralDetails;
    @JsonProperty("directionTo")
    private String directionTo;
    @JsonProperty("replyToEmailAddress")
    private String replyToEmailAddress;
    @JsonProperty("isUrgentReply")
    private String isUrgentReply;
    @JsonProperty("directionDetails")
    private String directionDetails;
    @JsonProperty("replyDocument")
    private List<DocumentTypeItem> replyDocument;
    @JsonProperty("replyGeneralNotes")
    private String replyGeneralNotes;
    @JsonProperty("replyTo")
    private String replyTo;
    @JsonProperty("replyDetails")
    private String replyDetails;
    @JsonProperty("isJudge")
    private String isJudge;

    //Close Referral
    @JsonProperty("closeReferralHearingDetails")
    private String closeReferralHearingDetails;
    @JsonProperty("confirmCloseReferral")
    private List<String> confirmCloseReferral;
    @JsonProperty("closeReferralGeneralNotes")
    private String closeReferralGeneralNotes;

    //Document collection
    private List<DocumentTypeItem> documentCollection;
    private List<DocumentTypeItem> claimantDocumentCollection;
    private List<DocumentTypeItem> legalrepDocumentCollection;

    @JsonProperty("digitalCaseFile")
    private DigitalCaseFileType digitalCaseFile;

    @JsonProperty("bundleConfiguration")
    private String bundleConfiguration;

    @JsonProperty("caseBundles")
    private List<Bundle> caseBundles;

    private String nextListedDate;

    @JsonProperty("caseManagementLocation")
    private CaseLocation caseManagementLocation;
    @JsonProperty("managingOffice")
    private String managingOffice;

    // ET1 Vetting
    @JsonProperty("trackType")
    private String trackType;
    @JsonProperty("et1VettingDocument")
    private UploadedDocumentType et1VettingDocument;
    @JsonProperty("et1VettingBeforeYouStart")
    private String et1VettingBeforeYouStart;
    @JsonProperty("et1VettingClaimantDetailsMarkUp")
    private String et1VettingClaimantDetailsMarkUp;
    @JsonProperty("et1VettingRespondentDetailsMarkUp")
    private String et1VettingRespondentDetailsMarkUp;
    @JsonProperty("et1VettingCanServeClaimYesOrNo")
    private String et1VettingCanServeClaimYesOrNo;
    @JsonProperty("et1VettingCanServeClaimNoReason")
    private String et1VettingCanServeClaimNoReason;
    @JsonProperty("et1VettingCanServeClaimGeneralNote")
    private String et1VettingCanServeClaimGeneralNote;
    @JsonProperty("et1VettingRespondentAcasDetails1")
    private String et1VettingRespondentAcasDetails1;
    @JsonProperty("et1VettingRespondentAcasDetails2")
    private String et1VettingRespondentAcasDetails2;
    @JsonProperty("et1VettingRespondentAcasDetails3")
    private String et1VettingRespondentAcasDetails3;
    @JsonProperty("et1VettingRespondentAcasDetails4")
    private String et1VettingRespondentAcasDetails4;
    @JsonProperty("et1VettingRespondentAcasDetails5")
    private String et1VettingRespondentAcasDetails5;
    @JsonProperty("et1VettingRespondentAcasDetails6")
    private String et1VettingRespondentAcasDetails6;
    @JsonProperty("et1VettingAcasCertIsYesOrNo1")
    private String et1VettingAcasCertIsYesOrNo1;
    @JsonProperty("et1VettingAcasCertExemptYesOrNo1")
    private String et1VettingAcasCertExemptYesOrNo1;
    @JsonProperty("et1VettingAcasCertIsYesOrNo2")
    private String et1VettingAcasCertIsYesOrNo2;
    @JsonProperty("et1VettingAcasCertExemptYesOrNo2")
    private String et1VettingAcasCertExemptYesOrNo2;
    @JsonProperty("et1VettingAcasCertIsYesOrNo3")
    private String et1VettingAcasCertIsYesOrNo3;
    @JsonProperty("et1VettingAcasCertExemptYesOrNo3")
    private String et1VettingAcasCertExemptYesOrNo3;
    @JsonProperty("et1VettingRespondentAcasDetailsLabel4")
    private String et1VettingRespondentAcasDetailsLabel4;
    @JsonProperty("et1VettingAcasCertIsYesOrNo4")
    private String et1VettingAcasCertIsYesOrNo4;
    @JsonProperty("et1VettingAcasCertExemptYesOrNo4")
    private String et1VettingAcasCertExemptYesOrNo4;
    @JsonProperty("et1VettingAcasCertIsYesOrNo5")
    private String et1VettingAcasCertIsYesOrNo5;
    @JsonProperty("et1VettingAcasCertExemptYesOrNo5")
    private String et1VettingAcasCertExemptYesOrNo5;
    @JsonProperty("et1VettingAcasCertIsYesOrNo6")
    private String et1VettingAcasCertIsYesOrNo6;
    @JsonProperty("et1VettingAcasCertExemptYesOrNo6")
    private String et1VettingAcasCertExemptYesOrNo6;
    @JsonProperty("et1VettingAcasCertGeneralNote")
    private String et1VettingAcasCertGeneralNote;
    @JsonProperty("et1VettingEraAssessmentMarkUp")
    private String et1VettingEraAssessmentMarkUp;
    @JsonProperty("et1VettingEra")
    private String et1VettingEra;
    @JsonProperty("et1VettingCompletedBy")
    private String et1VettingCompletedBy;
    @JsonProperty("et1DateCompleted")
    private String et1DateCompleted;
    @JsonProperty("substantiveDefectsList")
    private List<String> substantiveDefectsList;
    @JsonProperty("rule121aTextArea")
    private String rule121aTextArea;
    @JsonProperty("rule121bTextArea")
    private String rule121bTextArea;
    @JsonProperty("rule121cTextArea")
    private String rule121cTextArea;
    @JsonProperty("rule121dTextArea")
    private String rule121dTextArea;
    @JsonProperty("rule121daTextArea")
    private String rule121daTextArea;
    @JsonProperty("rule121eTextArea")
    private String rule121eTextArea;
    @JsonProperty("rule121fTextArea")
    private String rule121fTextArea;
    @JsonProperty("et1SubstantiveDefectsGeneralNotes")
    private String et1SubstantiveDefectsGeneralNotes;
    @JsonProperty("areTheseCodesCorrect")
    private String areTheseCodesCorrect;
    @JsonProperty("codesCorrectGiveDetails")
    private String codesCorrectGiveDetails;
    @JsonProperty("et1JurisdictionCodeGeneralNotes")
    private String et1JurisdictionCodeGeneralNotes;
    @JsonProperty("existingJurisdictionCodes")
    private String existingJurisdictionCodes;
    @JsonProperty("vettingJurisdictionCodeCollection")
    private List<VettingJurCodesTypeItem> vettingJurisdictionCodeCollection;
    @JsonProperty("isTrackAllocationCorrect")
    private String isTrackAllocationCorrect;
    @JsonProperty("suggestAnotherTrack")
    private String suggestAnotherTrack;
    @JsonProperty("whyChangeTrackAllocation")
    private String whyChangeTrackAllocation;
    @JsonProperty("trackAllocationGeneralNotes")
    private String trackAllocationGeneralNotes;
    @JsonProperty("isLocationCorrect")
    private String isLocationCorrect;
    @JsonProperty("whyChangeOffice")
    private String whyChangeOffice;
    @JsonProperty("et1LocationGeneralNotes")
    private String et1LocationGeneralNotes;
    @JsonProperty("trackAllocation")
    private String trackAllocation;
    @JsonProperty("tribunalAndOfficeLocation")
    private String tribunalAndOfficeLocation;
    @JsonProperty("regionalOffice")
    private String regionalOffice;
    @JsonProperty("regionalOfficeList")
    private DynamicFixedListType regionalOfficeList;
    @JsonProperty("et1AddressDetails")
    private String et1AddressDetails;
    @JsonProperty("et1TribunalRegion")
    private String et1TribunalRegion;
    @JsonProperty("et1HearingVenues")
    private DynamicFixedListType et1HearingVenues;
    @JsonProperty("et1SuggestHearingVenue")
    private String et1SuggestHearingVenue;
    @JsonProperty("et1HearingVenueGeneralNotes")
    private String et1HearingVenueGeneralNotes;
    @JsonProperty("et1GovOrMajorQuestion")
    private String et1GovOrMajorQuestion;
    @JsonProperty("et1ReasonableAdjustmentsQuestion")
    private String et1ReasonableAdjustmentsQuestion;
    @JsonProperty("et1ReasonableAdjustmentsTextArea")
    private String et1ReasonableAdjustmentsTextArea;
    @JsonProperty("et1VideoHearingQuestion")
    private String et1VideoHearingQuestion;
    @JsonProperty("et1VideoHearingTextArea")
    private String et1VideoHearingTextArea;
    @JsonProperty("et1FurtherQuestionsGeneralNotes")
    private String et1FurtherQuestionsGeneralNotes;
    @JsonProperty("referralToJudgeOrLOList")
    private List<String> referralToJudgeOrLOList;
    @JsonProperty("aClaimOfInterimReliefTextArea")
    private String aclaimOfInterimReliefTextArea;
    @JsonProperty("aStatutoryAppealTextArea")
    private String astatutoryAppealTextArea;
    @JsonProperty("anAllegationOfCommissionOfSexualOffenceTextArea")
    private String anAllegationOfCommissionOfSexualOffenceTextArea;
    @JsonProperty("insolvencyTextArea")
    private String insolvencyTextArea;
    @JsonProperty("jurisdictionsUnclearTextArea")
    private String jurisdictionsUnclearTextArea;
    @JsonProperty("lengthOfServiceTextArea")
    private String lengthOfServiceTextArea;
    @JsonProperty("potentiallyLinkedCasesInTheEcmTextArea")
    private String potentiallyLinkedCasesInTheEcmTextArea;
    @JsonProperty("rule50IssuesTextArea")
    private String rule50IssuesTextArea;
    @JsonProperty("anotherReasonForJudicialReferralTextArea")
    private String anotherReasonForJudicialReferralTextArea;
    @JsonProperty("et1JudgeReferralGeneralNotes")
    private String et1JudgeReferralGeneralNotes;
    @JsonProperty("referralToREJOrVPList")
    private List<String> referralToREJOrVPList;
    @JsonProperty("vexatiousLitigantOrderTextArea")
    private String vexatiousLitigantOrderTextArea;
    @JsonProperty("aNationalSecurityIssueTextArea")
    private String anationalSecurityIssueTextArea;
    @JsonProperty("nationalMultipleOrPresidentialOrderTextArea")
    private String nationalMultipleOrPresidentialOrderTextArea;
    @JsonProperty("transferToOtherRegionTextArea")
    private String transferToOtherRegionTextArea;
    @JsonProperty("serviceAbroadTextArea")
    private String serviceAbroadTextArea;
    @JsonProperty("aSensitiveIssueTextArea")
    private String asensitiveIssueTextArea;
    @JsonProperty("anyPotentialConflictTextArea")
    private String anyPotentialConflictTextArea;
    @JsonProperty("anotherReasonREJOrVPTextArea")
    private String anotherReasonREJOrVPTextArea;
    @JsonProperty("et1REJOrVPReferralGeneralNotes")
    private String et1REJOrVPReferralGeneralNotes;
    @JsonProperty("otherReferralList")
    private List<String> otherReferralList;
    @JsonProperty("claimOutOfTimeTextArea")
    private String claimOutOfTimeTextArea;
    @JsonProperty("multipleClaimTextArea")
    private String multipleClaimTextArea;
    @JsonProperty("employmentStatusIssuesTextArea")
    private String employmentStatusIssuesTextArea;
    @JsonProperty("pidJurisdictionRegulatorTextArea")
    private String pidJurisdictionRegulatorTextArea;
    @JsonProperty("videoHearingPreferenceTextArea")
    private String videoHearingPreferenceTextArea;
    @JsonProperty("rule50IssuesForOtherReferralTextArea")
    private String rule50IssuesForOtherReferralTextArea;
    @JsonProperty("anotherReasonForOtherReferralTextArea")
    private String anotherReasonForOtherReferralTextArea;
    @JsonProperty("et1OtherReferralGeneralNotes")
    private String et1OtherReferralGeneralNotes;
    @JsonProperty("et1VettingAdditionalInformationTextArea")
    private String et1VettingAdditionalInformationTextArea;
}
