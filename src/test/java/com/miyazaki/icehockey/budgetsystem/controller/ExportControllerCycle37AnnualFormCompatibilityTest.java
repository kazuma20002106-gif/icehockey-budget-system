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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 37 F-3: 年度末様式に存在しない費目があるとき、/export/year/preview・/export/year/download が
 * HTTP 500ではなくExcel生成前に302で/export/year/setupへ安全停止することをDB接続なしで検証する。
 * ガード順序(0件停止→操作ユーザー→正式活動名→人数上限→費目適合→生成)も併せて確認する。
 */
@WebMvcTest(ExportController.class)
class ExportControllerCycle37AnnualFormCompatibilityTest {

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

    private static User usableUser() {
        User user = new User();
        user.setId(1);
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("0985123456");
        return user;
    }

    private static ExcelExportService.AnnualFormCompatibilityException incompatibleException() {
        return new ExcelExportService.AnnualFormCompatibilityException(List.of(
                new ExcelExportService.AnnualFormIncompatibility("遠征試合", "トップチーム活用事業", List.of("駐車料金"))));
    }

    @Test
    void yearPreview_annualFormIncompatible_redirectsToSetup_buildAnnualPreviewNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(30);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(incompatibleException())
                .when(excelExportService).preflightAnnualFormCompatibility(List.of(30));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=annual_form_incompatible*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*scope=all_year*"));

        verify(excelExportService, never()).buildAnnualPreview(anyInt(), anyList(), any());
    }

    @Test
    void yearDownload_annualFormIncompatible_redirectsToSetup_exportAnnualClosingBookNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(31);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(incompatibleException())
                .when(excelExportService).preflightAnnualFormCompatibility(List.of(31));

        mockMvc.perform(post("/export/year/download")
                        .param("year", "2026")
                        .param("scope", "all_year")
                        .param("submitYear", "8")
                        .param("submitMonth", "4")
                        .param("submitDay", "1")
                        .param("organizationNamePart1", "宮崎県アイスホッケー")
                        .param("organizationNamePart2", "連盟")
                        .param("representativeTitleAndName", "会長　黒木 誠一郎"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=annual_form_incompatible*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*scope=all_year*"));

        verify(excelExportService, never())
                .exportAnnualClosingBook(anyInt(), anyList(), any(), any());
    }

    @Test
    void yearPreview_activeUserNull_neverReachesAnnualFormCompatibilityCheck() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);
        Project p = new Project();
        p.setId(32);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=user_required*"));

        verify(excelExportService, never()).preflightAnnualFormCompatibility(anyList());
    }

    @Test
    void yearPreview_nonOfficialName_neverReachesAnnualFormCompatibilityCheck() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(33);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(33));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=non_official_name*"));

        verify(excelExportService, never()).preflightAnnualFormCompatibility(anyList());
    }

    @Test
    void yearPreview_capacityExceeded_neverReachesAnnualFormCompatibilityCheck() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(34);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(new ExcelExportService.ExcelCapacityExceededException("form25_capacity"))
                .when(excelExportService).preflightCapacity(List.of(34), true, true);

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=form25_capacity*"));

        verify(excelExportService, never()).preflightAnnualFormCompatibility(anyList());
    }

    @Test
    void yearPreview_compatibleData_proceedsToPreview() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(35);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        ExcelExportService.AnnualPreviewData previewData = new ExcelExportService.AnnualPreviewData();
        previewData.getForm221().put("training", new ExcelExportService.CostBreakdownView());
        previewData.getForm221().put("top", new ExcelExportService.CostBreakdownView());
        previewData.getForm221().put("furusato", new ExcelExportService.CostBreakdownView());
        when(excelExportService.buildAnnualPreview(org.mockito.ArgumentMatchers.eq(2026), org.mockito.ArgumentMatchers.eq(List.of(35)), any()))
                .thenReturn(previewData);

        mockMvc.perform(post("/export/year/preview")
                        .param("year", "2026")
                        .param("scope", "all_year")
                        .param("submitYear", "8")
                        .param("submitMonth", "4")
                        .param("submitDay", "1")
                        .param("organizationNamePart1", "宮崎県アイスホッケー")
                        .param("organizationNamePart2", "連盟")
                        .param("representativeTitleAndName", "会長　黒木 誠一郎"))
                .andExpect(status().isOk());
    }

    @Test
    void yearSetup_errorAnnualFormIncompatible_modelContainsIncompatibilities() throws Exception {
        Project p = new Project();
        p.setId(36);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(incompatibleException())
                .when(excelExportService).preflightAnnualFormCompatibility(List.of(36));

        mockMvc.perform(get("/export/year/setup")
                        .param("year", "2026")
                        .param("scope", "all_year")
                        .param("error", "annual_form_incompatible"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("annualFormIncompatibilities"));
    }
}
