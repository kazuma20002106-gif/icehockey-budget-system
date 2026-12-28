package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import com.miyazaki.icehockey.budgetsystem.model.User;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/export")
public class ExportController {

    @Autowired private ProjectMapper projectMapper;
    @Autowired private ExcelExportService excelExportService;
    @Autowired private ProjectSummaryExpenseMapper summaryMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private BudgetTypeMapper budgetTypeMapper;
    @Autowired private com.miyazaki.icehockey.budgetsystem.service.ProjectService projectService;

    @GetMapping
    public String index(@RequestParam(value = "year", required = false) Integer year,
                        @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                        @RequestParam(value = "month", required = false) Integer month,
                        @RequestParam(value = "targetCategory", required = false) String targetCategory,
                        @RequestParam(value = "projectName", required = false) String projectName,
                        @RequestParam(value = "printedStatus", required = false) String printedStatus,
                        @RequestParam(value = "error", required = false) String error,
                        Model model) {
        if (year == null) year = currentFiscalYear();
        // printedStatus未指定（初回アクセス）は未印刷のみを既定表示にする。ユーザーが明示的に選んだ値はそのまま維持する
        boolean printedStatusDefaulted = (printedStatus == null || printedStatus.isBlank());
        String effectivePrintedStatus = printedStatusDefaulted ? "unprinted" : printedStatus;

        List<Project> projects = projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, effectivePrintedStatus);

