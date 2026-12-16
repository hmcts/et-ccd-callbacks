package uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.CloseDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.LegalRepDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.PreAcceptDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.ResetStateDataModel;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.MultipleErrors;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.MultipleCounterRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.MultipleErrorsRepository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;
import javax.naming.NameNotFoundException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class UpdateManagementServiceTest {

    @InjectMocks
    private transient UpdateManagementService updateManagementService;
    @Mock
    private transient MultipleCounterRepository multipleCounterRepository;
    @Mock
    private transient MultipleErrorsRepository multipleErrorsRepository;
    @Mock
    private transient MultipleUpdateService multipleUpdateService;
    @Mock
    private transient SingleReadingService singleReadingService;
    @Mock
    private LegalRepAccessService legalRepAccessService;

    private transient UpdateCaseMsg updateCaseMsg;

    @BeforeEach
    void setUp() {
        updateCaseMsg = generateUpdateCaseMsg();
    }

    @Test
    void updateLogic() throws IOException, InterruptedException, NameNotFoundException {
        when(multipleCounterRepository.persistentQGetNextMultipleCountVal(
            updateCaseMsg.getMultipleRef())).thenReturn(1);
        when(multipleErrorsRepository.findByMultipleref(updateCaseMsg.getMultipleRef())).thenReturn(new ArrayList<>());

        updateManagementService.updateLogic(updateCaseMsg);

        verify(singleReadingService).sendUpdateToSingleLogic(updateCaseMsg);
        verifyNoMoreInteractions(singleReadingService);
        verify(multipleUpdateService).sendUpdateToMultipleLogic(eq(updateCaseMsg), any());
        verifyNoMoreInteractions(multipleUpdateService);
        verify(multipleCounterRepository).persistentQGetNextMultipleCountVal(updateCaseMsg.getMultipleRef());
        verify(multipleCounterRepository, times(1))
            .findByMultipleref(updateCaseMsg.getMultipleRef());
        verify(multipleCounterRepository).deleteAllInBatch(new ArrayList<>());
        verify(multipleErrorsRepository, times(2))
            .findByMultipleref(updateCaseMsg.getMultipleRef());
        verify(multipleErrorsRepository).deleteAllInBatch(new ArrayList<>());
        verifyNoMoreInteractions(multipleErrorsRepository);
        verifyNoMoreInteractions(multipleCounterRepository);
    }

    @Test
    void updateLogicWithErrorsDefaultConstructor() throws IOException, InterruptedException,
        NameNotFoundException {
        MultipleErrors multipleErrors = new MultipleErrors();
        when(multipleCounterRepository.persistentQGetNextMultipleCountVal(
            updateCaseMsg.getMultipleRef())).thenReturn(1);
        when(multipleErrorsRepository.findByMultipleref(updateCaseMsg.getMultipleRef())).thenReturn(new ArrayList<>(
            Collections.singletonList(multipleErrors)));

        updateManagementService.updateLogic(updateCaseMsg);

        verify(singleReadingService).sendUpdateToSingleLogic(updateCaseMsg);
        verifyNoMoreInteractions(singleReadingService);
        verify(multipleUpdateService).sendUpdateToMultipleLogic(eq(updateCaseMsg), any());
        verifyNoMoreInteractions(multipleUpdateService);
        verify(multipleCounterRepository).persistentQGetNextMultipleCountVal(updateCaseMsg.getMultipleRef());
        verify(multipleCounterRepository, times(1))
            .findByMultipleref(updateCaseMsg.getMultipleRef());
        verify(multipleCounterRepository).deleteAllInBatch(new ArrayList<>());
        verify(multipleErrorsRepository, times(2))
            .findByMultipleref(updateCaseMsg.getMultipleRef());
        verify(multipleErrorsRepository)
            .deleteAllInBatch(new ArrayList<>(Collections.singletonList(new MultipleErrors())));
        verifyNoMoreInteractions(multipleErrorsRepository);
        verifyNoMoreInteractions(multipleCounterRepository);
    }

    @Test
    void addUnrecoverableErrorToDatabase() {
        updateManagementService.addUnrecoverableErrorToDatabase(updateCaseMsg);

        verify(multipleErrorsRepository).persistentQLogMultipleError(
            updateCaseMsg.getMultipleRef(),
            updateCaseMsg.getEthosCaseReference(),
            "Unprocessable message");
        verifyNoMoreInteractions(multipleErrorsRepository);
    }

    @Test
    void addUnrecoverableErrorToDatabase_vettingUsesScopedKeyAndPiiFreeReason() {
        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().build());

        updateManagementService.addUnrecoverableErrorToDatabase(
            updateCaseMsg, new NameNotFoundException("not found"));

        verify(multipleErrorsRepository).persistentQLogMultipleError(
            "6000001:VET",
            "240001/2024",
            "240001/2024 failed on vetting (case could not be found) - please vet this case manually.");
    }

    @Test
    void updateLogic_preAcceptUsesScopedCounterAndErrorsKey() throws IOException, InterruptedException,
        NameNotFoundException {
        updateCaseMsg.setDataModelParent(PreAcceptDataModel.builder().build());
        when(multipleCounterRepository.persistentQGetNextMultipleCountVal("6000001:ACC")).thenReturn(1);
        when(multipleErrorsRepository.findByMultipleref("6000001:ACC")).thenReturn(new ArrayList<>());

        updateManagementService.updateLogic(updateCaseMsg);

        verify(multipleCounterRepository).persistentQGetNextMultipleCountVal("6000001:ACC");
        verify(multipleErrorsRepository, times(2)).findByMultipleref("6000001:ACC");
        verify(multipleUpdateService).sendUpdateToMultipleLogic(eq(updateCaseMsg), any());
    }

    @Test
    void updateLogicResetState() throws IOException, InterruptedException, NameNotFoundException {
        ResetStateDataModel resetStateDataModel = ResetStateDataModel.builder().build();
        updateCaseMsg.setDataModelParent(resetStateDataModel);
        updateManagementService.updateLogic(updateCaseMsg);

        for (String key : new String[]{"6000001", "6000001:VET", "6000001:ACC", "6000001:REJ"}) {
            verify(multipleCounterRepository).findByMultipleref(key);
            verify(multipleErrorsRepository).findByMultipleref(key);
        }
        verify(multipleCounterRepository, times(4)).deleteAllInBatch(new ArrayList<>());
        verify(multipleErrorsRepository, times(4)).deleteAllInBatch(new ArrayList<>());
        verifyNoMoreInteractions(multipleErrorsRepository);
        verifyNoMoreInteractions(multipleCounterRepository);
    }

    @Test
    void legalRepAccessModel() throws NameNotFoundException, IOException, InterruptedException {
        LegalRepDataModel legalRepDataModel = LegalRepDataModel.builder().build();
        updateCaseMsg.setDataModelParent(legalRepDataModel);
        updateManagementService.updateLogic(updateCaseMsg);
        verify(legalRepAccessService).run(any());
    }

    private UpdateCaseMsg generateUpdateCaseMsg() {
        UpdateCaseMsg msg = new UpdateCaseMsg();
        msg.setMsgId(UUID.randomUUID().toString());
        msg.setJurisdiction("EMPLOYMENT");
        msg.setCaseTypeId("ET_EnglandWales");
        msg.setMultipleRef("6000001");
        msg.setEthosCaseReference("240001/2024");
        msg.setTotalCases("1");
        msg.setUsername("test@test.com");
        msg.setDataModelParent(new CloseDataModel());
        msg.setConfirmation(YES);
        return msg;
    }
}
