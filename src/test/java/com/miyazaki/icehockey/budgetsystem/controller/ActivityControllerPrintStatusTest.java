package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.RouteMasterMapper;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.ProjectService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Cycle 24: 一覧の印刷バッジ1件トグル(POST /activity/print-status)が、
// 既存のProjectService#updatePrintedStatusAtomicを1IDで正しく再利用し、
// 異常系(不正ID・Service例外)で成功のように見せないことをDB接続なしで確認する。
@WebMvcTest(ActivityController.class)
class ActivityControllerPrintStatusTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ProjectMapper projectMapper;
    @MockitoBean private BudgetTypeMapper budgetTypeMapper;
    @MockitoBean private MemberMapper memberMapper;
    @MockitoBean private ProjectParticipantMapper participantMapper;
    @MockitoBean private ExpenseMapper expenseMapper;
    @MockitoBean private ProjectSummaryExpenseMapper summaryMapper;
    @MockitoBean private ProjectService projectService;
    @MockitoBean private ExcelExportService excelExportService;
    @MockitoBean private RouteMasterMapper routeMasterMapper;
    @MockitoBean private UserSettingService userSettingService;

    @Test
    void printStatus_validRequest_callsExistingAtomicServiceAndReturns200Json() throws Exception {
        doNothing().when(projectService).updatePrintedStatusAtomic(eq(List.of(42)), eq(true));

        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "42")
                        .param("isPrinted", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.projectId").value(42))
                .andExpect(jsonPath("$.isPrinted").value(true));

        verify(projectService).updatePrintedStatusAtomic(List.of(42), true);
    }

    @Test
    void printStatus_nonPositiveProjectId_returns400WithoutCallingService() throws Exception {
        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "0")
                        .param("isPrinted", "true"))
                .andExpect(status().isBadRequest());

        org.mockito.Mockito.verifyNoInteractions(projectService);
    }

    @Test
    void printStatus_serviceThrows_returns400NotSuccessJson() throws Exception {
        doThrow(new IllegalStateException("選択された活動(ID=99)が見つかりません。更新を中止しました。"))
                .when(projectService).updatePrintedStatusAtomic(eq(List.of(99)), eq(false));

        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "99")
                        .param("isPrinted", "false"))
                .andExpect(status().isBadRequest());
    }
}
