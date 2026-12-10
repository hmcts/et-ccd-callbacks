package uk.gov.hmcts.ecm.common.model.servicebus.tasks;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ObjectUtils;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelParent;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.AdditionalCaseInfoType;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@EqualsAndHashCode(callSuper = true)
@Data
@NoArgsConstructor
@SuperBuilder
@JsonIgnoreProperties(ignoreUnknown = true)
@Slf4j
public class Et1VettingDataTask extends DataTaskParent {

    private static final String NOT_APPLICABLE = "Not applicable";

    public Et1VettingDataTask(DataModelParent dataModelParent) {
        super(dataModelParent);
    }

    @Override
    public void run(SubmitEvent submitEvent) {
        CaseData caseData = submitEvent.getCaseData();
        Et1VettingDataModel model = (Et1VettingDataModel) dataModelParent;
        log.info("Applying multiple ET1 vetting data to case {}", caseData.getEthosCaseReference());

        copyVettingFields(caseData, model);
        mergeJurisdictionCodes(caseData, model.getVettingJurisdictionCodeCollection());
        applyEraFlag(caseData, model.getEt1VettingEra());

        if (model.getEt1HearingVenues() != null) {
            caseData.setSuggestedHearingVenues(model.getEt1HearingVenues());
        }
    }

    private void copyVettingFields(CaseData caseData, Et1VettingDataModel model) {
        caseData.setEt1VettingCompletedBy(model.getEt1VettingCompletedBy());
        caseData.setEt1DateCompleted(model.getEt1DateCompleted());
        caseData.setTrackType(model.getTrackType());
        caseData.setEt1VettingCanServeClaimYesOrNo(model.getEt1VettingCanServeClaimYesOrNo());
        caseData.setEt1VettingCanServeClaimNoReason(model.getEt1VettingCanServeClaimNoReason());
        caseData.setEt1VettingCanServeClaimGeneralNote(model.getEt1VettingCanServeClaimGeneralNote());
        caseData.setEt1VettingAcasCertIsYesOrNo1(model.getEt1VettingAcasCertIsYesOrNo1());
        caseData.setEt1VettingAcasCertExemptYesOrNo1(model.getEt1VettingAcasCertExemptYesOrNo1());
        caseData.setEt1VettingAcasCertIsYesOrNo2(model.getEt1VettingAcasCertIsYesOrNo2());
        caseData.setEt1VettingAcasCertExemptYesOrNo2(model.getEt1VettingAcasCertExemptYesOrNo2());
        caseData.setEt1VettingAcasCertIsYesOrNo3(model.getEt1VettingAcasCertIsYesOrNo3());
        caseData.setEt1VettingAcasCertExemptYesOrNo3(model.getEt1VettingAcasCertExemptYesOrNo3());
        caseData.setEt1VettingAcasCertIsYesOrNo4(model.getEt1VettingAcasCertIsYesOrNo4());
        caseData.setEt1VettingAcasCertExemptYesOrNo4(model.getEt1VettingAcasCertExemptYesOrNo4());
        caseData.setEt1VettingAcasCertIsYesOrNo5(model.getEt1VettingAcasCertIsYesOrNo5());
        caseData.setEt1VettingAcasCertExemptYesOrNo5(model.getEt1VettingAcasCertExemptYesOrNo5());
        caseData.setEt1VettingAcasCertIsYesOrNo6(model.getEt1VettingAcasCertIsYesOrNo6());
        caseData.setEt1VettingAcasCertExemptYesOrNo6(model.getEt1VettingAcasCertExemptYesOrNo6());
        caseData.setEt1VettingAcasCertGeneralNote(model.getEt1VettingAcasCertGeneralNote());
        caseData.setEt1VettingEra(model.getEt1VettingEra());
        caseData.setSubstantiveDefectsList(model.getSubstantiveDefectsList());
        caseData.setRule121aTextArea(model.getRule121aTextArea());
        caseData.setRule121bTextArea(model.getRule121bTextArea());
        caseData.setRule121cTextArea(model.getRule121cTextArea());
        caseData.setRule121dTextArea(model.getRule121dTextArea());
        caseData.setRule121daTextArea(model.getRule121daTextArea());
        caseData.setRule121eTextArea(model.getRule121eTextArea());
        caseData.setRule121fTextArea(model.getRule121fTextArea());
        caseData.setEt1SubstantiveDefectsGeneralNotes(model.getEt1SubstantiveDefectsGeneralNotes());
        caseData.setAreTheseCodesCorrect(model.getAreTheseCodesCorrect());
        caseData.setCodesCorrectGiveDetails(model.getCodesCorrectGiveDetails());
        caseData.setEt1JurisdictionCodeGeneralNotes(model.getEt1JurisdictionCodeGeneralNotes());
        caseData.setVettingJurisdictionCodeCollection(model.getVettingJurisdictionCodeCollection());
        caseData.setIsTrackAllocationCorrect(model.getIsTrackAllocationCorrect());
        caseData.setSuggestAnotherTrack(model.getSuggestAnotherTrack());
        caseData.setWhyChangeTrackAllocation(model.getWhyChangeTrackAllocation());
        caseData.setTrackAllocationGeneralNotes(model.getTrackAllocationGeneralNotes());
        caseData.setIsLocationCorrect(model.getIsLocationCorrect());
        caseData.setRegionalOfficeList(model.getRegionalOfficeList());
        caseData.setWhyChangeOffice(model.getWhyChangeOffice());
        caseData.setEt1LocationGeneralNotes(model.getEt1LocationGeneralNotes());
        caseData.setEt1TribunalRegion(model.getEt1TribunalRegion());
        caseData.setEt1HearingVenues(model.getEt1HearingVenues());
        caseData.setEt1SuggestHearingVenue(model.getEt1SuggestHearingVenue());
        caseData.setEt1HearingVenueGeneralNotes(model.getEt1HearingVenueGeneralNotes());
        caseData.setEt1GovOrMajorQuestion(model.getEt1GovOrMajorQuestion());
        caseData.setEt1ReasonableAdjustmentsQuestion(model.getEt1ReasonableAdjustmentsQuestion());
        caseData.setEt1ReasonableAdjustmentsTextArea(model.getEt1ReasonableAdjustmentsTextArea());
        caseData.setEt1VideoHearingQuestion(model.getEt1VideoHearingQuestion());
        caseData.setEt1VideoHearingTextArea(model.getEt1VideoHearingTextArea());
        caseData.setEt1FurtherQuestionsGeneralNotes(model.getEt1FurtherQuestionsGeneralNotes());
        caseData.setReferralToJudgeOrLOList(model.getReferralToJudgeOrLOList());
        caseData.setAclaimOfInterimReliefTextArea(model.getAclaimOfInterimReliefTextArea());
        caseData.setAstatutoryAppealTextArea(model.getAstatutoryAppealTextArea());
        caseData.setAnAllegationOfCommissionOfSexualOffenceTextArea(
                model.getAnAllegationOfCommissionOfSexualOffenceTextArea());
        caseData.setInsolvencyTextArea(model.getInsolvencyTextArea());
        caseData.setJurisdictionsUnclearTextArea(model.getJurisdictionsUnclearTextArea());
        caseData.setLengthOfServiceTextArea(model.getLengthOfServiceTextArea());
        caseData.setPotentiallyLinkedCasesInTheEcmTextArea(model.getPotentiallyLinkedCasesInTheEcmTextArea());
        caseData.setRule50IssuesTextArea(model.getRule50IssuesTextArea());
        caseData.setAnotherReasonForJudicialReferralTextArea(model.getAnotherReasonForJudicialReferralTextArea());
        caseData.setEt1JudgeReferralGeneralNotes(model.getEt1JudgeReferralGeneralNotes());
        caseData.setReferralToREJOrVPList(model.getReferralToREJOrVPList());
        caseData.setVexatiousLitigantOrderTextArea(model.getVexatiousLitigantOrderTextArea());
        caseData.setAnationalSecurityIssueTextArea(model.getAnationalSecurityIssueTextArea());
        caseData.setNationalMultipleOrPresidentialOrderTextArea(
                model.getNationalMultipleOrPresidentialOrderTextArea());
        caseData.setTransferToOtherRegionTextArea(model.getTransferToOtherRegionTextArea());
        caseData.setServiceAbroadTextArea(model.getServiceAbroadTextArea());
        caseData.setAsensitiveIssueTextArea(model.getAsensitiveIssueTextArea());
        caseData.setAnyPotentialConflictTextArea(model.getAnyPotentialConflictTextArea());
        caseData.setAnotherReasonREJOrVPTextArea(model.getAnotherReasonREJOrVPTextArea());
        caseData.setEt1REJOrVPReferralGeneralNotes(model.getEt1REJOrVPReferralGeneralNotes());
        caseData.setOtherReferralList(model.getOtherReferralList());
        caseData.setClaimOutOfTimeTextArea(model.getClaimOutOfTimeTextArea());
        caseData.setMultipleClaimTextArea(model.getMultipleClaimTextArea());
        caseData.setEmploymentStatusIssuesTextArea(model.getEmploymentStatusIssuesTextArea());
        caseData.setPidJurisdictionRegulatorTextArea(model.getPidJurisdictionRegulatorTextArea());
        caseData.setVideoHearingPreferenceTextArea(model.getVideoHearingPreferenceTextArea());
        caseData.setRule50IssuesForOtherReferralTextArea(model.getRule50IssuesForOtherReferralTextArea());
        caseData.setAnotherReasonForOtherReferralTextArea(model.getAnotherReasonForOtherReferralTextArea());
        caseData.setEt1OtherReferralGeneralNotes(model.getEt1OtherReferralGeneralNotes());
        caseData.setEt1VettingAdditionalInformationTextArea(model.getEt1VettingAdditionalInformationTextArea());
    }

    private void mergeJurisdictionCodes(CaseData caseData,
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

    private void applyEraFlag(CaseData caseData, String et1VettingEra) {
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
