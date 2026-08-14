package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.RouteMasterMapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.User;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.ProjectService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 32: 様式2-5/2-6の人数上限超過時、出力ストリームを開く前にredirectへ切り替わり、
 * HTTP 500や空レスポンスにならないこと・既存フィルタ条件が引き継がれることをDB接続なしで確認する。
 */
@WebMvcTest(ActivityController.class)
class ActivityControllerExportCapacityTest {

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

    @BeforeEach
    void stubUsableActiveUser() {
        // Cycle 36 Take2 NG-1: legacy export経路も操作ユーザー未設定チェックが先頭に入ったため、
        // 容量超過(この既存テスト群の本題)を検証したい場合は事前に有効な操作ユーザーをスタブする必要がある。
        User user = new User();
        user.setId(1);
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);
    }

    @Test
    void exportOne_form25CapacityExceeded_redirectsToActivityWithErrorCode_notServerError() throws Exception {
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form25_capacity"))
                .when(excelExportService).preflightCapacity(List.of(42), true, false);

        mockMvc.perform(get("/activity/42/export").param("form", "2-5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/activity?error=form25_capacity"));

        verify(excelExportService).preflightCapacity(List.of(42), true, false);
        verifyNoMoreInteractions(excelExportService);
    }

    @Test
    void exportOne_form24DoesNotTriggerCapacityCheck() throws Exception {
        mockMvc.perform(get("/activity/42/export").param("form", "2-4"))
                .andExpect(status().isOk());

        verify(excelExportService).exportForm24(anyList(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .preflightCapacity(anyList(), anyBoolean(), anyBoolean());
    }

    @Test
    void exportYear_form26CapacityExceeded_redirectsWithFiltersPreserved() throws Exception {
        Project p = new Project();
        p.setId(7);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, 1, 5, "成年男子", "テスト活動", null))
                .thenReturn(List.of(p));
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form26_capacity"))
                .when(excelExportService).preflightCapacity(List.of(7), true, true);

        mockMvc.perform(get("/activity/export/year")
                        .param("year", "2026")
                        .param("budgetTypeId", "1")
                        .param("month", "5")
                        .param("targetCategory", "成年男子")
                        .param("projectName", "テスト活動"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/activity?year=2026&budgetTypeId=1&month=5"
                        + "&targetCategory=%E6%88%90%E5%B9%B4%E7%94%B7%E5%AD%90"
                        + "&projectName=%E3%83%86%E3%82%B9%E3%83%88%E6%B4%BB%E5%8B%95"
                        + "&error=form26_capacity"));
    }

    @Test
    void exportAnnual_capacityExceeded_redirectsNotServerError() throws Exception {
        Project p = new Project();
        p.setId(9);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form_capacity"))
                .when(excelExportService).preflightCapacity(List.of(9), true, true);

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/activity?year=2026&error=form_capacity"));
    }
}
