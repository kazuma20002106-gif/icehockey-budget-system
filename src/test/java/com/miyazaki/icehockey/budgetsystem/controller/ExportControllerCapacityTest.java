package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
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

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 32: /export/download と /export/year/preview・/export/year/download が、
 * 様式2-5/2-6の人数上限超過時にHTTP 500や空レスポンスにならず、
 * 入力済みの絞り込み条件・提出情報を保持したままredirectすることをDB接続なしで確認する。
 * Cycle 36 F-3: これらのdownload/preview系はすべて操作ユーザー未設定ならExcel生成前に停止するため、
 * 容量超過(この既存テスト群の本題)を検証したい場合は事前に有効な操作ユーザーをスタブする必要がある。
 */
@WebMvcTest(ExportController.class)
class ExportControllerCapacityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ProjectMapper projectMapper;
    @MockitoBean private ExcelExportService excelExportService;
    @MockitoBean private ProjectSummaryExpenseMapper summaryMapper;
    @MockitoBean private ProjectParticipantMapper participantMapper;
    @MockitoBean private ExpenseMapper expenseMapper;
    @MockitoBean private UserSettingService userSettingService;
    @MockitoBean private BudgetTypeMapper budgetTypeMapper;
    @MockitoBean private ProjectService projectService;

    @BeforeEach
    void stubUsableActiveUser() {
        User user = new User();
        user.setId(1);
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);
    }

    @Test
    void download_exportTypeAll_form26CapacityExceeded_redirectsWithFiltersPreserved_notServerError() throws Exception {
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form_capacity"))
                .when(excelExportService).preflightCapacity(List.of(3), true, true);

        mockMvc.perform(post("/export/download")
                        .param("exportType", "all")
                        .param("projectIds", "3")
                        .param("year", "2026")
                        .param("budgetTypeId", "2")
                        .param("printedStatus", "unprinted"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export?*year=2026*"))
                .andExpect(redirectedUrlPattern("/export?*budgetTypeId=2*"))
                .andExpect(redirectedUrlPattern("/export?*printedStatus=unprinted*"))
                .andExpect(redirectedUrlPattern("/export?*error=form_capacity*"));
    }

    @Test
    void download_exportType22_doesNotTriggerCapacityCheck() throws Exception {
        mockMvc.perform(post("/export/download")
                        .param("exportType", "2-2")
                        .param("projectIds", "3"))
                .andExpect(status().isOk());

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .preflightCapacity(org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void yearPreview_form25CapacityExceeded_redirectsToSetupWithConditionsPreserved() throws Exception {
        Project p = new Project();
        p.setId(5);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form25_capacity"))
                .when(excelExportService).preflightCapacity(List.of(5), true, true);

        mockMvc.perform(post("/export/year/preview")
                        .param("year", "2026")
                        .param("scope", "all_year")
                        .param("submitYear", "8")
                        .param("submitMonth", "4")
                        .param("submitDay", "1")
                        .param("organizationNamePart1", "宮崎県アイスホッケー")
                        .param("organizationNamePart2", "連盟")
                        .param("representativeTitleAndName", "会長　黒木 誠一郎"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=form25_capacity*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*submitYear=8*"));
    }

    @Test
    void yearDownload_form26CapacityExceeded_redirectsNotServerError() throws Exception {
        Project p = new Project();
        p.setId(6);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, 1, null, null, null, null)).thenReturn(List.of(p));
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form26_capacity"))
                .when(excelExportService).preflightCapacity(List.of(6), true, true);

        mockMvc.perform(post("/export/year/download")
                        .param("year", "2026")
                        .param("budgetTypeId", "1")
                        .param("submitYear", "8")
                        .param("submitMonth", "4")
                        .param("submitDay", "1")
                        .param("organizationNamePart1", "宮崎県アイスホッケー")
                        .param("organizationNamePart2", "連盟")
                        .param("representativeTitleAndName", "会長　黒木 誠一郎"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=form26_capacity*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*budgetTypeId=1*"));
    }
}