        model.addAttribute("projects", projects);
        model.addAttribute("budgetTypes", budgetTypeMapper.findAll());
        model.addAttribute("years", availableFiscalYears());
        model.addAttribute("selectedYear", year);
        model.addAttribute("selectedBudgetTypeId", budgetTypeId);
        model.addAttribute("selectedMonth", month);
        model.addAttribute("selectedTargetCategory", targetCategory);
        model.addAttribute("selectedProjectName", projectName);
        model.addAttribute("selectedPrintedStatus", effectivePrintedStatus);
        model.addAttribute("error", error);
        return "export/index";
    }

    // ===== 出力画面での印刷状態一括更新（Cycle 19）。ダウンロード処理からは呼び出さない =====
    @PostMapping("/bulk/status")
    public String bulkStatus(@RequestParam(value = "projectIds", required = false) List<Integer> projectIds,
                             @RequestParam("isPrinted") boolean isPrinted,
                             @RequestParam(value = "year", required = false) Integer year,
                             @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                             @RequestParam(value = "month", required = false) Integer month,
                             @RequestParam(value = "targetCategory", required = false) String targetCategory,
                             @RequestParam(value = "projectName", required = false) String projectName,
                             @RequestParam(value = "printedStatus", required = false) String printedStatus) {
        if (projectIds == null || projectIds.isEmpty()) {
            return "redirect:" + exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "no_selection");
        }
        try {
            // Service層の@Transactionalメソッドへ移し、1件でも不正なIDが混ざれば全件ロールバックする
            // （Cycle 21: コントローラのforループだけで終わらせない）
            projectService.updatePrintedStatusAtomic(projectIds, isPrinted);
        } catch (RuntimeException e) {
            return "redirect:" + exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "invalid_selection");
        }
        return "redirect:" + exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, null);
    }

    /** 印刷状態更新後、現在の絞り込み条件をできる限り維持したまま /export へ戻るためのURLを組み立てる */
    private String exportRedirectUrl(Integer year, Integer budgetTypeId, Integer month, String targetCategory,
            String projectName, String printedStatus, String error) {
        return org.springframework.web.util.UriComponentsBuilder.fromPath("/export")
                .queryParamIfPresent("year", java.util.Optional.ofNullable(year))
                .queryParamIfPresent("budgetTypeId", java.util.Optional.ofNullable(budgetTypeId))
                .queryParamIfPresent("month", java.util.Optional.ofNullable(month))
                .queryParamIfPresent("targetCategory", java.util.Optional.ofNullable(targetCategory))
                .queryParamIfPresent("projectName", java.util.Optional.ofNullable(projectName))
                .queryParamIfPresent("printedStatus", java.util.Optional.ofNullable(printedStatus))
                .queryParamIfPresent("error", java.util.Optional.ofNullable(error))
                .encode(java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toUriString();
    }

    @PostMapping("/preview")
    public String preview(@RequestParam("exportType") String exportType,
                          @RequestParam(value = "projectIds", required = false) List<Integer> projectIds,
                          @RequestParam(value = "year", required = false) Integer year,
                          @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                          @RequestParam(value = "month", required = false) Integer month,
                          @RequestParam(value = "targetCategory", required = false) String targetCategory,
                          @RequestParam(value = "projectName", required = false) String projectName,
                          @RequestParam(value = "printedStatus", required = false) String printedStatus,
                          Model model) {
        if (projectIds == null || projectIds.isEmpty()) {
            return "redirect:" + exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "no_selection");
        }

        // Dex(P4) NG-12: 2-5(名簿のみ・金額を含まない)以外は、未確認の旧データや高速代のみの参加者を
        // 含む対象を、画面に警告を出すだけで確定値として表示してきた（値自体は生成済みだった）。
        // 生成前にここで安全停止し、警告ではなく中止へ変える（ダウンロードと同じ基準・同じエラーコード）。
        boolean isForm25 = "2-5".equals(exportType);
        boolean isForm26 = "2-6".equals(exportType);
        boolean isAllForms = !("2-2".equals(exportType) || "2-4".equals(exportType) || isForm25 || isForm26);
        boolean need26 = isForm26 || isAllForms;
        if (!isForm25) {
            try {
                excelExportService.preflightTollConfirmation(projectIds);
                if (need26) {
                    excelExportService.preflightTollOnlyParticipants(projectIds);
                }
            } catch (ExcelExportService.UnconfirmedTollDataException e) {
                return "redirect:" + exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "toll_unconfirmed");
            } catch (ExcelExportService.TollOnlyParticipantException e) {
                return "redirect:" + exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "toll_only_participant");
            }
        }

        model.addAttribute("exportType", exportType);
        model.addAttribute("projectIds", projectIds);
        model.addAttribute("activeUser", userSettingService.getActiveUser());
        // 通常previewからの「一覧に戻る」で /export の検索条件6項目を復元するために引き継ぐ（P4 Take2対応）
        model.addAttribute("backYear", year);
        model.addAttribute("backBudgetTypeId", budgetTypeId);
        model.addAttribute("backMonth", month);
        model.addAttribute("backTargetCategory", targetCategory);
        model.addAttribute("backProjectName", projectName);
        model.addAttribute("backPrintedStatus", printedStatus);

        if ("2-2".equals(exportType)) {
            long totalRental = 0, totalSupplies = 0, totalParking = 0, totalCompensation = 0, totalService = 0;
            long totalTransport = 0, totalAccommodation = 0, totalTravelMisc = 0;

            for (int id : projectIds) {
                ProjectSummaryExpense sum = summaryMapper.findByProjectId(id);
                List<ProjectParticipant> parts = participantMapper.findByProjectId(id);

                if (sum != null) {
                    totalRental += nz(sum.getRentalCost());
                    totalSupplies += nz(sum.getSuppliesCost());
                    totalParking += nz(sum.getParkingCost());
                    totalCompensation += nz(sum.getCompensationCost());
                    totalService += nz(sum.getServiceCost());
                    totalTravelMisc += nz(sum.getTravelMiscCost()) * parts.size() * nz(sum.getTravelMiscDays());
                }

                for (ProjectParticipant p : parts) {
                    List<Expense> exList = expenseMapper.findByProjectParticipantId(p.getId());
                    Expense aggregated = Expense.aggregate(exList);
                    if (aggregated != null) {
                        // Cycle 46: 画面集計も燃料代＋有料道路代を1回だけ合算する。
                        totalTransport += nz(aggregated.getTransportCost()) + aggregated.getTollTotal();
                        totalAccommodation += nz(aggregated.getAccommodationCost());
                    }
                }
            }

            model.addAttribute("totalRental", totalRental);
            model.addAttribute("totalSupplies", totalSupplies);
            model.addAttribute("totalParking", totalParking);
            model.addAttribute("totalCompensation", totalCompensation);
            model.addAttribute("totalService", totalService);
            model.addAttribute("totalTransport", totalTransport);
            model.addAttribute("totalAccommodation", totalAccommodation);
            model.addAttribute("totalTravelMisc", totalTravelMisc);
            model.addAttribute("grandTotal", totalRental + totalSupplies + totalParking + totalCompensation + totalService + totalTransport + totalAccommodation + totalTravelMisc);

        } else {
            List<Map<String, Object>> previewProjects = new ArrayList<>();
            for (int id : projectIds) {
                Project p = projectMapper.findById(id);
                if(p != null) {
                    Map<String, Object> pd = new HashMap<>();
                    pd.put("project", p);

                    ProjectSummaryExpense sum = summaryMapper.findByProjectId(id);
                    pd.put("summary", sum != null ? sum : new ProjectSummaryExpense());

                    List<ProjectParticipant> parts = participantMapper.findByProjectId(id);
                    long transportSum = 0, accommodationSum = 0;
                    boolean hasUnconfirmedToll = false;
                    for (ProjectParticipant part : parts) {
                        List<Expense> exList = expenseMapper.findByProjectParticipantId(part.getId());
                        Expense aggregated = Expense.aggregate(exList);
                        part.setExpense(aggregated);
                        if (aggregated != null) {
                            // Cycle 46: 画面集計も燃料代＋有料道路代を1回だけ合算する。
                            transportSum += nz(aggregated.getTransportCost()) + aggregated.getTollTotal();
                            accommodationSum += nz(aggregated.getAccommodationCost());
                            // Dex(P4) NG-3/NG-4: 集約後のtollStatusだけで判定する(hasUnconfirmedTollStatus)。
                            if (aggregated.hasUnconfirmedTollStatus()) hasUnconfirmedToll = true;
                        }
                    }
                    long travelMiscTotal = (sum != null)
                            ? nz(sum.getTravelMiscCost()) * parts.size() * nz(sum.getTravelMiscDays())
                            : 0;

                    pd.put("participants", parts);
                    pd.put("transportSum", transportSum);
                    pd.put("accommodationSum", accommodationSum);
                    pd.put("travelMiscTotal", travelMiscTotal);
                    pd.put("hasUnconfirmedToll", hasUnconfirmedToll);

                    previewProjects.add(pd);
                }
            }
            model.addAttribute("previewProjects", previewProjects);
        }

        return "export/preview";
    }

    @PostMapping("/download")
    public void download(@RequestParam("exportType") String exportType,
                         @RequestParam(value = "projectIds", required = false) List<Integer> projectIds,
                         @RequestParam(value = "year", required = false) Integer year,
                         @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                         @RequestParam(value = "month", required = false) Integer month,
                         @RequestParam(value = "targetCategory", required = false) String targetCategory,
                         @RequestParam(value = "projectName", required = false) String projectName,
                         @RequestParam(value = "printedStatus", required = false) String printedStatus,
                         HttpServletResponse response) throws Exception {

        if (projectIds == null || projectIds.isEmpty()) {
            response.sendRedirect("/export?error=no_selection");
            return;
        }

        // exportType が 2-5/2-6/all(既定・その他) のときだけ、出力streamを開く前に人数上限を検査する
        boolean isForm25 = "2-5".equals(exportType);
        boolean isForm26 = "2-6".equals(exportType);
        boolean isAllForms = !("2-2".equals(exportType) || "2-4".equals(exportType) || isForm25 || isForm26);
        boolean need25 = isForm25 || isAllForms;
        boolean need26 = isForm26 || isAllForms;
        // F-5: 様式2-4を含む出力(単票2-4・まとめて)は、出力streamを開く前に活動名の正式性を検査する
        boolean need24 = "2-4".equals(exportType) || isAllForms;

        // F-3: 操作ユーザー未設定ならExcel serviceを呼ぶ前にサーバー側で停止する
        User activeUser = userSettingService.getActiveUser();
        if (!isUsableActiveUser(activeUser)) {
            response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "user_required"));
            return;
        }

        if (need24) {
            try {
                excelExportService.preflightOfficialProjectNames(projectIds);
            } catch (ExcelExportService.NonOfficialProjectNameException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "non_official_name"));
                return;
            } catch (ExcelExportService.UnsupportedBudgetTypeFormException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "unsupported_budget_type_form"));
                return;
            }
            // Cycle 38 Stage2: 通常出力の様式2-4にも旅行雑費・駐車料の適合性検査を適用する
            // （新原本はこの2費目の書込み欄を持たないため）。
            try {
                excelExportService.preflightAnnualFormCompatibility(projectIds);
            } catch (ExcelExportService.AnnualFormCompatibilityException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "annual_form_incompatible"));
                return;
            }
            // Cycle 39 CCクルー観点B指摘: exportType=2-4単体は様式2-6を含まないためneed26=falseとなり、
            // 従来preflightCapacity(checkForm26)経由でしか行われなかった個人雑費検査が素通りしていた。
            try {
                excelExportService.preflightMiscCostSupported(projectIds);
            } catch (ExcelExportService.ExcelCapacityExceededException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, e.getCode()));
                return;
            }
            // Cycle 46判断C: 高速代混入が未確認の旧データを含む活動があれば、様式2-4生成前に安全停止する。
            try {
                excelExportService.preflightTollConfirmation(projectIds);
            } catch (ExcelExportService.UnconfirmedTollDataException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "toll_unconfirmed"));
                return;
            }
        }

        if (need25 || need26) {
            try {
                excelExportService.preflightCapacity(projectIds, need25, need26);
            } catch (ExcelExportService.ExcelCapacityExceededException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, e.getCode()));
                return;
            }
        }
        // Dex(P4) NG-9: exportType=2-6単独はneed24に含まれないため、preflightTollConfirmation/
        // preflightTollOnlyParticipantsがここまで一度も呼ばれていなかった。response.setContentType/
        // getOutputStream()より前に、ここで検査し、例外をヘッダー設定後に漏らさない。
        if (need26) {
            try {
                excelExportService.preflightTollConfirmation(projectIds);
                excelExportService.preflightTollOnlyParticipants(projectIds);
            } catch (ExcelExportService.UnconfirmedTollDataException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "toll_unconfirmed"));
                return;
            } catch (ExcelExportService.TollOnlyParticipantException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "toll_only_participant"));
                return;
            }
        }

        // Cycle 38 Stage2: exportType=2-2（単独の様式2-2集計）はneed24に含まれないため個別に検査する。
        if ("2-2".equals(exportType)) {
            try {
                excelExportService.preflightAnnualFormCompatibility(projectIds);
            } catch (ExcelExportService.AnnualFormCompatibilityException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "annual_form_incompatible"));
                return;
            }
            // Cycle 46判断C: 様式2-2(legacy単独出力)も燃料代＋有料道路代を合算するため同様に停止する。
            try {
                excelExportService.preflightTollConfirmation(projectIds);
            } catch (ExcelExportService.UnconfirmedTollDataException e) {
                response.sendRedirect(exportRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "toll_unconfirmed"));
                return;
            }
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        String filename = "export_" + exportType + ".xlsx";
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        
        if ("2-2".equals(exportType)) {
            excelExportService.exportForm22Summary(projectIds, response.getOutputStream());
        } else if ("2-4".equals(exportType)) {
            excelExportService.exportForm24(projectIds, response.getOutputStream());
        } else if ("2-5".equals(exportType)) {
            excelExportService.exportForm25(projectIds, response.getOutputStream());
        } else if ("2-6".equals(exportType)) {
            excelExportService.exportForm26(projectIds, response.getOutputStream());
        } else {
            // "all" またはその他: 2-4/2-5/2-6 まとめて出力
            excelExportService.exportAllFormsForProjects(projectIds, response.getOutputStream());
        }
    }

    // ===== Cycle 12C: 年度末決算ファイル出力の専用導線（提出情報入力→タブプレビュー→ダウンロード） =====

    @GetMapping("/year/setup")
    public String yearSetup(@RequestParam(value = "year", required = false) Integer year,
                            @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                            @RequestParam(value = "month", required = false) Integer month,
                            @RequestParam(value = "targetCategory", required = false) String targetCategory,
                            @RequestParam(value = "projectName", required = false) String projectName,
                            @RequestParam(value = "scope", required = false) String scope,
                            @RequestParam(value = "submitYear", required = false) Integer submitYear,
                            @RequestParam(value = "submitMonth", required = false) Integer submitMonth,
                            @RequestParam(value = "submitDay", required = false) Integer submitDay,
                            @RequestParam(value = "organizationNamePart1", required = false) String organizationNamePart1,
                            @RequestParam(value = "organizationNamePart2", required = false) String organizationNamePart2,
                            @RequestParam(value = "representativeTitleAndName", required = false) String representativeTitleAndName,
                            @RequestParam(value = "error", required = false) String error,
                            Model model) {
        if (year == null) year = currentFiscalYear();
        LocalDate today = LocalDate.now();
        // F-2: all_year以外(空欄含む)は常にfilteredへ正規化する。黙ってfilteredへ戻すのは
        // 「条件編集から戻る」等でscope未指定になった場合の既定復帰のみで、一度all_yearを選んだ
        // 状態はCC側では消さず、呼び出し元(year_preview.htmlの「条件を編集」リンク)がscopeを
        // 明示的に引き継ぐことでall_yearを維持する。
        String normalizedScope = "all_year".equals(scope) ? "all_year" : "filtered";

        // NG-44是正: form23_unsupportedの安全停止からの戻り時は、targetCategory・projectName・
        // 提出情報をURLへ載せず、Spring標準のflash属性（セッション側のみ、1回限り）で受け取る。
        // ここでリクエストパラメータ（通常はURLに載る他のエラーコードの場合は非null）を優先しつつ、
        // null（form23_unsupportedの場合）であればflash由来のModel値へフォールバックすることで、
        // 以降の表示・再検査ロジックを変更せずに済ませる。
        targetCategory = resolveFlashString(model, "targetCategory", targetCategory);
        projectName = resolveFlashString(model, "projectName", projectName);
        submitYear = resolveFlashInteger(model, "submitYear", submitYear);
        submitMonth = resolveFlashInteger(model, "submitMonth", submitMonth);
        submitDay = resolveFlashInteger(model, "submitDay", submitDay);
        organizationNamePart1 = resolveFlashString(model, "organizationNamePart1", organizationNamePart1);
        organizationNamePart2 = resolveFlashString(model, "organizationNamePart2", organizationNamePart2);
        representativeTitleAndName = resolveFlashString(model, "representativeTitleAndName", representativeTitleAndName);

        model.addAttribute("year", year);
        model.addAttribute("years", availableFiscalYears());
        model.addAttribute("budgetTypeId", budgetTypeId);
        model.addAttribute("month", month);
        model.addAttribute("targetCategory", targetCategory);
        model.addAttribute("projectName", projectName);
        model.addAttribute("scope", normalizedScope);
        model.addAttribute("error", error);
        // プレビュー画面の「条件を編集」から戻ってきた場合は、渡された提出情報をそのまま引き継ぐ（Finding P2対応）
        model.addAttribute("submitYear", submitYear);
        model.addAttribute("submitMonth", submitMonth);
        model.addAttribute("submitDay", submitDay);
        model.addAttribute("organizationNamePart1", organizationNamePart1);
        model.addAttribute("organizationNamePart2", organizationNamePart2);
        model.addAttribute("representativeTitleAndName", representativeTitleAndName);
        model.addAttribute("defaultSubmitYear", today.getYear() - 2018); // 令和年（2019=令和元年基準）
        model.addAttribute("defaultSubmitMonth", today.getMonthValue());
        model.addAttribute("defaultSubmitDay", today.getDayOfMonth());
        model.addAttribute("defaultOrgPart1", "宮崎県アイスホッケー");
        model.addAttribute("defaultOrgPart2", "連盟");
        model.addAttribute("defaultRepresentative", "会長　黒木 誠一郎");

        // Cycle 37 F-3: 年度末費目不適合で戻ってきた場合、活動名・補助金区分・実際の費目名を
        // URLへは載せず、同じ絞り込み条件から読み取り専用で再取得して表示する（DB更新は行わない）。
        if ("annual_form_incompatible".equals(error)) {
            boolean allYear = "all_year".equals(normalizedScope);
            List<Project> projects = allYear
                    ? projectMapper.findFiltered(year, null, null, null, null, null)
                    : projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, null);
            List<Integer> ids = projects.stream().map(Project::getId).collect(Collectors.toList());
            try {
                excelExportService.preflightAnnualFormCompatibility(ids);
            } catch (ExcelExportService.AnnualFormCompatibilityException e) {
                model.addAttribute("annualFormIncompatibilities", e.getIncompatibilities());
            }
        }

        // NG-39是正: 様式2-3の安全停止で戻ってきた場合も、同様に活動名・金額はURLへ載せず、
        // 同じ絞り込み条件から読み取り専用で再取得して対象区分・種別を表示する（DB更新は行わない）。
        if ("form23_unsupported".equals(error)) {
            boolean allYear = "all_year".equals(normalizedScope);
            List<Project> projects = allYear
                    ? projectMapper.findFiltered(year, null, null, null, null, null)
                    : projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, null);
            List<Integer> ids = projects.stream().map(Project::getId).collect(Collectors.toList());
            try {
                excelExportService.preflightForm23Compatibility(year, ids);
            } catch (ExcelExportService.Form23UnsupportedSectionException e) {
                model.addAttribute("form23Unsupported", e.getItems());
            }
        }
        return "export/year_setup";
    }

    @PostMapping("/year/preview")
    public String yearPreview(@RequestParam("year") int year,
                              @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                              @RequestParam(value = "month", required = false) Integer month,
                              @RequestParam(value = "targetCategory", required = false) String targetCategory,
                              @RequestParam(value = "projectName", required = false) String projectName,
                              @RequestParam(value = "scope", required = false, defaultValue = "filtered") String scope,
                              @RequestParam("submitYear") int submitYear,
                              @RequestParam("submitMonth") int submitMonth,
                              @RequestParam("submitDay") int submitDay,
                              @RequestParam("organizationNamePart1") String organizationNamePart1,
                              @RequestParam("organizationNamePart2") String organizationNamePart2,
                              @RequestParam("representativeTitleAndName") String representativeTitleAndName,
                              Model model,
                              org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes) throws Exception {
        // Cycle 28 Take1: "all_year"は年度以外の4条件(補助金区分・月・種別・事業名)を無視して年度内全活動を対象にする。
        // 通常の"filtered"（既定値）は従来どおり現在の絞り込み条件を維持する。印刷状態はどちらも対象外（既存どおりnull）。
        boolean allYear = "all_year".equals(scope);
        List<Project> projects = allYear
                ? projectMapper.findFiltered(year, null, null, null, null, null)
                : projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, null);
        if (projects.isEmpty()) {
            return "redirect:" + noDataRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);
        }
        List<Integer> ids = projects.stream().map(Project::getId).collect(Collectors.toList());

        // F-3: 操作ユーザー未設定ならExcel生成前にサーバー側で停止する
        User activeUser = userSettingService.getActiveUser();
        if (!isUsableActiveUser(activeUser)) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "user_required");
        }

        // F-5: 様式2-4を含むため、Excel生成より先に活動名の正式性を検査する
        try {
            excelExportService.preflightOfficialProjectNames(ids);
        } catch (ExcelExportService.NonOfficialProjectNameException e) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "non_official_name");
        } catch (ExcelExportService.UnsupportedBudgetTypeFormException e) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "unsupported_budget_type_form");
        }

        try {
            excelExportService.preflightCapacity(ids, true, true);
        } catch (ExcelExportService.ExcelCapacityExceededException e) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    e.getCode());
        }

        // Cycle 37 F-3: 年度末様式に存在しない費目があれば、Excel生成より先に安全停止する。
        // 活動名・補助金区分・実際の費目名はURLへ載せない。エラーコードだけをURLへ渡し、
        // 詳細表示はyearSetup()側で同じ条件から読み取り専用で再取得する（金額・DB変更なし）。
        try {
            excelExportService.preflightAnnualFormCompatibility(ids);
        } catch (ExcelExportService.AnnualFormCompatibilityException e) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "annual_form_incompatible");
        }

        // Cycle 46判断C: 高速代混入が未確認の旧データを含む活動があれば、プレビュー生成前に安全停止する。
        try {
            excelExportService.preflightTollConfirmation(ids);
            // Dex(P4) NG-9: 年度末プレビューも様式2-6を含むため、高速代のみの参加者がいれば同様に停止する。
            excelExportService.preflightTollOnlyParticipants(ids);
        } catch (ExcelExportService.UnconfirmedTollDataException e) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "toll_unconfirmed");
        } catch (ExcelExportService.TollOnlyParticipantException e) {
            return "redirect:" + setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "toll_only_participant");
        }

        // NG-39是正: 様式2-3（区分1の未知種別・区分3の例示行のみ）に書き込める正式な種別行がない
        // データがあれば、プレビュー生成前に早期安全停止する（重いビルドを避けるUX目的）。
        // NG-44是正: 活動名・種別名・団体名・代表者名はURLへ載せず、Spring標準のflash属性
        // （SessionFlashMapManager。サーバー側のみに保持され、1回の消費後またはタイムアウトで
        // 自動的に消える）へ保持して入力を保持する。setupRedirectUrl()は他のエラーコードでも
        // 共用される既存helperであり、form23_unsupported以外の挙動は変更しない。
        try {
            excelExportService.preflightForm23Compatibility(year, ids);
        } catch (ExcelExportService.Form23UnsupportedSectionException e) {
            putForm23FlashAttributes(redirectAttributes, targetCategory, projectName,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);
            return "redirect:" + form23UnsupportedRedirectUrl(year, budgetTypeId, month, scope);
        }

        ExcelExportService.AnnualSubmissionInfo info = buildSubmissionInfo(
                submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);

        // NG-40是正: 早期preflight通過後、実際の生成呼び出し（buildAnnualPreview内部の
        // Service最終防御）が別トランザクションでの内示・決算額の変化により例外を投げる場合もある。
        // モデルへの表示前（レスポンス未確定）のため、ここでも同じ安全なredirectへ変換する。
        ExcelExportService.AnnualPreviewData preview;
        try {
            preview = excelExportService.buildAnnualPreview(year, ids, info);
        } catch (ExcelExportService.Form23UnsupportedSectionException e) {
            putForm23FlashAttributes(redirectAttributes, targetCategory, projectName,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);
            return "redirect:" + form23UnsupportedRedirectUrl(year, budgetTypeId, month, scope);
        }

        model.addAttribute("preview", preview);
        model.addAttribute("year", year);
        model.addAttribute("budgetTypeId", budgetTypeId);
        model.addAttribute("month", month);
        model.addAttribute("targetCategory", targetCategory);
        model.addAttribute("projectName", projectName);
        model.addAttribute("scope", scope);
        model.addAttribute("submitYear", submitYear);
        model.addAttribute("submitMonth", submitMonth);
        model.addAttribute("submitDay", submitDay);
        model.addAttribute("organizationNamePart1", organizationNamePart1);
        model.addAttribute("organizationNamePart2", organizationNamePart2);
        model.addAttribute("representativeTitleAndName", representativeTitleAndName);
        model.addAttribute("projectCount", ids.size());
        // F-3: GlobalControllerAdviceに依存せず、この画面自身でもactiveUserをセットする(二重防御)
        model.addAttribute("activeUser", activeUser);
        return "export/year_preview";
    }

    @PostMapping("/year/download")
    public void yearDownload(@RequestParam("year") int year,
                             @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                             @RequestParam(value = "month", required = false) Integer month,
                             @RequestParam(value = "targetCategory", required = false) String targetCategory,
                             @RequestParam(value = "projectName", required = false) String projectName,
                             @RequestParam(value = "scope", required = false, defaultValue = "filtered") String scope,
                             @RequestParam("submitYear") int submitYear,
                             @RequestParam("submitMonth") int submitMonth,
                             @RequestParam("submitDay") int submitDay,
                             @RequestParam("organizationNamePart1") String organizationNamePart1,
                             @RequestParam("organizationNamePart2") String organizationNamePart2,
                             @RequestParam("representativeTitleAndName") String representativeTitleAndName,
                             jakarta.servlet.http.HttpServletRequest request,
                             HttpServletResponse response) throws Exception {
        boolean allYear = "all_year".equals(scope);
        List<Project> projects = allYear
                ? projectMapper.findFiltered(year, null, null, null, null, null)
                : projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, null);
        if (projects.isEmpty()) {
            response.sendRedirect(noDataRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName));
            return;
        }
        List<Integer> ids = projects.stream().map(Project::getId).collect(Collectors.toList());

        // F-3: 操作ユーザー未設定ならExcel serviceを呼ぶ前にサーバー側で停止する
        User activeUser = userSettingService.getActiveUser();
        if (!isUsableActiveUser(activeUser)) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "user_required"));
            return;
        }

        // F-5: 様式2-4を含むため、Excel生成より先に活動名の正式性を検査する
        try {
            excelExportService.preflightOfficialProjectNames(ids);
        } catch (ExcelExportService.NonOfficialProjectNameException e) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "non_official_name"));
            return;
        } catch (ExcelExportService.UnsupportedBudgetTypeFormException e) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "unsupported_budget_type_form"));
            return;
        }

        try {
            excelExportService.preflightCapacity(ids, true, true);
        } catch (ExcelExportService.ExcelCapacityExceededException e) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    e.getCode()));
            return;
        }

        // Cycle 37 F-3: 年度末様式に存在しない費目があれば、Excel生成より先に安全停止する。
        // 活動名・補助金区分・実際の費目名はURLへ載せない。エラーコードだけをURLへ渡し、
        // 詳細表示はyearSetup()側で同じ条件から読み取り専用で再取得する（金額・DB変更なし）。
        try {
            excelExportService.preflightAnnualFormCompatibility(ids);
        } catch (ExcelExportService.AnnualFormCompatibilityException e) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "annual_form_incompatible"));
            return;
        }

        // Cycle 46判断C: 高速代混入が未確認の旧データを含む活動があれば、ダウンロード生成前に安全停止する。
        try {
            excelExportService.preflightTollConfirmation(ids);
            // Dex(P4) NG-9: 年度末ダウンロードも様式2-6を含むため、高速代のみの参加者がいれば同様に停止する。
            excelExportService.preflightTollOnlyParticipants(ids);
        } catch (ExcelExportService.UnconfirmedTollDataException e) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "toll_unconfirmed"));
            return;
        } catch (ExcelExportService.TollOnlyParticipantException e) {
            response.sendRedirect(setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName,
                    "toll_only_participant"));
            return;
        }

        // NG-39是正: 様式2-3（区分1の未知種別・区分3の例示行のみ）に書き込める正式な種別行がない
        // データがあれば、ダウンロード生成前(Content-Type/header設定より前)に安全停止する。
        // NG-44是正: 活動名・種別名・団体名・代表者名はURLへ載せず、flash属性へ保持する。
        try {
            excelExportService.preflightForm23Compatibility(year, ids);
        } catch (ExcelExportService.Form23UnsupportedSectionException e) {
            putForm23FlashAttributes(request, response, targetCategory, projectName,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);
            response.sendRedirect(form23UnsupportedRedirectUrl(year, budgetTypeId, month, scope));
            return;
        }

        ExcelExportService.AnnualSubmissionInfo info = buildSubmissionInfo(
                submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);

        String fname = year + "年度_年度末決算書類.xlsx";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(fname, "UTF-8").replace("+", "%20"));
        // NG-40是正: 早期preflight通過後、実際の生成呼び出し（exportAnnualClosingBook内部の
        // Service最終防御）が別トランザクションでの内示・決算額の変化により例外を投げる場合もある。
        // ここまでヘッダは設定済みだがストリームへは未書込（レスポンス未確定）のため安全に取り消せる。
        // NG-44是正: response.reset()でxlsx用に設定済みのContent-Type/Content-Dispositionを確実に
        // 消してから（レスポンス未コミットのため可能）、同じ安全なredirectへ変換する。
        try {
            excelExportService.exportAnnualClosingBook(year, ids, info, response.getOutputStream());
        } catch (ExcelExportService.Form23UnsupportedSectionException e) {
            response.reset();
            putForm23FlashAttributes(request, response, targetCategory, projectName,
                    submitYear, submitMonth, submitDay, organizationNamePart1, organizationNamePart2, representativeTitleAndName);
            response.sendRedirect(form23UnsupportedRedirectUrl(year, budgetTypeId, month, scope));
        }
    }

    /** NG-44是正: リクエストパラメータがnull（URLに載っていない）な場合のみ、flash由来のModel値を使う。 */
    private String resolveFlashString(Model model, String key, String requestValue) {
        if (requestValue != null) return requestValue;
        Object v = model.asMap().get(key);
        return (v instanceof String) ? (String) v : null;
    }

    /** NG-44是正: resolveFlashString()のInteger版。 */
    private Integer resolveFlashInteger(Model model, String key, Integer requestValue) {
        if (requestValue != null) return requestValue;
        Object v = model.asMap().get(key);
        return (v instanceof Integer) ? (Integer) v : null;
    }

    /**
     * NG-44是正: form23_unsupported専用の最小リダイレクトURL。既存のsetupRedirectUrl()は他の多数の
     * エラーコードと共用されているため変更せず、この機能だけ専用のURLビルダーを新設する。
     * year/budgetTypeId/month/scopeは絞り込み条件の再現に必要な非業務値のため維持し、
     * targetCategory・projectName・団体名・代表者名はURLへ一切含めない（flash属性側で保持する）。
     */
    private String form23UnsupportedRedirectUrl(int year, Integer budgetTypeId, Integer month, String scope) {
        return org.springframework.web.util.UriComponentsBuilder.fromPath("/export/year/setup")
                .queryParam("year", year)
                .queryParamIfPresent("budgetTypeId", java.util.Optional.ofNullable(budgetTypeId))
                .queryParamIfPresent("month", java.util.Optional.ofNullable(month))
                .queryParamIfPresent("scope", java.util.Optional.ofNullable(scope))
                .queryParam("error", "form23_unsupported")
                .encode(java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toUriString();
    }

    /**
     * NG-44是正: Spring標準のRedirectAttributes経由（"redirect:"を返すハンドラ用）でflash属性へ保持する。
     * Spring既定のSessionFlashMapManagerはサーバー側（セッション）のみに保持し、次の1回の取得後または
     * 既定のタイムアウト（約180秒）で自動的に消える。URL・ログには一切出ない。
     */
    private void putForm23FlashAttributes(org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes,
            String targetCategory, String projectName, int submitYear, int submitMonth, int submitDay,
            String organizationNamePart1, String organizationNamePart2, String representativeTitleAndName) {
        redirectAttributes.addFlashAttribute("targetCategory", targetCategory);
        redirectAttributes.addFlashAttribute("projectName", projectName);
        redirectAttributes.addFlashAttribute("submitYear", submitYear);
        redirectAttributes.addFlashAttribute("submitMonth", submitMonth);
        redirectAttributes.addFlashAttribute("submitDay", submitDay);
        redirectAttributes.addFlashAttribute("organizationNamePart1", organizationNamePart1);
        redirectAttributes.addFlashAttribute("organizationNamePart2", organizationNamePart2);
        redirectAttributes.addFlashAttribute("representativeTitleAndName", representativeTitleAndName);
    }

    /**
     * NG-44是正: response.sendRedirect()を直接呼ぶvoidハンドラ用（"redirect:"の戻り値を使わないため
     * RedirectAttributesが自動適用されない）。DispatcherServletはハンドラ完了後に必ず
     * RequestContextUtils.getOutputFlashMap()の内容をFlashMapManagerへ保存するため、ここで直接
     * FlashMapへ値を積めば同じSessionFlashMapManager機構に乗る。
     */
    private void putForm23FlashAttributes(jakarta.servlet.http.HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            String targetCategory, String projectName, int submitYear, int submitMonth, int submitDay,
            String organizationNamePart1, String organizationNamePart2, String representativeTitleAndName) {
        org.springframework.web.servlet.FlashMap flashMap =
                org.springframework.web.servlet.support.RequestContextUtils.getOutputFlashMap(request);
        flashMap.setTargetRequestPath("/export/year/setup");
        flashMap.put("targetCategory", targetCategory);
        flashMap.put("projectName", projectName);
        flashMap.put("submitYear", submitYear);
        flashMap.put("submitMonth", submitMonth);
        flashMap.put("submitDay", submitDay);
        flashMap.put("organizationNamePart1", organizationNamePart1);
        flashMap.put("organizationNamePart2", organizationNamePart2);
        flashMap.put("representativeTitleAndName", representativeTitleAndName);
        // NG-44是正: response.sendRedirect()を直接呼ぶ経路ではSpring標準のRedirectView描画を
        // 経由しないため、DispatcherServletはFlashMapを自動保存しない。ここで明示的に
        // FlashMapManagerへ保存することで、通常の"redirect:"戻り値と同じSessionFlashMapManager
        // 機構（セッションCookie発行含む）に乗せる。
        org.springframework.web.servlet.FlashMapManager flashMapManager =
                org.springframework.web.servlet.support.RequestContextUtils.getFlashMapManager(request);
        if (flashMapManager != null) {
            flashMapManager.saveOutputFlashMap(flashMap, request, response);
        }
    }

    /**
     * 対象事業0件時のリダイレクト先URL。年度以外の絞り込み条件・提出情報もすべて引き継ぐ
     * （Finding P1/P2対応：条件が意図せず失われないようにする）。
     */
    private String noDataRedirectUrl(int year, Integer budgetTypeId, Integer month, String targetCategory, String projectName,
            String scope, int submitYear, int submitMonth, int submitDay,
            String organizationNamePart1, String organizationNamePart2, String representativeTitleAndName) {
        return setupRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, scope,
                submitYear, submitMonth, submitDay,
                organizationNamePart1, organizationNamePart2, representativeTitleAndName, "no_data");
    }

    /**
     * Cycle 32: 様式2-5/2-6の人数上限超過時など、対象事業0件時と同じ入力済み条件保持で
     * /export/year/setup へ戻すための汎用版。errorCodeだけを差し替える。
     * Cycle 36 F-2: scopeも他条件と同じく必ず引き継ぎ、all_yearが黙ってfilteredへ戻らないようにする。
     */
    private String setupRedirectUrl(int year, Integer budgetTypeId, Integer month, String targetCategory, String projectName,
            String scope, int submitYear, int submitMonth, int submitDay,
            String organizationNamePart1, String organizationNamePart2, String representativeTitleAndName,
            String errorCode) {
        return org.springframework.web.util.UriComponentsBuilder.fromPath("/export/year/setup")
                .queryParam("year", year)
                .queryParamIfPresent("budgetTypeId", java.util.Optional.ofNullable(budgetTypeId))
                .queryParamIfPresent("month", java.util.Optional.ofNullable(month))
                .queryParamIfPresent("targetCategory", java.util.Optional.ofNullable(targetCategory))
                .queryParamIfPresent("projectName", java.util.Optional.ofNullable(projectName))
                .queryParamIfPresent("scope", java.util.Optional.ofNullable(scope))
                .queryParam("submitYear", submitYear)
                .queryParam("submitMonth", submitMonth)
                .queryParam("submitDay", submitDay)
                .queryParam("organizationNamePart1", organizationNamePart1)
                .queryParam("organizationNamePart2", organizationNamePart2)
                .queryParam("representativeTitleAndName", representativeTitleAndName)
                .queryParam("error", errorCode)
                .encode(java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toUriString();
    }

    /** F-3: activeUserがnull、氏名が空白のみ、または電話番号が空白のみの場合は出力不可とする */
    private boolean isUsableActiveUser(User activeUser) {
        if (activeUser == null) return false;
        if (activeUser.getName() == null || activeUser.getName().isBlank()) return false;
        if (activeUser.getPhoneNumber() == null || activeUser.getPhoneNumber().isBlank()) return false;
        return true;
    }

    private ExcelExportService.AnnualSubmissionInfo buildSubmissionInfo(int submitYear, int submitMonth, int submitDay,
            String organizationNamePart1, String organizationNamePart2, String representativeTitleAndName) {
        ExcelExportService.AnnualSubmissionInfo info = new ExcelExportService.AnnualSubmissionInfo();
        info.setSubmitYear(submitYear);
        info.setSubmitMonth(submitMonth);
        info.setSubmitDay(submitDay);
        info.setOrganizationNamePart1(organizationNamePart1);
        info.setOrganizationNamePart2(organizationNamePart2);
        info.setRepresentativeTitleAndName(representativeTitleAndName);
        return info;
    }

    private long nz(Integer v) { return v == null ? 0 : v; }

    private int currentFiscalYear() {
        LocalDate now = LocalDate.now();
        return now.getMonthValue() >= 4 ? now.getYear() : now.getYear() - 1;
    }

    private List<Integer> availableFiscalYears() {
        Set<Integer> years = new TreeSet<>(Collections.reverseOrder());
        for (Project p : projectMapper.findAll()) {
            if (p.getEventDate() != null) {
                int y = p.getEventDate().getMonthValue() >= 4 ? p.getEventDate().getYear() : p.getEventDate().getYear() - 1;
                years.add(y);
            }
        }
        years.add(currentFiscalYear());
        return new ArrayList<>(years);
    }

    @GetMapping("/test-cells")
    @ResponseBody
    public String testCells() throws Exception {
        org.springframework.core.io.ClassPathResource resource = new org.springframework.core.io.ClassPathResource("書類.xlsx");
        try (java.io.InputStream is = resource.getInputStream();
             org.apache.poi.ss.usermodel.Workbook workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(is)) {
            StringBuilder sb = new StringBuilder();
            sb.append("--- Sheets ---\n");
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                sb.append(i).append(": ").append(workbook.getSheetName(i)).append("\n");
            }
            
            org.apache.poi.ss.usermodel.Sheet sheet = workbook.getSheet("様式２－６①事業別領収書１（選手強化）");
            if (sheet != null) {
                sb.append("\n--- Title row for 2-6 (1) ---\n");
                for (int c = 0; c < 20; c++) {
                    org.apache.poi.ss.usermodel.Cell cell = sheet.getRow(1) != null ? sheet.getRow(1).getCell(c) : null;
                    if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                        sb.append("R1C").append(c).append("=").append(cell.getStringCellValue()).append("\n");
                    }
                    cell = sheet.getRow(2) != null ? sheet.getRow(2).getCell(c) : null;
                    if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                        sb.append("R2C").append(c).append("=").append(cell.getStringCellValue()).append("\n");
                    }
                }
            }
            return sb.toString();
        }
    }
}
