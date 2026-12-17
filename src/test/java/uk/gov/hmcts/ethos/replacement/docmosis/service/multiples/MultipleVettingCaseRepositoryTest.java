package uk.gov.hmcts.ethos.replacement.docmosis.service.multiples;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;

import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;

@ExtendWith(MockitoExtension.class)
class MultipleVettingCaseRepositoryTest {

    @Mock
    private NamedParameterJdbcTemplate jdbcTemplate;

    private MultipleVettingCaseRepository repository;

    @BeforeEach
    void setUp() {
        repository = new MultipleVettingCaseRepository(jdbcTemplate, new ObjectMapper());
    }

    @Test
    void findLeadCase_returnsDeserializedCaseDetails() throws Exception {
        try (ResultSet resultSet = mock(ResultSet.class)) {
            when(resultSet.getLong("reference")).thenReturn(1_700_000_000_000_002L);
            when(resultSet.getString("state")).thenReturn("Submitted");
            when(resultSet.getString("case_type_id")).thenReturn(ENGLANDWALES_CASE_TYPE_ID);
            when(resultSet.getString("case_data"))
                    .thenReturn("{\"ethosCaseReference\":\"6000001/2026\",\"claimant\":\"Jane Doe\"}");

            when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                    .thenAnswer(invocation -> {
                        RowMapper<CaseDetails> mapper = invocation.getArgument(2);
                        return List.of(mapper.mapRow(resultSet, 0));
                    });

            Optional<CaseDetails> result = repository.findLeadCase(
                    ENGLANDWALES_CASE_TYPE_ID, "6000001", "6000001/2026");

            assertThat(result).isPresent();
            assertThat(result.get().getCaseId()).isEqualTo("1700000000000002");
            assertThat(result.get().getState()).isEqualTo("Submitted");
            assertThat(result.get().getCaseData().getEthosCaseReference()).isEqualTo("6000001/2026");
            assertThat(result.get().getCaseData().getClaimant()).isEqualTo("Jane Doe");
        }
    }

