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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 36 Take2 NG-1 / Take3 NG-3・NG-4: ActivityControllerに残っているlegacy Excel出力3経路
 * (/activity/{id}/export, /activity/export/year, /activity/export/annual)が、
 * 操作ユーザー未設定(null/氏名空白/電話空白)・非正式活動名の両方でExcel生成前に確実に停止することを
 * DB接続なしで検証する。
 */
@WebMvcTest(ActivityController.class)
class ActivityControllerReleaseSafetyCycle36Take2Test {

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

    private static User usableUser() {
        User user = new User();
        user.setId(1);
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("0985123456");
        return user;
    }

    // ===== /activity/{id}/export =====

    @Test
    void exportOne_activeUserNull_redirectsUserRequired_excelServiceNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);

        mockMvc.perform(get("/activity/42/export").param("form", "all"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=user_required"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void exportOne_activeUserBlankName_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("   ");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(get("/activity/42/export").param("form", "2-4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=user_required"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void exportOne_activeUserBlankPhone_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(get("/activity/42/export").param("form", "2-5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=user_required"));

        verifyNoInteractions(excelExportService);
    }

    @Test
    void exportOne_usableActiveUser_proceedsToExistingExcelExport() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());

        mockMvc.perform(get("/activity/42/export").param("form", "2-4"))
                .andExpect(status().isOk());
    }

    // ===== /activity/export/year =====

    @Test
    void exportYear_activeUserNull_redirectsUserRequired_excelServiceNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);

        mockMvc.perform(get("/activity/export/year").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=user_required"));

        verifyNoInteractions(excelExportService);
        org.mockito.Mockito.verifyNoInteractions(projectMapper);
    }

    @Test
    void exportYear_activeUserBlankName_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("   ");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(get("/activity/export/year").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=user_required"));

        verifyNoInteractions(excelExportService);
        org.mockito.Mockito.verifyNoInteractions(projectMapper);
    }

    @Test
    void exportYear_activeUserBlankPhone_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(get("/activity/export/year").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=user_required"));

        verifyNoInteractions(excelExportService);
        org.mockito.Mockito.verifyNoInteractions(projectMapper);
    }

    @Test
    void exportYear_nonOfficialName_redirects_excelServiceExportMethodNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(22);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        org.mockito.Mockito.doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(22));

        mockMvc.perform(get("/activity/export/year").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=non_official_name"));

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .exportYearlySummary(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any());
    }

    /** Cycle 38 Stage2: CCクルーBのレビューで、legacy /activity/export/year だけこの検査が漏れていることが判明し追加した */
    @Test
    void exportYear_annualFormIncompatible_redirects_excelServiceExportMethodNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(23);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        org.mockito.Mockito.doThrow(new ExcelExportService.AnnualFormCompatibilityException(List.of(
                        new ExcelExportService.AnnualFormIncompatibility("遠征試合", "トップチーム活用事業", List.of("駐車料金"))))
        ).when(excelExportService).preflightAnnualFormCompatibility(List.of(23));

        mockMvc.perform(get("/activity/export/year").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=annual_form_incompatible"));

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .exportYearlySummary(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void exportYear_usableActiveUser_proceedsToExistingExcelExport() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(20);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));

        mockMvc.perform(get("/activity/export/year").param("year", "2026"))
                .andExpect(status().isOk());
    }

    // ===== /activity/export/annual =====

    @Test
    void exportAnnual_activeUserNull_redirectsUserRequired_excelServiceNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(null);

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=user_required"));

        verifyNoInteractions(excelExportService);
        org.mockito.Mockito.verifyNoInteractions(projectMapper);
    }

    @Test
    void exportAnnual_activeUserBlankName_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("   ");
        user.setPhoneNumber("0985123456");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=user_required"));

        verifyNoInteractions(excelExportService);
        org.mockito.Mockito.verifyNoInteractions(projectMapper);
    }

    @Test
    void exportAnnual_activeUserBlankPhone_redirectsUserRequired() throws Exception {
        User user = new User();
        user.setName("黒木 誠一郎");
        user.setPhoneNumber("");
        when(userSettingService.getActiveUser()).thenReturn(user);

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=user_required"));

        verifyNoInteractions(excelExportService);
        org.mockito.Mockito.verifyNoInteractions(projectMapper);
    }

    @Test
    void exportAnnual_nonOfficialName_redirects_excelServiceExportMethodNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(23);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        org.mockito.Mockito.doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(23));

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=non_official_name"));

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .exportAnnualClosingBook(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void exportAnnual_usableActiveUser_proceedsToExistingExcelExport() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(21);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().isOk());
    }

    // ===== Cycle 37 F-3: /activity/export/annual の年度末費目不適合ガード =====

    @Test
    void exportAnnual_annualFormIncompatible_redirects_exportAnnualClosingBookNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        Project p = new Project();
        p.setId(24);
        p.setEventDate(LocalDate.of(2026, 5, 1));
        when(projectMapper.findFiltered(2026, null, null, null, null, null)).thenReturn(List.of(p));
        org.mockito.Mockito.doThrow(new ExcelExportService.AnnualFormCompatibilityException(List.of(
                        new ExcelExportService.AnnualFormIncompatibility("遠征試合", "トップチーム活用事業", List.of("駐車料金"))))
        ).when(excelExportService).preflightAnnualFormCompatibility(List.of(24));

        mockMvc.perform(get("/activity/export/annual").param("year", "2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?year=2026&error=annual_form_incompatible"));

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .exportAnnualClosingBook(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any());
    }

    // ===== Take3 NG-3: /activity/{id}/export の非正式活動名ガード =====

    @Test
    void exportOne_form24_nonOfficialName_redirects_exportForm24NeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        org.mockito.Mockito.doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(42));

        mockMvc.perform(get("/activity/42/export").param("form", "2-4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=non_official_name"));

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .exportForm24(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void exportOne_formAll_nonOfficialName_redirects_exportAllFormsNeverCalled() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());
        org.mockito.Mockito.doThrow(new ExcelExportService.NonOfficialProjectNameException("[コピー] 強化練習"))
                .when(excelExportService).preflightOfficialProjectNames(List.of(42));

        mockMvc.perform(get("/activity/42/export").param("form", "all"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=non_official_name"));

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .exportAllFormsForProjects(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void exportOne_form25Only_doesNotCheckOfficialProjectName() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());

        mockMvc.perform(get("/activity/42/export").param("form", "2-5"))
                .andExpect(status().isOk());

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .preflightOfficialProjectNames(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void exportOne_form26Only_doesNotCheckOfficialProjectName() throws Exception {
        when(userSettingService.getActiveUser()).thenReturn(usableUser());

        mockMvc.perform(get("/activity/42/export").param("form", "2-6"))
                .andExpect(status().isOk());

        org.mockito.Mockito.verify(excelExportService, org.mockito.Mockito.never())
                .preflightOfficialProjectNames(org.mockito.ArgumentMatchers.anyList());
    }
}
