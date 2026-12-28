package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.model.*;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.ProjectService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/activity")
public class ActivityController {

    @Autowired private ProjectMapper projectMapper;
    @Autowired private BudgetTypeMapper budgetTypeMapper;
    @Autowired private MemberMapper memberMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private ProjectSummaryExpenseMapper summaryMapper;
    @Autowired private ProjectService projectService;
    @Autowired private ExcelExportService excelExportService;
    @Autowired private com.miyazaki.icehockey.budgetsystem.mapper.RouteMasterMapper routeMasterMapper;
    @Autowired private UserSettingService userSettingService;

    // ===== 一覧画面 =====
    @GetMapping
    public String list(@RequestParam(value = "year", required = false) Integer year,
                       @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                       @RequestParam(value = "month", required = false) Integer month,
                       @RequestParam(value = "targetCategory", required = false) String targetCategory,
                       @RequestParam(value = "projectName", required = false) String projectName,
                       @RequestParam(value = "printedStatus", required = false) String printedStatus,
                       @RequestParam(value = "error", required = false) String error,
                       Model model) {
        // 年度未指定なら現在の会計年度
        if (year == null) year = currentFiscalYear();
        // NG-44是正: 様式2-3安全停止(form23_unsupported)からの戻り時はtargetCategory・projectNameを
        // URLへ載せず、flash属性（セッション側のみ、1回限り）で受け取る。他のエラーコードでは
        // 通常どおりURLのリクエストパラメータが非nullのため、ここでは何も変わらない。
        targetCategory = resolveFlashString(model, "targetCategory", targetCategory);
        projectName = resolveFlashString(model, "projectName", projectName);
        // printedStatus未指定（初回アクセス）は「すべて」を既定表示にする（Cycle 19）。ユーザーが明示的に選んだ値はそのまま維持する
        boolean printedStatusDefaulted = (printedStatus == null || printedStatus.isBlank());
        String effectivePrintedStatus = printedStatusDefaulted ? "all" : printedStatus;

        List<Project> projects = projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, effectivePrintedStatus);

        List<ActivityRow> rows = new ArrayList<>();
        int totalCount = 0, totalParticipants = 0;
        long grandTotal = 0;
        for (Project p : projects) {
            List<ProjectParticipant> parts = participantMapper.findByProjectId(p.getId());
            long expenseTotal = 0;
            boolean hasUnconfirmedToll = false;
            for (ProjectParticipant part : parts) {
                List<Expense> exList = expenseMapper.findByProjectParticipantId(part.getId());
                Expense aggregated = Expense.aggregate(exList);
                if (aggregated != null) {
                    // 決算書計上額（様式2-2系）には個人雑費miscellaneousCostを含めない。
                    // Cycle 46: 画面集計も燃料代＋有料道路代を1回だけ合算する。
                    expenseTotal += nz(aggregated.getTransportCost()) + aggregated.getTollTotal() + nz(aggregated.getAccommodationCost());
                    // Dex(P4) NG-3/NG-4: 集約後のtollStatusだけで判定する(hasUnconfirmedTollStatus)。
                    if (aggregated.hasUnconfirmedTollStatus()) hasUnconfirmedToll = true;
                }
            }
            ProjectSummaryExpense sum = summaryMapper.findByProjectId(p.getId());
            if (sum != null) {
                expenseTotal += nz(sum.getRentalCost()) + nz(sum.getSuppliesCost()) + nz(sum.getParkingCost())
                        + nz(sum.getCompensationCost()) + nz(sum.getServiceCost());
                expenseTotal += nz(sum.getTravelMiscCost()) * parts.size() * nz(sum.getTravelMiscDays());
            }
            ActivityRow row = new ActivityRow();
            row.setProject(p);
            row.setBudgetLabel(budgetLabel(p.getBudgetTypeId()));
            row.setBudgetColor(budgetColor(p.getBudgetTypeId()));
            row.setParticipantCount(parts.size());
            row.setExpenseTotal(expenseTotal);
            row.setHasUnconfirmedToll(hasUnconfirmedToll);
            rows.add(row);

            totalCount++;
            totalParticipants += parts.size();
            grandTotal += expenseTotal;
        }

