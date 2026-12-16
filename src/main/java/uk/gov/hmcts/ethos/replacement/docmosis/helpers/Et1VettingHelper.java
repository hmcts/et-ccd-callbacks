package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ObjectUtils;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.AdditionalCaseInfoType;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.et.common.model.generic.BaseCaseData;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.documents.Et1VettingData;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.documents.Et1VettingDocument;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.StringUtils.defaultIfEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.ET1_VETTING;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.STARTING_A_CLAIM;
import static uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType.getSelectedLabel;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.MONTH_STRING_DATE_FORMAT;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.EmploymentRightsActService.NOT_APPLICABLE;

/**
 * ET1 Vetting Helper provides methods to assist with the ET1 vetting event.
 */
public final class Et1VettingHelper {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final String TEMPLATE_NAME = "EM-TRB-EGW-ENG-01140.docx";
    public static final String ET1_VETTING_OUTPUT_NAME = "ET1 Vetting - %s.pdf";

    private Et1VettingHelper() {
        // Access through static methods
        OBJECT_MAPPER.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    }

    /**
     * This method generates the data in a JSON format stored in a String which allows Tornado to process the
     * information.
     *
     * @param caseData            contains the data from ET1 Vetting
     * @param userToken           contains the authentication token
     * @param dmStoreDocumentName contains the name of the document to be stored in DM Store
     * @return a string which contains the data in JSON Format which Tornado can use to process and generate the
     *      document
     * @throws JsonProcessingException if the JSON cannot be generated correctly, an error would be thrown. This could
     *                                 be due to an illegal character potentially existing in the data
     */
    public static String getDocumentRequest(CaseData caseData, String userToken, String dmStoreDocumentName)
            throws JsonProcessingException {
        Et1VettingData et1VettingData = Et1VettingData.builder()
                .ethosCaseReference(caseData.getEthosCaseReference())
                .et1VettingCanServeClaimYesOrNo(defaultIfEmpty(caseData.getEt1VettingCanServeClaimYesOrNo(), null))
                .et1VettingCanServeClaimNoReason(defaultIfEmpty(caseData.getEt1VettingCanServeClaimNoReason(), null))
                .et1VettingCanServeClaimGeneralNote(
                        defaultIfEmpty(caseData.getEt1VettingCanServeClaimGeneralNote(), null))
                .et1VettingAcasCertIsYesOrNo1(defaultIfEmpty(caseData.getEt1VettingAcasCertIsYesOrNo1(), null))
                .et1VettingAcasCertExemptYesOrNo1(defaultIfEmpty(caseData.getEt1VettingAcasCertExemptYesOrNo1(), null))
                .et1VettingAcasCertIsYesOrNo2(defaultIfEmpty(caseData.getEt1VettingAcasCertIsYesOrNo2(), null))
                .et1VettingAcasCertExemptYesOrNo2(defaultIfEmpty(caseData.getEt1VettingAcasCertExemptYesOrNo2(), null))
                .et1VettingAcasCertIsYesOrNo3(defaultIfEmpty(caseData.getEt1VettingAcasCertIsYesOrNo3(), null))
                .et1VettingAcasCertExemptYesOrNo3(defaultIfEmpty(caseData.getEt1VettingAcasCertExemptYesOrNo3(), null))
                .et1VettingAcasCertIsYesOrNo4(defaultIfEmpty(caseData.getEt1VettingAcasCertIsYesOrNo4(), null))
                .et1VettingAcasCertExemptYesOrNo4(defaultIfEmpty(caseData.getEt1VettingAcasCertExemptYesOrNo4(), null))
                .et1VettingAcasCertIsYesOrNo5(defaultIfEmpty(caseData.getEt1VettingAcasCertIsYesOrNo5(), null))
                .et1VettingAcasCertExemptYesOrNo5(defaultIfEmpty(caseData.getEt1VettingAcasCertExemptYesOrNo5(), null))
                .et1VettingAcasCertIsYesOrNo6(defaultIfEmpty(caseData.getEt1VettingAcasCertIsYesOrNo6(), null))
                .et1VettingAcasCertExemptYesOrNo6(defaultIfEmpty(caseData.getEt1VettingAcasCertExemptYesOrNo6(), null))
                .et1VettingAcasCertGeneralNote(defaultIfEmpty(caseData.getEt1VettingAcasCertGeneralNote(), null))
                .substantiveDefectsList(CollectionUtils.isEmpty(caseData.getSubstantiveDefectsList())
                        ? null
                        : caseData.getSubstantiveDefectsList().toString())
                .et1VettingEra(defaultIfEmpty(caseData.getEt1VettingEra(), null))
                .rule121aTextArea(defaultIfEmpty(caseData.getRule121aTextArea(), null))
                .rule121bTextArea(defaultIfEmpty(caseData.getRule121bTextArea(), null))
                .rule121cTextArea(defaultIfEmpty(caseData.getRule121cTextArea(), null))
                .rule121dTextArea(defaultIfEmpty(caseData.getRule121dTextArea(), null))
                .rule121daTextArea(defaultIfEmpty(caseData.getRule121daTextArea(), null))
                .rule121eTextArea(defaultIfEmpty(caseData.getRule121eTextArea(), null))
                .rule121fTextArea(defaultIfEmpty(caseData.getRule121fTextArea(), null))
                .et1SubstantiveDefectsGeneralNotes(
                        defaultIfEmpty(caseData.getEt1SubstantiveDefectsGeneralNotes(), null))
                .areTheseCodesCorrect(defaultIfEmpty(caseData.getAreTheseCodesCorrect(), null))
                .codesCorrectGiveDetails(defaultIfEmpty(caseData.getCodesCorrectGiveDetails(), null))
                .vettingJurisdictionCodeCollection(formatJurCodes(caseData.getVettingJurisdictionCodeCollection()))
                .et1JurisdictionCodeGeneralNotes(defaultIfEmpty(caseData.getEt1JurisdictionCodeGeneralNotes(), null))
                .trackAllocationCorrect(defaultIfEmpty(caseData.getIsTrackAllocationCorrect(), null))
                .suggestAnotherTrack(defaultIfEmpty(caseData.getSuggestAnotherTrack(), null))
                .whyChangeTrackAllocation(defaultIfEmpty(caseData.getWhyChangeTrackAllocation(), null))
                .trackAllocationGeneralNotes(defaultIfEmpty(caseData.getTrackAllocationGeneralNotes(), null))
                .correctLocation(defaultIfEmpty(caseData.getIsLocationCorrect(), null))
                .regionalOfficeList(getSelectedLabel(caseData.getRegionalOfficeList()).isPresent()
                        ? defaultIfEmpty(caseData.getRegionalOfficeList().getSelectedLabel(), null)
                        : null)
                .whyChangeOffice(defaultIfEmpty(caseData.getWhyChangeOffice(), null))
                .et1LocationGeneralNotes(defaultIfEmpty(caseData.getEt1LocationGeneralNotes(), null))
                .et1SuggestHearingVenue(defaultIfEmpty(caseData.getEt1SuggestHearingVenue(), null))
                .et1HearingVenues(getSelectedLabel(caseData.getEt1HearingVenues()).isPresent()
                        ? defaultIfEmpty(caseData.getEt1HearingVenues().getSelectedLabel(), null)
                        : null)
                .et1HearingVenueGeneralNotes(defaultIfEmpty(caseData.getEt1HearingVenueGeneralNotes(), null))
                .et1GovOrMajorQuestion(defaultIfEmpty(caseData.getEt1GovOrMajorQuestion(), null))
                .et1ReasonableAdjustmentsQuestion(defaultIfEmpty(caseData.getEt1ReasonableAdjustmentsQuestion(), null))
                .et1ReasonableAdjustmentsTextArea(defaultIfEmpty(caseData.getEt1ReasonableAdjustmentsTextArea(), null))
                .et1VideoHearingQuestion(defaultIfEmpty(caseData.getEt1VideoHearingQuestion(), null))
                .et1VideoHearingTextArea(defaultIfEmpty(caseData.getEt1VideoHearingTextArea(), null))
                .et1FurtherQuestionsGeneralNotes(defaultIfEmpty(caseData.getEt1FurtherQuestionsGeneralNotes(), null))
                .referralToJudgeOrLOList(CollectionUtils.isEmpty(caseData.getReferralToJudgeOrLOList())
                        ? null
                        : caseData.getReferralToJudgeOrLOList().toString())
                .claimOfInterimReliefTextArea(defaultIfEmpty(caseData.getAclaimOfInterimReliefTextArea(), null))
                .statutoryAppealTextArea(defaultIfEmpty(caseData.getAstatutoryAppealTextArea(), null))
                .anAllegationOfCommissionOfSexualOffenceTextArea(defaultIfEmpty(
                        caseData.getAnAllegationOfCommissionOfSexualOffenceTextArea(), null))
                .insolvencyTextArea(defaultIfEmpty(caseData.getInsolvencyTextArea(), null))
                .jurisdictionsUnclearTextArea(defaultIfEmpty(caseData.getJurisdictionsUnclearTextArea(), null))
                .lengthOfServiceTextArea(defaultIfEmpty(caseData.getLengthOfServiceTextArea(), null))
                .potentiallyLinkedCasesInTheEcmTextArea(defaultIfEmpty(
                        caseData.getPotentiallyLinkedCasesInTheEcmTextArea(), null))
                .rule50IssuesTextArea(defaultIfEmpty(caseData.getRule50IssuesTextArea(), null))
                .anotherReasonForJudicialReferralTextArea(defaultIfEmpty(
                        caseData.getAnotherReasonForJudicialReferralTextArea(), null))
                .et1JudgeReferralGeneralNotes(defaultIfEmpty(caseData.getEt1JudgeReferralGeneralNotes(), null))
                .referralToREJOrVPList(CollectionUtils.isEmpty(caseData.getReferralToREJOrVPList())
                        ? null
                        : caseData.getReferralToREJOrVPList().toString())
                .vexatiousLitigantOrderTextArea(defaultIfEmpty(caseData.getVexatiousLitigantOrderTextArea(), null))
                .nationalSecurityIssueTextArea(defaultIfEmpty(caseData.getAnationalSecurityIssueTextArea(), null))
                .nationalMultipleOrPresidentialOrderTextArea(defaultIfEmpty(
                        caseData.getNationalMultipleOrPresidentialOrderTextArea(), null))
                .transferToOtherRegionTextArea(defaultIfEmpty(caseData.getTransferToOtherRegionTextArea(), null))
                .serviceAbroadTextArea(defaultIfEmpty(caseData.getServiceAbroadTextArea(), null))
                .sensitiveIssueTextArea(defaultIfEmpty(caseData.getAsensitiveIssueTextArea(), null))
                .anyPotentialConflictTextArea(defaultIfEmpty(caseData.getAnyPotentialConflictTextArea(), null))
                .anotherReasonREJOrVPTextArea(defaultIfEmpty(caseData.getAnotherReasonREJOrVPTextArea(), null))
                .et1REJOrVPReferralGeneralNotes(defaultIfEmpty(caseData.getEt1REJOrVPReferralGeneralNotes(), null))
                .otherReferralList(CollectionUtils.isEmpty(caseData.getOtherReferralList())
                        ? null
                        : caseData.getOtherReferralList().toString())
                .claimOutOfTimeTextArea(defaultIfEmpty(caseData.getClaimOutOfTimeTextArea(), null))
                .multipleClaimTextArea(defaultIfEmpty(caseData.getMultipleClaimTextArea(), null))
                .employmentStatusIssuesTextArea(defaultIfEmpty(caseData.getEmploymentStatusIssuesTextArea(), null))
                .pidJurisdictionRegulatorTextArea(defaultIfEmpty(caseData.getPidJurisdictionRegulatorTextArea(), null))
                .videoHearingPreferenceTextArea(defaultIfEmpty(caseData.getVideoHearingPreferenceTextArea(), null))
                .rule50IssuesForOtherReferralTextArea(
                        defaultIfEmpty(caseData.getRule50IssuesForOtherReferralTextArea(), null))
                .anotherReasonForOtherReferralTextArea(
                        defaultIfEmpty(caseData.getAnotherReasonForOtherReferralTextArea(), null))
                .et1OtherReferralGeneralNotes(defaultIfEmpty(caseData.getEt1OtherReferralGeneralNotes(), null))
                .et1VettingAdditionalInformationTextArea(
                        defaultIfEmpty(caseData.getEt1VettingAdditionalInformationTextArea(), null))
                .et1DateCompleted(
                        defaultIfEmpty(caseData.getEt1DateCompleted(),
                                LocalDate.now().format(DateTimeFormatter.ofPattern(MONTH_STRING_DATE_FORMAT))))

                .et1VettingCompletedBy(defaultIfEmpty(caseData.getEt1VettingCompletedBy(), null))
                .build();

        Et1VettingDocument et1VettingDocument = Et1VettingDocument.builder()
                .accessKey(userToken)
                .outputName(dmStoreDocumentName)
                .templateName(TEMPLATE_NAME)
                .et1VettingData(et1VettingData)
                .build();

        return OBJECT_MAPPER.writeValueAsString(et1VettingDocument);
    }