    @Test
    void findLeadCase_blankInputsReturnsEmpty() {
        assertThat(repository.findLeadCase("", "6000001", "6000001/2026")).isEmpty();
        assertThat(repository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, " ", "6000001/2026")).isEmpty();
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void findLeadCaseDataByMultipleCaseRef_returnsLeadCaseData() throws Exception {
        try (ResultSet resultSet = mock(ResultSet.class)) {
            when(resultSet.getLong("reference")).thenReturn(1_700_000_000_000_002L);
            when(resultSet.getString("state")).thenReturn("Vetted");
            when(resultSet.getString("case_type_id")).thenReturn(ENGLANDWALES_CASE_TYPE_ID);
            when(resultSet.getString("case_data"))
                    .thenReturn("{\"ethosCaseReference\":\"6000001/2026\",\"et1VettingCompletedBy\":\"Case Worker\"}");

            when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                    .thenAnswer(invocation -> {
                        RowMapper<CaseDetails> mapper = invocation.getArgument(2);
                        return List.of(mapper.mapRow(resultSet, 0));
                    });

            Optional<CaseData> result = repository.findLeadCaseDataByMultipleCaseRef(
                    1_700_000_000_000_001L, "6000001", "6000001/2026");

            assertThat(result).isPresent();
            assertThat(result.get().getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        }
    }

    @Test
    void findLeadCaseDataByMultipleCaseRef_invalidJsonReturnsEmpty() throws Exception {
        try (ResultSet resultSet = mock(ResultSet.class)) {
            when(resultSet.getLong("reference")).thenReturn(1_700_000_000_000_002L);
            when(resultSet.getString("case_data")).thenReturn("{invalid-json");

            when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                    .thenAnswer(invocation -> {
                        RowMapper<CaseDetails> mapper = invocation.getArgument(2);
                        CaseDetails mapped = mapper.mapRow(resultSet, 0);
                        return mapped == null ? java.util.Collections.singletonList(null) : List.of(mapped);
                    });

            Optional<CaseData> result = repository.findLeadCaseDataByMultipleCaseRef(
                    1_700_000_000_000_001L, "6000001", "6000001/2026");

            assertThat(result).isEmpty();
        }
    }

    @Test
    void findEligibleSingleCaseRefsForVetting_returnsMatchingSubmittedRefsOnly() {
        when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of("6000001/2026", "6000002/2026"));

        List<String> refs = repository.findEligibleSingleCaseRefsForVetting(
                ENGLANDWALES_CASE_TYPE_ID, "6000001");

        assertThat(refs).containsExactly("6000001/2026", "6000002/2026");
        ArgumentCaptor<MapSqlParameterSource> paramsCaptor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbcTemplate).query(anyString(), paramsCaptor.capture(), any(RowMapper.class));
        assertThat(paramsCaptor.getValue().getValue("states")).isEqualTo(List.of("Submitted"));
    }

    @Test
    void findEligibleSingleCaseRefsForVetting_blankInputsReturnsEmptyList() {
        assertThat(repository.findEligibleSingleCaseRefsForVetting(ENGLANDWALES_CASE_TYPE_ID, "")).isEmpty();
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void findEligibleSingleCaseRefsForPreAccept_acceptAndRejectRequireVettedState() {
        when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of("6000082/2026", "6000083/2026"));

        List<String> acceptRefs = repository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", true);
        List<String> rejectRefs = repository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", false);

        assertThat(acceptRefs).containsExactly("6000082/2026", "6000083/2026");
        assertThat(rejectRefs).containsExactly("6000082/2026", "6000083/2026");

        ArgumentCaptor<MapSqlParameterSource> paramsCaptor = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbcTemplate, times(2)).query(anyString(), paramsCaptor.capture(), any(RowMapper.class));
        assertThat(paramsCaptor.getAllValues().get(0).getValue("states"))
                .isEqualTo(List.of("Vetted", "Rejected"));
        assertThat(paramsCaptor.getAllValues().get(1).getValue("states"))
                .isEqualTo(List.of("Vetted"));
    }

    @Test
    void hasSubmittedSingleCases_returnsTrueWhenSubmittedCasesExist() {
        when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of("6000082/2026"));

        assertThat(repository.hasSubmittedSingleCases(ENGLANDWALES_CASE_TYPE_ID, "6000005")).isTrue();
    }

    @Test
    void findMultipleNoteByCaseId_returnsNoteAndHandlesInvalidCaseId() {
        when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of("Existing failure note"));

        assertThat(repository.findMultipleNoteByCaseId(1_700_000_000_000_001L))
                .contains("Existing failure note");
        assertThat(repository.findMultipleNoteByCaseId(0L)).isEmpty();
    }

    @Test
    void findMultipleDataByCaseId_returnsDeserializedMultipleData() throws Exception {
        try (ResultSet resultSet = mock(ResultSet.class)) {
            when(resultSet.getString("case_data"))
                    .thenReturn("{\"multipleReference\":\"6000001\",\"et1VettingCompletedBy\":\"Case Worker\"}");
            when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                    .thenAnswer(invocation -> {
                        RowMapper<MultipleData> mapper = invocation.getArgument(2);
                        return List.of(mapper.mapRow(resultSet, 0));
                    });

            Optional<MultipleData> result = repository.findMultipleDataByCaseId(1_700_000_000_000_001L);

            assertThat(result).isPresent();
            assertThat(result.get().getMultipleReference()).isEqualTo("6000001");
            assertThat(result.get().getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        }
    }

    @Test
    void findMultipleDataByCaseId_handlesInvalidCaseIdAndInvalidJson() throws Exception {
        assertThat(repository.findMultipleDataByCaseId(0L)).isEmpty();

        try (ResultSet resultSet = mock(ResultSet.class)) {
            when(resultSet.getString("case_data")).thenReturn("{invalid-json");
            when(jdbcTemplate.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class)))
                    .thenAnswer(invocation -> {
                        RowMapper<MultipleData> mapper = invocation.getArgument(2);
                        MultipleData mapped = mapper.mapRow(resultSet, 0);
                        return mapped == null ? java.util.Collections.singletonList(null) : List.of(mapped);
                    });

            assertThat(repository.findMultipleDataByCaseId(1_700_000_000_000_001L)).isEmpty();
        }
    }

    @Test
    void isVettingInProgress_checksActiveCounterAndQueues() {
        when(jdbcTemplate.queryForObject(anyString(), any(MapSqlParameterSource.class), any(Class.class)))
                .thenReturn(Boolean.TRUE)
                .thenReturn(Boolean.FALSE);

        assertThat(repository.isVettingInProgress("6000005")).isTrue();
        assertThat(repository.isVettingInProgress("6000005")).isFalse();
        assertThat(repository.isVettingInProgress(" ")).isFalse();
    }

    @Test
    void isShellVetted_checksPersistedShellVettingFields() {
        when(jdbcTemplate.queryForObject(anyString(), any(MapSqlParameterSource.class), any(Class.class)))
                .thenReturn(Boolean.TRUE)
                .thenReturn(Boolean.FALSE);

        assertThat(repository.isShellVetted(1_700_000_000_000_001L)).isTrue();
        assertThat(repository.isShellVetted(1_700_000_000_000_001L)).isFalse();
        assertThat(repository.isShellVetted(0L)).isFalse();
    }
}