        model.addAttribute("rows", rows);
        model.addAttribute("budgetTypes", budgetTypeMapper.findAll());
        model.addAttribute("years", availableFiscalYears());
        model.addAttribute("selectedYear", year);
        model.addAttribute("selectedBudgetTypeId", budgetTypeId);
        model.addAttribute("selectedMonth", month);
        model.addAttribute("selectedTargetCategory", targetCategory);
        model.addAttribute("selectedProjectName", projectName);
        model.addAttribute("selectedPrintedStatus", effectivePrintedStatus);
        model.addAttribute("totalCount", totalCount);
        model.addAttribute("totalParticipants", totalParticipants);
        model.addAttribute("grandTotal", grandTotal);
        model.addAttribute("error", error);
        return "activity/list";
    }

    // ===== 新規入力フォーム =====
    @GetMapping("/new")
    public String newForm(@RequestParam(value = "error", required = false) String error, Model model) {
        ActivityForm form = new ActivityForm();
        Project p = new Project();
        p.setLocationAccommodation("宿泊なし");
        // Cycle 39: 新規活動の既定は選手強化費(id=1)。ふるさと(id=3)は画面で明示選択する。
        p.setBudgetTypeId(1);
        form.setProject(p);
        prepareFormModel(model, form, null);
        addNewFormErrorMessage(model, error);
        return "activity/form";
    }

    // ===== 編集フォーム =====
    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable("id") int id,
                           @RequestParam(value = "duplicated", required = false) String duplicated,
                           @RequestParam(value = "error", required = false) String error,
                           Model model) {
        Project project = projectMapper.findById(id);
        if (project == null) return "redirect:/activity";

        // 1参加者に複数Expenseがある活動は、編集画面が1件目だけを表示し残りを静かに握りつぶすため、
        // 編集画面自体を開かせない（Cycle 21: 保存時の事故だけでなく閲覧時点で止める）
        if (projectService.hasMultipleExpenses(id)) {
            return "redirect:/activity?error=multi_expense_guard";
        }

        ActivityForm form = new ActivityForm();
        form.setProject(project);

        ProjectSummaryExpense summary = summaryMapper.findByProjectId(id);
        if (summary == null) {
            summary = new ProjectSummaryExpense();
            summary.setProjectId(id);
        }
        form.setSummary(summary);

        List<ProjectParticipant> participants = participantMapper.findByProjectId(id);
        form.setParticipants(participants);
        // Dex(P4) NG-18是正: baselineParticipantIdsは、このGETで画面に表示する「フォームを開いた
        // 時点のDB参加者ID一覧」をControllerが一度だけ確定して持たせる。以前はform.html側で
        // `activityForm.participants.![id]`から都度再計算しており、保存失敗時にactivityForm
        // （POSTされた内容そのまま）を使って同じ画面を再表示するreRenderFormWithError経由では、
        // JSで行削除した「後」の参加者一覧から誤って新しいbaselineを再計算してしまい、実際のDB状態
        // （ロールバック済みで削除前のまま）とズレた基準値を次の保存へ送ってしまっていた
        // （本来は無実の保存が誤って「他操作による競合」で拒否され得た）。GETで取得した本物のDB状態
        // をここで確定させ、以降はform.html側で`activityForm.baselineParticipantIds`をそのまま
        // echoするだけにすることで、再表示のたびに再計算しない。
        form.setBaselineParticipantIds(
                participants.stream().map(pp -> String.valueOf(pp.getId()))
                        .collect(Collectors.joining(",")));
        for (ProjectParticipant p : participants) {
            List<Expense> ex = expenseMapper.findByProjectParticipantId(p.getId());
            form.getExpenses().add(ex.isEmpty() ? new Expense() : ex.get(0));
        }

        prepareFormModel(model, form, id);
        model.addAttribute("duplicated", duplicated != null);
        addNewFormErrorMessage(model, error);
        return "activity/form";
    }

    /**
     * Dex(P4) NG-2: StaleParticipantDataExceptionでredirectされた場合、入力は保持せず
     * DBから取り直した最新状態の画面に、保存できなかった理由だけを表示する。
     */
    private void addNewFormErrorMessage(Model model, String error) {
        if ("stale_participant_data".equals(error)) {
            model.addAttribute("saveErrorMessage",
                    "この活動の参加者情報が他の操作で変更されたため保存できませんでした。入力内容は保存されていません。最新の内容を確認のうえ、入力し直してください。");
        }
    }

    // ===== 保存（新規・編集 共通） =====
    @PostMapping("/save")
    public String save(@ModelAttribute("activityForm") ActivityForm form, Model model) {
        Project project = form.getProject();
        // Dex(P4) NG-5: バリデーション失敗時に/activity一覧へredirectすると入力内容が失われるため、
        // 失敗時はこのフォーム自身(form.getProject().getId())を基準に同じ画面を入力保持のまま再表示する。
        Integer editIdForReRender = project.getId();

        // Cycle 40: 新規活動は区分1(選手強化費)のみ登録可能とする（UI物理ロック。トップチーム・ふるさとは
        // 今後の新規入力を行わない方針）。画面の選択肢も区分1だけに絞っているが、HTMLのrequiredは
        // 操作の補助にすぎずサーバーの安全策にはならない。budgetTypeIdを送らない改ざんPOSTでnull
        // （未設定）や区分2/3の新規活動が保存されないよう、「1のみ許可」の形で検査する。
        if (project.getId() == null) {
            Integer bt = project.getBudgetTypeId();
            if (bt == null || bt != 1) {
                return reRenderFormWithError(model, form, editIdForReRender, "選手強化費（区分1）以外の新規活動は登録できません。");
            }
            // 区分別の正式事業名のみを許可する（HTMLだけで制限しない）。
            java.util.Set<String> allowedNames = ExcelExportService.officialProjectNamesForType(bt);
            if (allowedNames == null || project.getName() == null || !allowedNames.contains(project.getName())) {
                return reRenderFormWithError(model, form, editIdForReRender, "事業名が正式名称と一致しません。選択肢から選び直してください。");
            }
        } else {
            // Cycle 40: 既存活動の補助金区分は編集画面から変更できない（表示は維持したまま保護する）。
            // 画面側でID2/3はdisabled select+hiddenで元の値を送り、ID1は従来どおり選択可能な
            // selectのまま残すが、ブラウザ操作・改ざんPOSTのいずれで区分が書き換えられても、
            // DB上の既存区分とPOST値が一致しない限りProjectServiceを呼ばず安全停止する。
            Project existing = projectMapper.findById(project.getId());
            if (existing == null || !java.util.Objects.equals(existing.getBudgetTypeId(), project.getBudgetTypeId())) {
                return reRenderFormWithError(model, form, editIdForReRender, "補助金区分は編集画面から変更できません。画面を再読み込みしてください。");
            }
        }

        // projects本体のinsert/updateと、複数Expenseガード・参加者/Expense再作成のすべてを
        // ProjectService.saveProject()内の単一トランザクションで行う。Controller側で
        // projectMapper.insert/updateを先に（別トランザクションで）呼ばない
        // （Cycle 21 P4差戻し P1-1対応: 後段の失敗でprojects本体だけが部分保存される事故を防ぐ）
        try {
            // Dex(P4) NG-14是正: 画面を開いた時点の参加者ID一覧(baselineParticipantIds)と、
            // この保存で明示的に削除した参加者ID一覧(deletedParticipantIds)の両方を渡し、
            // サーバー側で「明示削除」と「送信の不正な欠落」を区別できるようにする。
            projectService.saveProject(project, form.getSummary(), form.getParticipants(), form.getExpenses(), form.getTransportRate(), form.getBaselineParticipantIds(), form.getDeletedParticipantIds(), form.getDeletedTollIds());
        } catch (com.miyazaki.icehockey.budgetsystem.service.MultiExpenseGuardException e) {
            return reRenderFormWithError(model, form, editIdForReRender, "この活動は1参加者に複数の経費行が存在するため、この画面からは保存できません。管理者へ連絡してください。");
        } catch (com.miyazaki.icehockey.budgetsystem.service.InvalidTransportRateException e) {
            // Cycle 38: ガソリン単価が範囲外・未入力。@Transactionalによりprojects本体を含めて
            // すべてロールバック済み。既存の活動・費用・既定値はいずれも変わらない。
            return reRenderFormWithError(model, form, editIdForReRender, "交通費単価(円/km)が未入力か範囲外です。1〜999の範囲で入力してください。");
        } catch (com.miyazaki.icehockey.budgetsystem.service.TollValidationException e) {
            // Cycle 46: 有料道路代の検証失敗、または未確認の旧データへ明示確認なしで追加しようとした場合。
            // @Transactionalによりprojects本体を含めてすべてロールバック済み。
            return reRenderFormWithError(model, form, editIdForReRender, e.getMessage());
        } catch (com.miyazaki.icehockey.budgetsystem.service.ConcurrentEditConflictException e) {
            // Dex(P2) cycle_46_concurrency_contract / P4 Take5 NG-23是正: ConcurrentEditConflictExceptionは
            // StaleParticipantDataExceptionのサブクラスだが、意味が異なる（活動本体のedit_version競合、
            // 参加者IDの改ざん・欠落ではない）。契約は「わかりやすい日本語で競合・再読込方法を案内し、
            // 編集中の内容は比較・再入力できる形で保持する（古い値を無条件再送しない）」ことを求めており、
            // 下のStaleParticipantDataException向けの「入力破棄して最新DBへ強制リダイレクト」は、
            // 今回入力した内容を利用者が見比べられないまま消してしまい契約の要件を満たさない。
            // このcatchはサブクラスのため、より広いStaleParticipantDataExceptionのcatchより先に置く。
            return reRenderFormWithError(model, form, editIdForReRender, e.getMessage());
        } catch (com.miyazaki.icehockey.budgetsystem.service.StaleParticipantDataException e) {
            // Dex(P4) NG-2: 送信された参加者/経費の行IDが現在のDB状態と整合しない（競合・古い画面・改ざん）。
            // @Transactionalによりprojects本体を含めてすべてロールバック済み。入力内容は保持せず、
            // 現在のDBの最新状態を安全に取得し直させる（この画面の入力をそのまま再送すると同じ理由で
            // 再び拒否されるため、入力保持ではなく最新データの再取得を促す）。
            return "redirect:" + (editIdForReRender != null
                    ? "/activity/" + editIdForReRender + "/edit?error=stale_participant_data"
                    : "/activity/new?error=stale_participant_data");
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // expenses.project_participant_id の一意制約違反等。@Transactionalによりここまでの変更は
            // projects本体を含めてすべてロールバック済み。成功扱い・部分保存・自動リトライはしない
            return reRenderFormWithError(model, form, editIdForReRender, "保存時にデータ整合性エラーが発生しました。画面を再読み込みしてから保存し直してください。");
        }

        // 距離データの自動学習（UPSERT）
        if (form.getExpenses() != null) {
            for (Expense e : form.getExpenses()) {
                if (e != null && e.getTransportRoute() != null && e.getTransportDistanceKm() != null && e.getTransportDistanceKm() > 0) {
                    String[] parts = e.getTransportRoute().split("～|〜");
                    if (parts.length >= 2) {
                        RouteMaster rm = new RouteMaster();
                        rm.setDeparture(parts[0].trim());
                        rm.setDestination(parts[parts.length - 1].trim());
                        rm.setDistanceKm(e.getTransportDistanceKm());
                        routeMasterMapper.upsert(rm);
                    }
                }
            }
        }

        return "redirect:/activity?year=" + (project.getFiscalYear() != null ? project.getFiscalYear() : currentFiscalYear());
    }

    // ===== 削除 =====
    // Dex(P4) Take6 NG-27是正: 利用者が確認を表示した時点のedit_versionを送らせ、版照合つきで
    // 削除する（版が欠落・不一致なら競合として安全停止し、更新後のデータを消さない）。
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable("id") int id,
                          @RequestParam(value = "editVersion", required = false) Integer editVersion) {
        try {
            projectService.deleteProjectWithVersionCheck(id, editVersion);
        } catch (com.miyazaki.icehockey.budgetsystem.service.ConcurrentEditConflictException e) {
            return "redirect:/activity?error=delete_conflict";
        }
        return "redirect:/activity";
    }

    // ===== 一覧：印刷ステータス1件トグル（Cycle 24, AJAX） =====
    // 既存の一括更新(bulkStatus)と同じ ProjectService#updatePrintedStatusAtomic を1件IDで再利用する。
    // projectMapper.updatePrinted を直呼びせず、ID存在確認・更新件数確認・@Transactionalロールバックを
    // 必ず経由させることで、一覧と一括更新画面の更新経路を分岐させない。
    @PostMapping("/print-status")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> togglePrintStatus(@RequestParam("projectId") int projectId,
                                                                  @RequestParam("isPrinted") boolean isPrinted,
                                                                  @RequestParam(value = "editVersion", required = false) Integer editVersion) {
        if (projectId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "invalid_project_id"));
        }
        // Dex(P4) Take9 NG-35是正: この1件AJAXトグルは画面を再読込せず同じ行の表示を保ち続けるため、
        // クライアントが保持しているeditVersionと一致する場合のみ更新する（版照合なしの
        // updatePrintedStatusAtomicは、画面Aが別画面Bの先行更新を見ずにトグルした場合でも
        // 無条件に版を進め、Aがその新しい版を「自分が確認した内容」として削除等に使えてしまうため
        // ここでは使わない）。
        int newEditVersion;
        try {
            newEditVersion = projectService.updatePrintedStatusWithVersionCheck(projectId, isPrinted, editVersion);
        } catch (com.miyazaki.icehockey.budgetsystem.service.ConcurrentEditConflictException e) {
            // 競合時はバッジ・削除版を一切更新しない。画面側は表示を変更せず再読込を案内する。
            return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT)
                    .body(Map.of("error", "print_status_conflict"));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "update_failed"));
        }
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("projectId", projectId);
        body.put("isPrinted", isPrinted);
        body.put("editVersion", newEditVersion);
        return ResponseEntity.ok(body);
    }

    // ===== 一括：印刷ステータス変更 =====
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
            return "redirect:" + activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "no_selection");
        }
        try {
            // Service層の@Transactionalメソッドへ移し、1件でも不正なIDが混ざれば全件ロールバックする
            // （Cycle 21: /export/bulk/status と同じ安全策を互換用エンドポイントにも適用）
            projectService.updatePrintedStatusAtomic(projectIds, isPrinted);
        } catch (RuntimeException e) {
            return "redirect:" + activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "invalid_selection");
        }
        return "redirect:" + activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, null);
    }

    // ===== 一括：削除 =====
    // Dex(P4) Take6 NG-27是正: projectIdsと同じ並び順のeditVersionsを受け取り、版照合つきで
    // 一括削除する。1件でも版不一致・対象不在があれば他行も含めて全件ロールバックする
    // （版照合なしの直接projectMapper.delete連打は不採用）。
    @PostMapping("/bulk/delete")
    public String bulkDelete(@RequestParam(value = "projectIds", required = false) List<Integer> projectIds,
                             @RequestParam(value = "editVersions", required = false) List<Integer> editVersions,
                             @RequestParam(value = "year", required = false) Integer year,
                             @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                             @RequestParam(value = "month", required = false) Integer month,
                             @RequestParam(value = "targetCategory", required = false) String targetCategory,
                             @RequestParam(value = "projectName", required = false) String projectName,
                             @RequestParam(value = "printedStatus", required = false) String printedStatus) {
        if (projectIds == null || projectIds.isEmpty()) {
            return "redirect:" + activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "no_selection");
        }
        // Dex(P4) Take7 NG-32是正: Map<Integer,Integer>へ変換すると、同じprojectIdが複数回届いた
        // 場合に後勝ちで上書きされ重複を検出できなくなるため、変換せず生のリストのままService層へ
        // 渡して検証させる（1件でもnull・重複ID・件数不一致があれば他行も含めて一切削除しない）。
        try {
            projectService.bulkDeleteProjectsWithVersionCheck(projectIds, editVersions);
        } catch (com.miyazaki.icehockey.budgetsystem.service.ConcurrentEditConflictException e) {
            return "redirect:" + activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, "delete_conflict");
        }
        return "redirect:" + activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, printedStatus, null);
    }

    // ===== 複製（入力ひな形目的。金額項目はコピーしない） =====
    @PostMapping("/{id}/duplicate")
    public String duplicate(@PathVariable("id") int id) {
        // Dex(P4) Take5 NG-23是正: 存在確認・複数Expenseチェック・複製の読み取り/書き込みをすべて
        // ProjectService.duplicateProject()内の単一トランザクション（1つのDBスナップショット）で
        // 行う。Controller側で別トランザクションの事前読み取りを行わない。
        try {
            int newId = projectService.duplicateProject(id);
            return "redirect:/activity/" + newId + "/edit?duplicated=1";
        } catch (com.miyazaki.icehockey.budgetsystem.service.MultiExpenseGuardException e) {
            return "redirect:/activity?error=duplicate_multi_expense";
        } catch (IllegalArgumentException e) {
            return "redirect:/activity";
        }
    }

    // ===== 単一活動のExcel出力 =====
    // form=all(既定): 2-4/2-5/2-6 をまとめて1ブック / form=2-4|2-5|2-6: 様式単体
    @GetMapping("/{id}/export")
    public void exportOne(@PathVariable("id") int id,
                          @RequestParam(value = "form", defaultValue = "all") String form,
                          HttpServletResponse response) throws Exception {
        List<Integer> ids = Collections.singletonList(id);

        // Cycle 36 Take2 NG-1: legacy直URLでも、Content-Type/header設定・Excel service呼出しより前に
        // 操作ユーザーの有効性を確認する（通常出力画面(/export)と同じ基準）。
        if (!isUsableActiveUser(userSettingService.getActiveUser())) {
            response.sendRedirect("/activity?error=user_required");
            return;
        }

        boolean need25 = "2-5".equals(form) || "all".equals(form);
        boolean need26 = "2-6".equals(form) || "all".equals(form);
        // Cycle 36 Take3 NG-3: 様式2-4を含む出力(form=2-4/all、および未知formはallと同じ扱い)は、
        // Excel生成前に活動名の正式性を検査する。2-5/2-6単独では止めない。
        boolean need24 = !("2-5".equals(form) || "2-6".equals(form));
        if (need24) {
            try {
                excelExportService.preflightOfficialProjectNames(ids);
            } catch (ExcelExportService.NonOfficialProjectNameException e) {
                response.sendRedirect("/activity?error=non_official_name");
                return;
            } catch (ExcelExportService.UnsupportedBudgetTypeFormException e) {
                response.sendRedirect("/activity?error=unsupported_budget_type_form");
                return;
            }
            // Cycle 38 Stage2: 通常出力の様式2-4にも旅行雑費・駐車料の適合性検査を適用する
            // （新原本はこの2費目の書込み欄を持たないため）。
            try {
                excelExportService.preflightAnnualFormCompatibility(ids);
            } catch (ExcelExportService.AnnualFormCompatibilityException e) {
                response.sendRedirect("/activity?error=annual_form_incompatible");
                return;
            }
            // Cycle 46判断C: 高速代混入が未確認の旧データを含む活動があれば、様式2-4生成前に安全停止する。
            try {
                excelExportService.preflightTollConfirmation(ids);
            } catch (ExcelExportService.UnconfirmedTollDataException e) {
                response.sendRedirect("/activity?error=toll_unconfirmed");
                return;
            }
            // Cycle 39 CCクルー観点B指摘: form=2-4単体は様式2-6を含まないためneed26=falseとなり、
            // 従来preflightCapacity(checkForm26)経由でしか行われなかった個人雑費検査が素通りしていた。
            try {
                excelExportService.preflightMiscCostSupported(ids);
            } catch (ExcelExportService.ExcelCapacityExceededException e) {
                response.sendRedirect("/activity?error=" + e.getCode());
                return;
            }
        }
        if (need25 || need26) {
            try {
                excelExportService.preflightCapacity(ids, need25, need26);
            } catch (ExcelExportService.ExcelCapacityExceededException e) {
                response.sendRedirect("/activity?error=" + e.getCode());
                return;
            }
        }
        // Dex(P4) NG-9: form=2-5/2-6単独は上のneed24ブロックを通らないため、preflightTollConfirmation/
        // preflightTollOnlyParticipantsがここまで一度も呼ばれていなかった。response.setContentType/
        // getOutputStream()より前に、2-6を含む場合はここで検査し、例外をヘッダー設定後に漏らさない。
        if (need26) {
            try {
                excelExportService.preflightTollConfirmation(ids);
                excelExportService.preflightTollOnlyParticipants(ids);
            } catch (ExcelExportService.UnconfirmedTollDataException e) {
                response.sendRedirect("/activity?error=toll_unconfirmed");
                return;
            } catch (ExcelExportService.TollOnlyParticipantException e) {
                response.sendRedirect("/activity?error=toll_only_participant");
                return;
            }
        }

        String fname = "activity_" + id + "_" + form + ".xlsx";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + fname + "\"");

        java.io.OutputStream out = response.getOutputStream();
        switch (form) {
            case "2-4": excelExportService.exportForm24(ids, out); break;
            case "2-5": excelExportService.exportForm25(ids, out); break;
            case "2-6": excelExportService.exportForm26(ids, out); break;
            default:    excelExportService.exportAllFormsForProjects(ids, out); break;
        }
    }

    // ===== 年度まとめExcel出力（様式2-2決算書＋全活動の2-4/2-5/2-6） =====
    @GetMapping("/export/year")
    public void exportYear(@RequestParam(value = "year", required = false) Integer year,
                           @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                           @RequestParam(value = "month", required = false) Integer month,
                           @RequestParam(value = "targetCategory", required = false) String targetCategory,
                           @RequestParam(value = "projectName", required = false) String projectName,
                           HttpServletResponse response) throws Exception {
        if (year == null) year = currentFiscalYear();

        // Cycle 36 Take2 NG-1: legacy直URLでも、Content-Type/header設定・Excel service呼出しより前に
        // 操作ユーザーの有効性を確認する。
        if (!isUsableActiveUser(userSettingService.getActiveUser())) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "user_required"));
            return;
        }

        List<Project> projects = projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, null);
        List<Integer> ids = projects.stream().map(Project::getId).collect(Collectors.toList());

        // Cycle 36 Take3 NG-3: 年度まとめは常に様式2-4を含むため、Excel生成前に活動名の正式性を検査する。
        try {
            excelExportService.preflightOfficialProjectNames(ids);
        } catch (ExcelExportService.NonOfficialProjectNameException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "non_official_name"));
            return;
        } catch (ExcelExportService.UnsupportedBudgetTypeFormException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "unsupported_budget_type_form"));
            return;
        }

        try {
            excelExportService.preflightCapacity(ids, true, true);
        } catch (ExcelExportService.ExcelCapacityExceededException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, e.getCode()));
            return;
        }

        // Cycle 38 Stage2: 年度まとめも様式2-2-1を含むため、Excel生成前に費目の適合性を検査する
        // （新原本は旅行雑費・駐車料の欄を持たないため）。CCクルーBのレビューで、このlegacy経路だけ
        // この検査が漏れていることが判明し、追加した。
        try {
            excelExportService.preflightAnnualFormCompatibility(ids);
        } catch (ExcelExportService.AnnualFormCompatibilityException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "annual_form_incompatible"));
            return;
        }

        // Cycle 46判断C: 高速代混入が未確認の旧データを含む活動があれば、様式2-4生成前に安全停止する。
        try {
            excelExportService.preflightTollConfirmation(ids);
            // Dex(P4) NG-9: 年度まとめも様式2-6を含むため、高速代のみの参加者がいれば同様に停止する。
            excelExportService.preflightTollOnlyParticipants(ids);
        } catch (ExcelExportService.UnconfirmedTollDataException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "toll_unconfirmed"));
            return;
        } catch (ExcelExportService.TollOnlyParticipantException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "toll_only_participant"));
            return;
        }

        String fname = year + "年度_まとめ.xlsx";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(fname, "UTF-8").replace("+", "%20"));
        excelExportService.exportYearlySummary(ids, response.getOutputStream());
    }

    // ===== Cycle 12A: 年度末決算ファイル一括出力（様式2-1/2-2/2-2-1×3＋既存2-4/2-5/2-6） =====
    @GetMapping("/export/annual")
    public void exportAnnual(@RequestParam(value = "year", required = false) Integer year,
                             @RequestParam(value = "budgetTypeId", required = false) Integer budgetTypeId,
                             @RequestParam(value = "month", required = false) Integer month,
                             @RequestParam(value = "targetCategory", required = false) String targetCategory,
                             @RequestParam(value = "projectName", required = false) String projectName,
                             jakarta.servlet.http.HttpServletRequest request,
                             HttpServletResponse response) throws Exception {
        if (year == null) year = currentFiscalYear();

        // Cycle 36 Take2 NG-1: legacy直URLでも、Content-Type/header設定・Excel service呼出しより前に
        // 操作ユーザーの有効性を確認する。
        if (!isUsableActiveUser(userSettingService.getActiveUser())) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "user_required"));
            return;
        }

        List<Project> projects = projectMapper.findFiltered(year, budgetTypeId, month, targetCategory, projectName, null);
        if (projects.isEmpty()) {
            // 対象事業0件のまま出力すると、様式2-1の対象年度等が誤った内容になり得るため出力を止める
            response.sendRedirect("/activity?year=" + year + "&error=no_data_for_annual_export");
            return;
        }
        List<Integer> ids = projects.stream().map(Project::getId).collect(Collectors.toList());

        // Cycle 36 Take3 NG-3: 年度末決算ファイルは常に様式2-4を含むため、Excel生成前に活動名の正式性を検査する。
        try {
            excelExportService.preflightOfficialProjectNames(ids);
        } catch (ExcelExportService.NonOfficialProjectNameException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "non_official_name"));
            return;
        } catch (ExcelExportService.UnsupportedBudgetTypeFormException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "unsupported_budget_type_form"));
            return;
        }

        try {
            excelExportService.preflightCapacity(ids, true, true);
        } catch (ExcelExportService.ExcelCapacityExceededException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, e.getCode()));
            return;
        }

        // Cycle 37 F-3: 年度末決算ファイルは様式2-2-1を含むため、Excel生成前に費目の適合性を検査する。
        // 活動名・補助金区分・実際の費目名はURLへは載せず、エラーコードのみで既存一覧へ安全に戻す。
        try {
            excelExportService.preflightAnnualFormCompatibility(ids);
        } catch (ExcelExportService.AnnualFormCompatibilityException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "annual_form_incompatible"));
            return;
        }

        // Cycle 46判断C: 高速代混入が未確認の旧データを含む活動があれば、年度末決算書類の生成前に安全停止する。
        try {
            excelExportService.preflightTollConfirmation(ids);
            // Dex(P4) NG-9: 年度末決算書類も様式2-6を含むため、高速代のみの参加者がいれば同様に停止する。
            excelExportService.preflightTollOnlyParticipants(ids);
        } catch (ExcelExportService.UnconfirmedTollDataException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "toll_unconfirmed"));
            return;
        } catch (ExcelExportService.TollOnlyParticipantException e) {
            response.sendRedirect(activityRedirectUrl(year, budgetTypeId, month, targetCategory, projectName, null, "toll_only_participant"));
            return;
        }

        // NG-39是正: 様式2-3（区分1の未知種別・区分3の例示行のみ）に書き込める正式な種別行がない
        // データがあれば、年度末決算書類の生成前に安全停止する。
        // NG-44是正: targetCategory・projectNameはURLへ載せず、flash属性へ保持する。
        try {
            excelExportService.preflightForm23Compatibility(year, ids);
        } catch (ExcelExportService.Form23UnsupportedSectionException e) {
            putForm23FlashAttributes(request, response, targetCategory, projectName);
            response.sendRedirect(form23UnsupportedActivityRedirectUrl(year, budgetTypeId, month));
            return;
        }

        String fname = year + "年度_年度末決算書類.xlsx";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(fname, "UTF-8").replace("+", "%20"));
        // NG-40是正: 早期preflight通過後、実際の生成呼び出し（exportAnnualClosingBook内部の
        // Service最終防御）が別トランザクションでの内示・決算額の変化により例外を投げる場合もある。
        // ここまでヘッダは設定済みだがストリームへは未書込（レスポンス未確定）のため安全に取り消せる。
        // NG-44是正: response.reset()でxlsx用に設定済みのヘッダを確実に消してから安全なredirectへ変換する。
        try {
            excelExportService.exportAnnualClosingBook(year, ids, response.getOutputStream());
        } catch (ExcelExportService.Form23UnsupportedSectionException e) {
            response.reset();
            putForm23FlashAttributes(request, response, targetCategory, projectName);
            response.sendRedirect(form23UnsupportedActivityRedirectUrl(year, budgetTypeId, month));
        }
    }

    /** NG-44是正: form23_unsupported専用の最小リダイレクトURL（targetCategory・projectNameを含まない）。 */
    private String form23UnsupportedActivityRedirectUrl(Integer year, Integer budgetTypeId, Integer month) {
        return org.springframework.web.util.UriComponentsBuilder.fromPath("/activity")
                .queryParamIfPresent("year", Optional.ofNullable(year))
                .queryParamIfPresent("budgetTypeId", Optional.ofNullable(budgetTypeId))
                .queryParamIfPresent("month", Optional.ofNullable(month))
                .queryParam("error", "form23_unsupported")
                .encode(java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toUriString();
    }

    /**
     * NG-44是正: response.sendRedirect()を直接呼ぶvoidハンドラ用にflash属性へ保持する。
     * Spring標準の"redirect:"戻り値と異なり、RedirectView描画を経由しないためDispatcherServletは
     * FlashMapを自動保存しない。ここで明示的にFlashMapManagerへ保存することで、同じ
     * SessionFlashMapManager機構（セッションCookie発行含む）に乗せる。
     */
    private void putForm23FlashAttributes(jakarta.servlet.http.HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response, String targetCategory, String projectName) {
        org.springframework.web.servlet.FlashMap flashMap =
                org.springframework.web.servlet.support.RequestContextUtils.getOutputFlashMap(request);
        flashMap.setTargetRequestPath("/activity");
        flashMap.put("targetCategory", targetCategory);
        flashMap.put("projectName", projectName);
        org.springframework.web.servlet.FlashMapManager flashMapManager =
                org.springframework.web.servlet.support.RequestContextUtils.getFlashMapManager(request);
        if (flashMapManager != null) {
            flashMapManager.saveOutputFlashMap(flashMap, request, response);
        }
    }

    /** NG-44是正: リクエストパラメータがnull（URLに載っていない）な場合のみ、flash由来のModel値を使う。 */
    private String resolveFlashString(Model model, String key, String requestValue) {
        if (requestValue != null) return requestValue;
        Object v = model.asMap().get(key);
        return (v instanceof String) ? (String) v : null;
    }

    // ===== ヘルパー =====
    /** 一括処理後、現在の絞り込み条件をできる限り維持したまま /activity へ戻すためのURLを組み立てる */
    private String activityRedirectUrl(Integer year, Integer budgetTypeId, Integer month, String targetCategory,
            String projectName, String printedStatus, String error) {
        return org.springframework.web.util.UriComponentsBuilder.fromPath("/activity")
                .queryParamIfPresent("year", Optional.ofNullable(year))
                .queryParamIfPresent("budgetTypeId", Optional.ofNullable(budgetTypeId))
                .queryParamIfPresent("month", Optional.ofNullable(month))
                .queryParamIfPresent("targetCategory", Optional.ofNullable(targetCategory))
                .queryParamIfPresent("projectName", Optional.ofNullable(projectName))
                .queryParamIfPresent("printedStatus", Optional.ofNullable(printedStatus))
                .queryParamIfPresent("error", Optional.ofNullable(error))
                .encode(java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toUriString();
    }

    /**
     * Dex(P4) NG-5: バリデーション失敗時に/activityへredirectして入力を失わせず、送信された
     * フォーム内容を保持したまま同じ画面(activity/form)を再表示する。DB更新は一切行わない
     * （@Transactionalで既にロールバック済みの後に呼ぶこと）。
     */
    private String reRenderFormWithError(Model model, ActivityForm form, Integer editId, String errorMessage) {
        prepareFormModel(model, form, editId);
        model.addAttribute("saveErrorMessage", errorMessage);
        return "activity/form";
    }

    private void prepareFormModel(Model model, ActivityForm form, Integer editId) {
        model.addAttribute("activityForm", form);
        // Cycle 40: 新規作成では区分1(選手強化費)のみ選択肢に表示する（UI物理ロック）。
        // トップチーム・ふるさとは今後の新規入力を行わない方針のため、新規フォームの候補から
        // 完全に除外する。トップチーム活用・ふるさとの既存DBレコードは削除・変換しないため、
        // 編集画面では従来どおり全区分を表示し、元の区分を保持する。
        List<BudgetType> allTypes = budgetTypeMapper.findAll();
        model.addAttribute("budgetTypes", editId == null
                ? allTypes.stream().filter(bt -> bt.getId() == 1).collect(Collectors.toList())
                : allTypes);
        model.addAttribute("members", memberMapper.findAll());
        model.addAttribute("editId", editId);
        if (form.getTransportRate() == null) {
            form.setTransportRate(userSettingService.getDefaultTransportRate());
        }
    }

    private int currentFiscalYear() {
        LocalDate now = LocalDate.now();
        return now.getMonthValue() >= 4 ? now.getYear() : now.getYear() - 1;
    }

    private List<Integer> availableFiscalYears() {
        Set<Integer> years = new TreeSet<>(Collections.reverseOrder());
        for (Project p : projectMapper.findAll()) {
            if (p.getFiscalYear() != null) years.add(p.getFiscalYear());
        }
        years.add(currentFiscalYear());
        return new ArrayList<>(years);
    }

    private long nz(Integer v) { return v == null ? 0 : v; }

    /** Cycle 36 Take2 NG-1: activeUserがnull、氏名が空白のみ、または電話番号が空白のみの場合は出力不可とする */
    private boolean isUsableActiveUser(User activeUser) {
        if (activeUser == null) return false;
        if (activeUser.getName() == null || activeUser.getName().isBlank()) return false;
        if (activeUser.getPhoneNumber() == null || activeUser.getPhoneNumber().isBlank()) return false;
        return true;
    }

    private String budgetLabel(Integer budgetTypeId) {
        if (budgetTypeId == null) return "未設定";
        switch (budgetTypeId) {
            case 1: return "①選手強化費";
            case 2: return "②トップチーム活用事業";
            case 3: return "③ふるさと選手活動支援";
            default: return "区分" + budgetTypeId;
        }
    }

    private String budgetColor(Integer budgetTypeId) {
        if (budgetTypeId == null) return "secondary";
        switch (budgetTypeId) {
            case 1: return "primary";   // 青
            case 2: return "info";      // 水色
            case 3: return "success";   // 緑
            default: return "secondary";
        }
    }

    // 一覧行DTO
    public static class ActivityRow {
        private Project project;
        private String budgetLabel;
        private String budgetColor;
        private int participantCount;
        private long expenseTotal;
        // Dex(P4) NG-4: この活動に有料道路代の内訳が未確認の参加者が含まれるか（一覧での案内用）。
        private boolean hasUnconfirmedToll;

        public Project getProject() { return project; }
        public void setProject(Project project) { this.project = project; }
        public String getBudgetLabel() { return budgetLabel; }
        public void setBudgetLabel(String budgetLabel) { this.budgetLabel = budgetLabel; }
        public String getBudgetColor() { return budgetColor; }
        public void setBudgetColor(String budgetColor) { this.budgetColor = budgetColor; }
        public int getParticipantCount() { return participantCount; }
        public void setParticipantCount(int participantCount) { this.participantCount = participantCount; }
        public long getExpenseTotal() { return expenseTotal; }
        public void setExpenseTotal(long expenseTotal) { this.expenseTotal = expenseTotal; }
        public boolean isHasUnconfirmedToll() { return hasUnconfirmedToll; }
        public void setHasUnconfirmedToll(boolean hasUnconfirmedToll) { this.hasUnconfirmedToll = hasUnconfirmedToll; }
    }
}
