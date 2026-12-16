package uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.PreAcceptDataModel;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MessageHandlerTestHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;

import java.io.IOException;
import java.util.List;
import javax.naming.NameNotFoundException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ACCEPTED_STATE;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class SingleReadingServiceTest {

    @InjectMocks
    private SingleReadingService singleReadingService;
    @Mock
    private CcdClient ccdClient;
    @Mock
    private AdminUserService userService;
    @Mock
    private SingleUpdateService singleUpdateService;
    @Mock
    private SingleTransferService singleTransferService;

    private List<SubmitEvent> submitEvents;
    private static final String USER_TOKEN = "my-test-token";

    @BeforeEach
    void setUp() {
        SubmitEvent submitEvent = new SubmitEvent();
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference("4150002/2020");
        submitEvent.setCaseData(caseData);
        submitEvent.setState(ACCEPTED_STATE);
        submitEvents = List.of(submitEvent);
    }

    @Test
    void sendUpdateToSingleLogic() throws IOException, NameNotFoundException {
        var updateCaseMsg = MessageHandlerTestHelper.generateUpdateCaseMsg();
        when(userService.getAdminUserToken()).thenReturn(USER_TOKEN);
        when(ccdClient.retrieveCasesElasticSearch(anyString(), anyString(), anyList())).thenReturn(submitEvents);

        singleReadingService.sendUpdateToSingleLogic(updateCaseMsg);

        verify(singleUpdateService, times(1)).sendUpdate(submitEvents.get(0), USER_TOKEN, updateCaseMsg);
        verifyNoInteractions(singleTransferService);
    }

    @Test
    void sendTransferredToSingleLogic() throws IOException, NameNotFoundException {
        var updateCaseMsg = MessageHandlerTestHelper.generateCreationSingleCaseMsg();
        when(userService.getAdminUserToken()).thenReturn(USER_TOKEN);
        when(ccdClient.retrieveCasesElasticSearch(anyString(), anyString(), anyList())).thenReturn(submitEvents);

        singleReadingService.sendUpdateToSingleLogic(updateCaseMsg);

        verify(singleTransferService).sendTransferred(submitEvents.get(0), USER_TOKEN, updateCaseMsg);
        verifyNoInteractions(singleUpdateService);
    }

    @Test
    void sendUpdateToSingleLogicNoCasesFound() throws IOException, NameNotFoundException {
        var updateCaseMsg = MessageHandlerTestHelper.generateCreationSingleCaseMsg();
        when(userService.getAdminUserToken()).thenReturn(USER_TOKEN);
        when(ccdClient.retrieveCasesElasticSearch(anyString(), anyString(), anyList())).thenReturn(null);

        singleReadingService.sendUpdateToSingleLogic(updateCaseMsg);

        verifyNoInteractions(singleTransferService);
        verifyNoInteractions(singleUpdateService);
    }

    @Test
    void sendUpdateToSingleLogic_vettingCaseNotFoundThrowsNameNotFoundException() throws IOException {
        var updateCaseMsg = MessageHandlerTestHelper.generateUpdateCaseMsg();
        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().build());
        when(userService.getAdminUserToken()).thenReturn(USER_TOKEN);
        when(ccdClient.retrieveCasesElasticSearch(anyString(), anyString(), anyList())).thenReturn(List.of());

        assertThrows(NameNotFoundException.class,
            () -> singleReadingService.sendUpdateToSingleLogic(updateCaseMsg));
    }

    @Test
    void sendUpdateToSingleLogic_preAcceptCaseNotFoundThrowsNameNotFoundException() throws IOException {
        var updateCaseMsg = MessageHandlerTestHelper.generateUpdateCaseMsg();
        updateCaseMsg.setDataModelParent(PreAcceptDataModel.builder().build());
        when(userService.getAdminUserToken()).thenReturn(USER_TOKEN);
        when(ccdClient.retrieveCasesElasticSearch(anyString(), anyString(), anyList())).thenReturn(List.of());

        assertThrows(NameNotFoundException.class,
            () -> singleReadingService.sendUpdateToSingleLogic(updateCaseMsg));
    }
}