    private static String formatJurCodes(List<VettingJurCodesTypeItem> vettingJurisdictionCodeCollection) {
        if (CollectionUtils.isEmpty(vettingJurisdictionCodeCollection)) {
            return "";
        }
        return vettingJurisdictionCodeCollection.stream()
                .map(j -> j.getValue().getEt1VettingJurCodeList())
                .collect(Collectors.joining(", "));
    }

    public static void addEt1VettingToDocTab(BaseCaseData caseData) {
        if (caseData.getEt1VettingDocument() == null) {
            return;
        }
        DocumentTypeItem documentTypeItem =
                DocumentHelper.createDocumentTypeItemFromTopLevel(caseData.getEt1VettingDocument(), STARTING_A_CLAIM,
                        ET1_VETTING, null);
        if (caseData.getDocumentCollection() == null) {
            caseData.setDocumentCollection(new ArrayList<>());
        }
        List<DocumentTypeItem> documents = caseData.getDocumentCollection();
        documents.removeIf(item -> item != null && isEt1VettingDocument(item.getValue()));
        documents.add(documentTypeItem);
    }

    private static boolean isEt1VettingDocument(DocumentType documentType) {
        if (documentType == null) {
            return false;
        }
        return ET1_VETTING.equals(documentType.getStartingClaimDocuments())
                || ET1_VETTING.equals(documentType.getDocumentType())
                || ET1_VETTING.equals(documentType.getTypeOfDocument());
    }

