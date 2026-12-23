package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.RouteMasterMapper;
import com.miyazaki.icehockey.budgetsystem.service.ConcurrentEditConflictException;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.ProjectService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Cycle 24: 一覧の印刷バッジ1件トグル(POST /activity/print-status)が、
// 異常系(不正ID・版不一致・Service例外)で成功のように見せないことをDB接続なしで確認する。
// Dex(P4) Take9 NG-35是正: 版照合なしのupdatePrintedStatusAtomicではなく、クライアントが保持する
// editVersionを版照合するupdatePrintedStatusWithVersionCheckを呼ぶことを確認する。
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
    void printStatus_validRequestWithCurrentVersion_callsVersionedServiceAndReturns200Json() throws Exception {
        when(projectService.updatePrintedStatusWithVersionCheck(eq(42), eq(true), eq(3))).thenReturn(4);

        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "42")
                        .param("isPrinted", "true")
                        .param("editVersion", "3"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.projectId").value(42))
                .andExpect(jsonPath("$.isPrinted").value(true))
                .andExpect(jsonPath("$.editVersion").value(4));

        verify(projectService).updatePrintedStatusWithVersionCheck(42, true, 3);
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
                .when(projectService).updatePrintedStatusWithVersionCheck(eq(99), eq(false), eq(1));

        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "99")
                        .param("isPrinted", "false")
                        .param("editVersion", "1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void printStatus_staleVersion_returns409ConflictWithoutAdoptingChange() throws Exception {
        // Dex(P4) Take9 NG-35是正: 版不一致(他画面の先行更新を見ていない)は409で安全停止し、
        // クライアントがその変更を追認できるような200成功レスポンスは返さない。
        doThrow(new ConcurrentEditConflictException("この活動は他の操作によって既に更新されています。"))
                .when(projectService).updatePrintedStatusWithVersionCheck(eq(7), eq(true), eq(0));

        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "7")
                        .param("isPrinted", "true")
                        .param("editVersion", "0"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("print_status_conflict"));
    }

    @Test
    void printStatus_missingEditVersion_isPassedAsNullAndRejectedByService() throws Exception {
        doThrow(new ConcurrentEditConflictException("版情報が不足しています。"))
                .when(projectService).updatePrintedStatusWithVersionCheck(eq(5), eq(true), isNull());

        mockMvc.perform(post("/activity/print-status")
                        .param("projectId", "5")
                        .param("isPrinted", "true"))
                .andExpect(status().isConflict());
    }
}
