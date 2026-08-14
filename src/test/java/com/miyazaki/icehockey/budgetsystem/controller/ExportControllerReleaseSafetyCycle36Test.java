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

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 36 P2指示書の必須テスト1〜5に対応するControllerレベルの検証。
 * F-2(scope往復), F-3(操作ユーザー未設定停止), F-5(非正式活動名停止)を、実DBに接続せず
 * Mockitoモックだけで検証する（ExcelExportServiceは完全にモックのため実Excel生成は発生しない）。
 */
@WebMvcTest(ExportController.class)
class ExportControllerReleaseSafetyCycle36Test {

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

    // ===== F-2: scope=all_yearの編集往復・エラー遷移保持 =====

    @Test
    void yearSetup_scopeAllYear_modelKeepsAllYear() throws Exception {
        mockMvc.perform(get("/export/year/setup").param("year", "2026").param("scope", "all_year"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("scope", "all_year"));
    }

    @Test
    void yearSetup_scopeMissing_defaultsToFiltered() throws Exception {
        mockMvc.perform(get("/export/year/setup").param("year", "2026"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("scope", "filtered"));
    }

    @Test
    void yearSetup_scopeUnknownValue_normalizedToFiltered() throws Exception {
        mockMvc.perform(get("/export/year/setup").param("year", "2026").param("scope", "bogus"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("scope", "filtered"));
    }

    @Test
    void yearPreview_noData_redirectPreservesScopeAllYear() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of());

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*scope=all_year*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=no_data*"));
    }

    // ===== F-3: 操作ユーザー未設定ならダウンロードを停止する =====

    @Test
    void download_activeUserNull_redirectsUserRequired_excelServiceNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);

        mockMvc.perform(post("/export/download")
                        .param("exportType", "2-4")
                        .param("projectIds", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export?*error=user_required*"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void download_activeUserBlankPhone_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("   ");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(post("/export/download")
                        .param("exportType", "all")
                        .param("projectIds", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export?*error=user_required*"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void download_activeUserBlankName_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("   ");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(post("/export/download")
                        .param("exportType", "2-4")
                        .param("projectIds", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export?*error=user_required*"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void yearDownload_activeUserNull_redirectsToSetupWithScopePreserved() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);
        Project p = new Project();
        p.setId(11);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=user_required*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*scope=all_year*"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void yearDownload_activeUserBlankName_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("   ");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);
        Project p = new Project();
        p.setId(12);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=user_required*"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void yearDownload_activeUserBlankPhone_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("   ");
        when(userSettingService.getActiveUser()).thenReturn(user);
        Project p = new Project();
        p.setId(13);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=user_required*"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void download_usableActiveUser_proceedsToExcelService() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());

        mockMvc.perform(post("/export/download")
                        .param("exportType", "2-5")
                        .param("projectIds", "3"))
                .andExpect(status().isOk());
    }

    @Test
    void yearPreview_activeUserNull_redirectsToSetupWithScopePreserved() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);
        Project p = new Project();
        p.setId(5);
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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=user_required*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*scope=all_year*"));
    }

    // ===== F-5: 非正式な活動名なら様式2-4を含む出力をExcel生成前に停止する =====

    @Test
    void download_form24_nonOfficialName_redirects_exportForm24NeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(3));

        mockMvc.perform(post("/export/download")
                        .param("exportType", "2-4")
                        .param("projectIds", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/export?*error=non_official_name*"));

        verify(excelExportService, never()).exportForm24(anyList(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void download_form25Only_doesNotCheckOfficialProjectName() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());

        mockMvc.perform(post("/export/download")
                        .param("exportType", "2-5")
                        .param("projectIds", "3"))
                .andExpect(status().isOk());

        verify(excelExportService, never()).preflightOfficialProjectNames(anyList());
    }

    @Test
    void yearPreview_nonOfficialName_redirectsToSetupWithScopePreserved() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(7);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(7));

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
                .andExpect(redirectedUrlPattern("/export/year/setup?*error=non_official_name*"))
                .andExpect(redirectedUrlPattern("/export/year/setup?*scope=all_year*"));
    }
}