    public static CaseData buildVettingCaseDataForShellDocument(MultipleData multipleData) {
        CaseData target = new CaseData();
        String multipleRef = multipleData.getMultipleReference();
        target.setEthosCaseReference(multipleRef);
        target.setClaimant(multipleRef);
        copyVettingFields(multipleData, target);
        return target;
    }

    public static void copyVettingFields(BaseCaseData source, BaseCaseData target) {
        target.setEt1VettingCompletedBy(source.getEt1VettingCompletedBy());
        target.setEt1DateCompleted(source.getEt1DateCompleted());
        target.setTrackType(source.getTrackType());
        target.setEt1VettingCanServeClaimYesOrNo(source.getEt1VettingCanServeClaimYesOrNo());
        target.setEt1VettingCanServeClaimNoReason(source.getEt1VettingCanServeClaimNoReason());
        target.setEt1VettingCanServeClaimGeneralNote(source.getEt1VettingCanServeClaimGeneralNote());
        target.setEt1VettingAcasCertIsYesOrNo1(source.getEt1VettingAcasCertIsYesOrNo1());
        target.setEt1VettingAcasCertExemptYesOrNo1(source.getEt1VettingAcasCertExemptYesOrNo1());
        target.setEt1VettingAcasCertIsYesOrNo2(source.getEt1VettingAcasCertIsYesOrNo2());
        target.setEt1VettingAcasCertExemptYesOrNo2(source.getEt1VettingAcasCertExemptYesOrNo2());
        target.setEt1VettingAcasCertIsYesOrNo3(source.getEt1VettingAcasCertIsYesOrNo3());
        target.setEt1VettingAcasCertExemptYesOrNo3(source.getEt1VettingAcasCertExemptYesOrNo3());
        target.setEt1VettingAcasCertIsYesOrNo4(source.getEt1VettingAcasCertIsYesOrNo4());
        target.setEt1VettingAcasCertExemptYesOrNo4(source.getEt1VettingAcasCertExemptYesOrNo4());
        target.setEt1VettingAcasCertIsYesOrNo5(source.getEt1VettingAcasCertIsYesOrNo5());
        target.setEt1VettingAcasCertExemptYesOrNo5(source.getEt1VettingAcasCertExemptYesOrNo5());
        target.setEt1VettingAcasCertIsYesOrNo6(source.getEt1VettingAcasCertIsYesOrNo6());
        target.setEt1VettingAcasCertExemptYesOrNo6(source.getEt1VettingAcasCertExemptYesOrNo6());
        target.setEt1VettingAcasCertGeneralNote(source.getEt1VettingAcasCertGeneralNote());
        target.setEt1VettingEra(source.getEt1VettingEra());
        target.setSubstantiveDefectsList(source.getSubstantiveDefectsList());
        target.setRule121aTextArea(source.getRule121aTextArea());
        target.setRule121bTextArea(source.getRule121bTextArea());
        target.setRule121cTextArea(source.getRule121cTextArea());
        target.setRule121dTextArea(source.getRule121dTextArea());
        target.setRule121daTextArea(source.getRule121daTextArea());
        target.setRule121eTextArea(source.getRule121eTextArea());
        target.setRule121fTextArea(source.getRule121fTextArea());
        target.setEt1SubstantiveDefectsGeneralNotes(source.getEt1SubstantiveDefectsGeneralNotes());
        target.setAreTheseCodesCorrect(source.getAreTheseCodesCorrect());
        target.setCodesCorrectGiveDetails(source.getCodesCorrectGiveDetails());
        target.setEt1JurisdictionCodeGeneralNotes(source.getEt1JurisdictionCodeGeneralNotes());
        target.setVettingJurisdictionCodeCollection(source.getVettingJurisdictionCodeCollection());
        target.setIsTrackAllocationCorrect(source.getIsTrackAllocationCorrect());
        target.setSuggestAnotherTrack(source.getSuggestAnotherTrack());
        target.setWhyChangeTrackAllocation(source.getWhyChangeTrackAllocation());
        target.setTrackAllocationGeneralNotes(source.getTrackAllocationGeneralNotes());
        target.setIsLocationCorrect(source.getIsLocationCorrect());
        target.setRegionalOfficeList(source.getRegionalOfficeList());
        target.setWhyChangeOffice(source.getWhyChangeOffice());
        target.setEt1LocationGeneralNotes(source.getEt1LocationGeneralNotes());
        target.setEt1TribunalRegion(source.getEt1TribunalRegion());
        target.setEt1HearingVenues(source.getEt1HearingVenues());
        target.setEt1SuggestHearingVenue(source.getEt1SuggestHearingVenue());
        target.setEt1HearingVenueGeneralNotes(source.getEt1HearingVenueGeneralNotes());
        target.setEt1GovOrMajorQuestion(source.getEt1GovOrMajorQuestion());
        target.setEt1ReasonableAdjustmentsQuestion(source.getEt1ReasonableAdjustmentsQuestion());
        target.setEt1ReasonableAdjustmentsTextArea(source.getEt1ReasonableAdjustmentsTextArea());
        target.setEt1VideoHearingQuestion(source.getEt1VideoHearingQuestion());
        target.setEt1VideoHearingTextArea(source.getEt1VideoHearingTextArea());
        target.setEt1FurtherQuestionsGeneralNotes(source.getEt1FurtherQuestionsGeneralNotes());
        target.setReferralToJudgeOrLOList(source.getReferralToJudgeOrLOList());
        target.setAclaimOfInterimReliefTextArea(source.getAclaimOfInterimReliefTextArea());
        target.setAstatutoryAppealTextArea(source.getAstatutoryAppealTextArea());
        target.setAnAllegationOfCommissionOfSexualOffenceTextArea(
                source.getAnAllegationOfCommissionOfSexualOffenceTextArea());
        target.setInsolvencyTextArea(source.getInsolvencyTextArea());
        target.setJurisdictionsUnclearTextArea(source.getJurisdictionsUnclearTextArea());
        target.setLengthOfServiceTextArea(source.getLengthOfServiceTextArea());
        target.setPotentiallyLinkedCasesInTheEcmTextArea(source.getPotentiallyLinkedCasesInTheEcmTextArea());
        target.setRule50IssuesTextArea(source.getRule50IssuesTextArea());
        target.setAnotherReasonForJudicialReferralTextArea(source.getAnotherReasonForJudicialReferralTextArea());
        target.setEt1JudgeReferralGeneralNotes(source.getEt1JudgeReferralGeneralNotes());
        target.setReferralToREJOrVPList(source.getReferralToREJOrVPList());
        target.setVexatiousLitigantOrderTextArea(source.getVexatiousLitigantOrderTextArea());
        target.setAnationalSecurityIssueTextArea(source.getAnationalSecurityIssueTextArea());
        target.setNationalMultipleOrPresidentialOrderTextArea(
                source.getNationalMultipleOrPresidentialOrderTextArea());
        target.setTransferToOtherRegionTextArea(source.getTransferToOtherRegionTextArea());
        target.setServiceAbroadTextArea(source.getServiceAbroadTextArea());
        target.setAsensitiveIssueTextArea(source.getAsensitiveIssueTextArea());
        target.setAnyPotentialConflictTextArea(source.getAnyPotentialConflictTextArea());
        target.setAnotherReasonREJOrVPTextArea(source.getAnotherReasonREJOrVPTextArea());
        target.setEt1REJOrVPReferralGeneralNotes(source.getEt1REJOrVPReferralGeneralNotes());
        target.setOtherReferralList(source.getOtherReferralList());
        target.setClaimOutOfTimeTextArea(source.getClaimOutOfTimeTextArea());
        target.setMultipleClaimTextArea(source.getMultipleClaimTextArea());
        target.setEmploymentStatusIssuesTextArea(source.getEmploymentStatusIssuesTextArea());
        target.setPidJurisdictionRegulatorTextArea(source.getPidJurisdictionRegulatorTextArea());
        target.setVideoHearingPreferenceTextArea(source.getVideoHearingPreferenceTextArea());
        target.setRule50IssuesForOtherReferralTextArea(source.getRule50IssuesForOtherReferralTextArea());
        target.setAnotherReasonForOtherReferralTextArea(source.getAnotherReasonForOtherReferralTextArea());
        target.setEt1OtherReferralGeneralNotes(source.getEt1OtherReferralGeneralNotes());
        target.setEt1VettingAdditionalInformationTextArea(source.getEt1VettingAdditionalInformationTextArea());
    }

    public static void applyMultipleVettingToSingleCase(BaseCaseData source, CaseData target) {
        copyVettingFields(source, target);
        mergeJurisdictionCodes(target, source.getVettingJurisdictionCodeCollection());
        applyEraFlag(target, source.getEt1VettingEra());
        if (source.getEt1HearingVenues() != null) {
            target.setSuggestedHearingVenues(source.getEt1HearingVenues());
        }
    }

    private static void mergeJurisdictionCodes(CaseData caseData,
                                               List<VettingJurCodesTypeItem> vettingJurisdictionCodes) {
        if (CollectionUtils.isEmpty(vettingJurisdictionCodes)) {
            return;
        }
        List<JurCodesTypeItem> existingCollection = caseData.getJurCodesCollection();
        if (existingCollection == null) {
            existingCollection = new ArrayList<>();
            caseData.setJurCodesCollection(existingCollection);
        }
        Set<String> existingCodes = existingCollection.stream()
                .map(JurCodesTypeItem::getValue)
                .filter(Objects::nonNull)
                .map(JurCodesType::getJuridictionCodesList)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        for (VettingJurCodesTypeItem vettingItem : vettingJurisdictionCodes) {
            if (vettingItem == null || vettingItem.getValue() == null) {
                continue;
            }
            String code = vettingItem.getValue().getEt1VettingJurCodeList();
            if (code != null && existingCodes.add(code)) {
                JurCodesType newCode = new JurCodesType();
                newCode.setJuridictionCodesList(code);
                JurCodesTypeItem newItem = new JurCodesTypeItem();
                newItem.setId(UUID.randomUUID().toString());
                newItem.setValue(newCode);
                existingCollection.add(newItem);
            }
        }
    }

    private static void applyEraFlag(CaseData caseData, String et1VettingEra) {
        if (ObjectUtils.isEmpty(caseData.getAdditionalCaseInfoType())) {
            caseData.setAdditionalCaseInfoType(new AdditionalCaseInfoType());
        }
        if (YES.equals(et1VettingEra)) {
            caseData.getAdditionalCaseInfoType().setEra(YES);
        } else if (NO.equals(et1VettingEra) || NOT_APPLICABLE.equals(et1VettingEra)) {
            caseData.getAdditionalCaseInfoType().setEra(NO);
        }
    }

}
