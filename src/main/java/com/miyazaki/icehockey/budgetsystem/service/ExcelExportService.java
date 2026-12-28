package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import com.miyazaki.icehockey.budgetsystem.model.User;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ExcelExportService {

    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectSummaryExpenseMapper summaryMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private BudgetAllocationMapper budgetAllocationMapper;
    @Autowired private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;

    // ===== 令和変換・日付 helper =====

    private int getReiwaYear(int year) {
        return year - 2018;
    }

    private String formatJapaneseDate(LocalDate date) {
        if (date == null) return "";
        return "令和" + getReiwaYear(date.getYear()) + "年" + date.getMonthValue() + "月" + date.getDayOfMonth() + "日";
    }

    private String formatJapaneseDateWithWeekday(LocalDate date) {
        if (date == null) return "";
        String[] weekdays = {"日", "月", "火", "水", "木", "金", "土"};
        String w = weekdays[date.getDayOfWeek().getValue() % 7];
        return formatJapaneseDate(date) + "(" + w + ")";
    }

    private String formatMonthDay(LocalDate date) {
        if (date == null) return "";
        return date.getMonthValue() + "/" + date.getDayOfMonth();
    }

    private String weekdayChar(LocalDate date) {
        String[] weekdays = {"日", "月", "火", "水", "木", "金", "土"};
        return weekdays[date.getDayOfWeek().getValue() % 7];
    }

    /**
     * Cycle 38 Stage2: 様式2-4の新原本は期日欄が「開始日(曜)～終了日(曜)」のレンジ表示になった
     * （旧原本は単一日付のみ）。終了日は開始日 + 宿泊数（宿泊数0/未設定なら開始日と同日）。
     * 同月なら終了日側の年月を省略し日と曜日だけを続ける（既存populate25の日付レンジ表示と同じ方式）。
     */
    private String formatPeriodRange(LocalDate startDate, Integer accommodationNights) {
        if (startDate == null) return "";
        int nights = (accommodationNights != null && accommodationNights > 0) ? accommodationNights : 0;
        LocalDate endDate = startDate.plusDays(nights);
        String text = formatJapaneseDateWithWeekday(startDate);
        if (nights == 0) return text;
        if (endDate.getYear() == startDate.getYear() && endDate.getMonthValue() == startDate.getMonthValue()) {
            text += "～" + endDate.getDayOfMonth() + "日(" + weekdayChar(endDate) + ")";
        } else {
            text += "～" + formatJapaneseDate(endDate) + "(" + weekdayChar(endDate) + ")";
        }
        return text;
    }

    // Helper to get fully loaded participants
    private List<ProjectParticipant> getLoadedParticipants(int projectId) {
        List<ProjectParticipant> participants = participantMapper.findByProjectId(projectId);
        for (ProjectParticipant p : participants) {
            List<Expense> exList = expenseMapper.findByProjectParticipantId(p.getId());
            p.setExpense(Expense.aggregate(exList));
        }
        return participants;
    }

    // 様式2-4の右/左の一方をクリアする（空欄表示用）
    // Cycle 38 Stage2: 新原本は費目が8→7項目(旅行雑費・駐車料が消え使用料賃借料へ整理)へ減ったため、
    // 計・日程及び内容・事業の成果の行が旧原本より1行ずつ上へ詰まっている（33→32/34→33/40→39）。
    private void clearSide24(Sheet sheet, int colOffset) {
        clearCell(sheet, 14, 3 + colOffset);  // 期日
        clearCell(sheet, 15, 3 + colOffset);  // 会場
        clearCell(sheet, 16, 3 + colOffset);  // 宿舎名
        clearCell(sheet, 17, 6 + (colOffset > 0 ? 17 : 0)); // 指導者数 (R18C7/R18C24)
        clearCell(sheet, 17, 12 + (colOffset > 0 ? 17 : 0)); // 選手数 (R18C13/R18C30)
        // 参加人員「計」（左R19/右AI19）は、クリアする面自身のセルだけを消す。
        // 旧実装は colOffset>0（右面クリア）のときに左面R19まで誤って一緒に消すハードコードを
        // 持っていたため、単独出力（右面クリア）で左面の「計」が消える危険があった（緊急差し戻し対応）。
        clearCell(sheet, 18, 17 + colOffset);
        for (int r = 20; r <= 26; r++) {
            clearCell(sheet, r, 3 + colOffset); // 交通費〜その他
        }
        clearCell(sheet, 32, 3 + colOffset);  // 計
        clearCell(sheet, 33, 3 + colOffset);  // 日程及び内容
        clearCell(sheet, 39, 3 + colOffset);  // 事業の成果

        // 宿泊費の計算内訳セルを colOffset 対応列でクリア（populate24Side と同じ式）
        // LEFT(colOffset=0): 8/13/17列, RIGHT(colOffset=17): 25/30/34列。
        // 使用料賃借料・報償費・需用費にも同種の単価×日数（×人数）breakdown欄が新原本にあるが、
        // DB側に分解済みデータがなく常に総額のみ書き込む（breakdown欄は一切触れずテンプレートの
        // 空欄のまま=常に未入力）ため、クリア対象は宿泊費のみで従来どおりでよい。
        int rateCol  = 8  + colOffset;
        int countCol = 13 + colOffset;
        int daysCol  = 17 + colOffset;
        clearCell(sheet, 21, rateCol);   // 宿泊費単価
        clearCell(sheet, 21, countCol);  // 宿泊対象人数
        clearCell(sheet, 21, daysCol);   // 宿泊泊数
    }

    // 様式2-4（ふるさと）の右/左の一方をクリアする（空欄表示用）。行位置はpopulate24SideFurusatoと同一。
    private void clearSide24Furusato(Sheet sheet, int colOffset) {
        clearCell(sheet, 8, 3 + colOffset);   // 期日
        clearCell(sheet, 9, 3 + colOffset);   // 会場
        clearCell(sheet, 10, 3 + colOffset);  // 宿舎名
        clearCell(sheet, 11, 6 + colOffset);  // 参加人員（男）
        clearCell(sheet, 11, 15 + colOffset); // 参加人員（女）
        for (int r = 14; r <= 18; r++) {
            clearCell(sheet, r, 3 + colOffset); // 交通費〜その他
        }
        clearCell(sheet, 22, 3 + colOffset);  // 計
        clearCell(sheet, 23, 3 + colOffset);  // 日程及び内容
        clearCell(sheet, 30, 3 + colOffset);  // 事業の成果

        int rateCol  = 8  + colOffset;
        int countCol = 13 + colOffset;
        int daysCol  = 17 + colOffset;
        clearCell(sheet, 15, rateCol);
        clearCell(sheet, 15, countCol);
        clearCell(sheet, 15, daysCol);
    }

    /**
     * Cycle 39: (budgetTypeId + targetCategory) で束ねた1グループ分の様式2-4シートを、
     * 選手強化(SHEET_24)/ふるさと(SHEET_24_FURUSATO) いずれか正しいテンプレートから生成する。
     * exportForm24/buildCombinedWorkbook/generateActivityFormSheetsの3経路で共通利用し、
     * トップチーム(budgetTypeId==2)を含む活動がここへ渡ることはない
     * （preflightOfficialProjectNamesが呼び出し元の入口で必ず先に安全停止するため）。
     */
    private void renderForm24Group(Workbook workbook, int idx24, int idx24Furusato,
                                    List<Project> gList, String btLabel, String cat) {
        Integer bt = gList.get(0).getBudgetTypeId();
        boolean furusato = bt != null && bt == 3;
        int templateIdx = furusato ? idx24Furusato : idx24;
        if (templateIdx == -1) {
            throw new UnsupportedBudgetTypeFormException(bt == null ? "(未設定)" : String.valueOf(bt));
        }
        for (int i = 0, sheetNum = 1; i < gList.size(); i += 2, sheetNum++) {
            Project left = gList.get(i);
            Project right = (i + 1 < gList.size()) ? gList.get(i + 1) : null;
            Sheet s = workbook.cloneSheet(templateIdx);
            applyPrintSettings(s, PrintForm.FORM_24);
            String nm = sanitizeSheetName("2-4_" + btLabel + "_" + cat + "_" + circledNumber(sheetNum));
            workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
            if (furusato) {
                populate24SideFurusato(s, left.getId(), 0);
                pruneFurusatoEllipses24Side(s, 0, left);
                if (right != null) {
                    populate24SideFurusato(s, right.getId(), 17);
                    pruneFurusatoEllipses24Side(s, 17, right);
                } else {
                    clearSide24Furusato(s, 17);
                    pruneFurusatoEllipses24Side(s, 17, null);
                }
            } else {
                // Cycle 42: 競技名見出し(A4)は左右両面で共有する1箇所だけの表記のため、
                // populate24Side内で左右2回書くのではなく、シート生成ごとに1回だけ書く。
                writeSafe(s, 3, 0, IDENTITY_SPORT_NAME);
                populate24Side(s, left.getId(), 0);
                pruneTemplateEllipses24Side(s, 0, left);
                if (right != null) {
                    populate24Side(s, right.getId(), 17);
                    pruneTemplateEllipses24Side(s, 17, right);
                } else {
                    clearSide24(s, 17);
                    pruneTemplateEllipses24Side(s, 17, null);
                }
                pruneStrayEllipses24(s);
            }
        }
    }

    // Dex(P4) Take5 NG-23是正: preflight(安全停止の読み取り検査)と実際の帳票生成の読み取りが
    // 別トランザクション・別時点のクエリになると、両者の間に別の保存・削除が割り込んでも検出できず、
    // 「preflightを通過したはずの値」と異なる値がExcelへ書き込まれ得る（出力preflightと実際の
    // 帳票データが同一DBスナップショットであることを保証できない、P4 Take5 NG-23）。公開エントリ
    // ポイントに読み取り専用トランザクションを付与し、内部のpreflight群と実際のセル書き込み用の
    // 読み取りが同じDBコネクション・同じスナップショット（MySQLの既定分離レベルREPEATABLE READ）を
    // 共有するようにする。書き込みは一切行わないためreadOnly=true。
    @Transactional(readOnly = true)
    public void exportProjectForms(Project project, ProjectSummaryExpense summary, List<ProjectParticipant> participants, OutputStream outputStream) throws Exception {
        List<Integer> ids = new ArrayList<>();
        ids.add(project.getId());
        exportForm24(ids, outputStream);
    }

    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportForm24(List<Integer> projectIds, OutputStream outputStream) throws Exception {
        // F-5: legacy呼び出し元(ActivityController等)がController側で個別検査していなくても、
        // 様式2-4を含む生成は必ずこのメソッドを通るため、ここで最終防御する。
        preflightOfficialProjectNames(projectIds);
        // Cycle 38 Stage2: 新原本は通常出力の様式2-4/2-2-1からも旅行雑費・駐車料の欄が消えたため、
        // 年度末出力専用だった適合性検査を通常出力（単独・複数まとめ）にも適用する。
        preflightAnnualFormCompatibility(projectIds);
        // Cycle 39 CCクルー観点B指摘: 様式2-6を含まないこの経路ではpreflightCapacity(checkForm26)が
        // 一度も呼ばれず、個人雑費(miscellaneous_cost)がある活動でも様式2-4単体出力が黙って通っていた。
        // 様式2-6の有無に関わらず、様式2-4を書き出す全経路で個人雑費の黙殺を防ぐ。
        preflightMiscCostSupported(projectIds);
        // Cycle 46判断C: 様式2-4は燃料代＋有料道路代を合算するため、未確認の旧データがあれば停止する。
        preflightTollConfirmation(projectIds);
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            int templateIndex = workbook.getSheetIndex(SHEET_24);
            int templateIndexFurusato = workbook.getSheetIndex(SHEET_24_FURUSATO);
            if (templateIndex == -1) throw new IllegalArgumentException("Template sheet not found: " + SHEET_24);
            if (templateIndexFurusato == -1) throw new IllegalArgumentException("Template sheet not found: " + SHEET_24_FURUSATO);

            if (projectIds.size() == 1) {
                // 単独出力: 常に左=対象、右=空欄
                int id = projectIds.get(0);
                Project p = projectMapper.findById(id);
                if (p == null) throw new IllegalArgumentException("Project not found: " + id);
                String btLabel = budgetTypeLabel(p.getBudgetTypeId());
                String cat = (p.getTargetCategory() != null) ? p.getTargetCategory() : "";
                List<Project> single = new ArrayList<>();
                single.add(p);
                renderForm24Group(workbook, templateIndex, templateIndexFurusato, single, btLabel, cat);
            } else {
                // ソート・グループ化を buildCombinedWorkbook と同じルールで適用
                List<Project> sorted24 = new ArrayList<>();
                for (int id : projectIds) {
                    Project p = projectMapper.findById(id);
                    if (p != null) sorted24.add(p);
                }
                sorted24.sort(Comparator
                    .comparingInt((Project p) -> p.getBudgetTypeId() == null ? 99 : p.getBudgetTypeId())
                    .thenComparingInt((Project p) -> categoryOrder(p.getTargetCategory()))
                    .thenComparing((Project p) -> p.getEventDate() == null ? LocalDate.of(9999, 12, 31) : p.getEventDate())
                    .thenComparingInt((Project p) -> p.getId() == null ? Integer.MAX_VALUE : p.getId()));

                Map<String, List<Project>> groups24 = new LinkedHashMap<>();
                for (Project p : sorted24) {
                    String key = (p.getBudgetTypeId() == null ? "0" : p.getBudgetTypeId())
                            + "_" + (p.getTargetCategory() == null ? "" : p.getTargetCategory());
                    groups24.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
                }
                for (Map.Entry<String, List<Project>> entry : groups24.entrySet()) {
                    List<Project> gList = entry.getValue();
                    String btLabel = budgetTypeLabel(gList.get(0).getBudgetTypeId());
                    String cat = gList.get(0).getTargetCategory() == null ? "" : gList.get(0).getTargetCategory();
                    renderForm24Group(workbook, templateIndex, templateIndexFurusato, gList, btLabel, cat);
                }
            }

            for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--) {
                String sName = workbook.getSheetName(i);
                if (!sName.startsWith("2-4_")) {
                    workbook.removeSheetAt(i);
                }
            }

            workbook.write(outputStream);
        }
    }

    private void populate24Side(Sheet sheet, int projectId, int colOffset) {
        Project project = projectMapper.findById(projectId);
        ProjectSummaryExpense summary = summaryMapper.findByProjectId(projectId);
        List<ProjectParticipant> participants = getLoadedParticipants(projectId);

        // 年度 (R2C1, 0-based row=1 col=0) - 両側で同じなので毎回書いて問題なし
        if (project.getEventDate() != null) {
            int rYear = getReiwaYear(project.getFiscalYear() != null
                    ? project.getFiscalYear() : project.getEventDate().getYear());
            Integer btId = project.getBudgetTypeId();
            String budgetPart = (btId != null && btId >= 1 && btId <= 3)
                    ? circledNumber(btId) + budgetTypeLabel(btId)
                    : budgetTypeLabel(btId);
            writeSafe(sheet, 1, 0, "令和" + rYear + "年度　国スポ選手強化プロジェクト（" + budgetPart + "）事業実施報告書");
        }

        // 期日: Cycle 38 Stage2で新原本は「開始日(曜)～終了日(曜)」のレンジ表示になった
        writeSafe(sheet, 14, 3 + colOffset, formatPeriodRange(project.getEventDate(), project.getAccommodationNights()));
        writeSafe(sheet, 15, 3 + colOffset, project.getLocationVenue());
        // 宿舎名・日程及び内容・事業の成果は任意入力で、空欄保存はDB上NULLに正規化される。
        // 共通のwriteSafe()はNULL時に何もしないため、原本テンプレートの過去年文言が残ってしまう
        // （緊急差し戻し対応）。この3項目に限り、NULLのとき明示的に空欄化する専用ヘルパーを使う。
        writeSafeOverwritingStaleTemplate(sheet, 16, 3 + colOffset, project.getLocationAccommodation());
        // Cycle 38 Stage2: 新原本は費目が1行減った分、日程及び内容(旧34→33)・事業の成果(旧40→39)行が
        // 1行ずつ上へ詰まっている。
        writeSafeOverwritingStaleTemplate(sheet, 33, 3 + colOffset, project.getScheduleContent());
        // Cycle 37 F-1: 日程及び内容・事業の成果(左右両面)は文章欄のため、中央寄りではなく左詰めで表示する
        applyLeftAlignment(sheet, 33, 3 + colOffset);
        writeSafeOverwritingStaleTemplate(sheet, 39, 3 + colOffset, project.getProjectOutcome());
        applyLeftAlignment(sheet, 39, 3 + colOffset);

        // Cycle 38 Stage2: 新原本は「旅行雑費」「駐車料」の欄がなくなり、「使用料賃借料」（借用料の
        // 改称。DB項目名は変更しない）・報償費・需用費・役務費へ整理された。summaryが存在しない
        // 既存データでも原本の過去年金額が残らないよう、常に0を明示出力してからDB値があれば上書きする
        // （緊急差し戻し対応の方針を踏襲）。
        int rentalCost = 0, suppliesCost = 0, serviceCost = 0, compensationCost = 0;
        if (summary != null) {
            rentalCost = nz(summary.getRentalCost());
            suppliesCost = nz(summary.getSuppliesCost());
            serviceCost = nz(summary.getServiceCost());
            compensationCost = nz(summary.getCompensationCost());
        }
        writeSafeNumeric(sheet, 22, 3 + colOffset, rentalCost);       // 使用料賃借料
        writeSafeNumeric(sheet, 23, 3 + colOffset, compensationCost); // 報償費
        writeSafeNumeric(sheet, 24, 3 + colOffset, suppliesCost);     // 需用費
        writeSafeNumeric(sheet, 25, 3 + colOffset, serviceCost);      // 役務費
        writeSafeNumeric(sheet, 26, 3 + colOffset, 0);                // その他: DB項目なしのため常に0

        long transportSum = 0;
        int accommodationSum = 0;
        int coachCount = 0;
        int playerCount = 0;
        int accommodatedCount = 0;

        long tollSum = 0;
        for (ProjectParticipant p : participants) {
            if ("指導者".equals(p.getMemberRole())) coachCount++;
            else playerCount++;

            if (p.getIsAccommodated()) accommodatedCount++;

            if (p.getExpense() != null) {
                // Cycle 46: 2-4は燃料代＋有料道路代を1回だけ合算する（2-6は燃料代のみのため別経路）。
                transportSum += totalTransportCost(p.getExpense());
                accommodationSum += nz(p.getExpense().getAccommodationCost());
                tollSum += p.getExpense().getTollTotal();
            }
        }

        int accNights = (project.getAccommodationNights() != null && project.getAccommodationNights() > 0)
                ? project.getAccommodationNights() : (accommodationSum > 0 ? 1 : 0);

        writeSafeNumeric(sheet, 20, 3 + colOffset, transportSum);
        writeSafeNumeric(sheet, 21, 3 + colOffset, accommodationSum);

        // Cycle 46 判断B: 有料道路代(1円以上)がある活動だけ、交通費内訳欄に「領収書添付」の文字のみ
        // 自動印字する。ページ番号は発番ルール未確定のため自動出力せず、出力後に利用者が追記する。
        writeSafe(sheet, 20, 7 + colOffset, tollSum > 0 ? "領収書添付" : "");

        if (colOffset == 0) {
            writeSafeNumeric(sheet, 17, 6, coachCount);
            writeSafeNumeric(sheet, 17, 12, playerCount);
        } else {
            writeSafeNumeric(sheet, 17, 23, coachCount);
            writeSafeNumeric(sheet, 17, 29, playerCount);
        }

        // 参加人員「計」（左R19/右AI19）。原本の左面R19には固定値3が、右面AI19には
        // X18+AD18の数式が残っており、指導者数・選手数を書き換えても計セルは自動更新されない
        // （右面は偶然一致するだけで、左面は原本の固定値3のまま残ってしまう）。
        // 指導者数・選手数と同じタイミングで、その面の「計」を必ず数値で明示上書きする（緊急差し戻し対応）。
        int participantTotal = coachCount + playerCount;
        writeSafeNumeric(sheet, 18, 17 + colOffset, participantTotal);

        // 宿泊費の計算内訳を左右それぞれのセルへ書く
        // LEFT(colOffset=0):  単価→col8(I), 人数→col13(N), 日数/泊数→col17(R)
        // RIGHT(colOffset=17): 単価→col25(Z), 人数→col30(AE), 日数/泊数→col34(AI)
        // Cycle 38 Stage2: 新原本に「旅行雑費」の欄自体がなくなったため、その計算内訳(単価×人数×日数)
        // も削除した。使用料賃借料・報償費・需用費にも類似のbreakdown欄(単価×日数等)があるが、
        // DB側に分解済みデータがなく総額のみ書き込むため、それらのbreakdown欄には一切書き込まない
        // （テンプレートの空欄のまま=未入力表示になる。誤った分解値を推測で書かない）。
        int rateCol  = 8  + colOffset;
        int countCol = 13 + colOffset;
        int daysCol  = 17 + colOffset;
        // 宿泊費の計算内訳: 人数×泊数が0、または宿泊費合計が人数×泊数で割り切れない場合は
        // 単価・人数・泊数の3セルを空欄にする（宿泊費合計セル自体は上のwriteSafeNumericで正しい値のまま）。
        // 丸め・四捨五入・端数補正は行わない（Dex P2指示）。
        int accDenom = accommodatedCount * accNights;
        if (accDenom > 0 && accommodationSum % accDenom == 0) {
            writeSafeNumeric(sheet, 21, rateCol,  accommodationSum / accDenom);
            writeSafeNumeric(sheet, 21, countCol, accommodatedCount);
            writeSafeNumeric(sheet, 21, daysCol,  accNights);
        } else {
            clearCell(sheet, 21, rateCol);
            clearCell(sheet, 21, countCol);
            clearCell(sheet, 21, daysCol);
        }

        // 合計金額の強制上書き。新原本は費目が1行減った分、計の行が旧33→32へ詰まっている。
        long total = transportSum + accommodationSum
                + rentalCost + suppliesCost + serviceCost + compensationCost;
        writeSafeNumeric(sheet, 32, 3 + colOffset, total);

        // 記入責任者氏名・電話番号 (row=45, col=0 - 両側で共有)。新原本は行が旧46→45へ詰まっている。
        try {
            User activeUser = userSettingService.getActiveUser();
            if (activeUser != null) {
                String responsible = "記入責任者氏名（　" + activeUser.getName()
                        + "　）　　電話番号（　" + activeUser.getFormattedPhoneNumber() + "　）";
                writeSafe(sheet, 45, 0, responsible);
            }
        } catch (Exception e) {
            // ユーザー取得失敗時は空欄のまま
        }
    }

    /**
     * Cycle 39: ふるさと選手活動支援専用の様式2-4（SHEET_24_FURUSATO）書込み。
     * 第0段階で実測した原本座標（0-based row/col）:
     *   row2,col4: 年度（両側共有）／ row6: 事業名（丸のみ、文字上書き不可）
     *   row8: 期日／row9: 会場／row10: 宿舎名
     *   row11: 参加人員（男=col6+colOffset、女=col15+colOffset。DBに性別項目はなく
     *           target_categoryから男女いずれか一方へ全人数を計上する。Kazumax確定仕様）
     *   row14: 交通費／row15: 宿泊費（内訳: 単価col8/人数col13/泊数col17 + colOffset）
     *   row16: 需用費／row17: 役務費／row18: その他（DB項目なし、常に0）
     *   row22: 計／row23: 日程及び内容／row30: 事業の成果／row36: 記入責任者（両側共有）
     * 選手強化用のpopulate24Sideとは左右レイアウトの列位置（3+colOffset）以外は流用しない
     * （ふるさとには使用料賃借料・報償費・旅行雑費・駐車料の欄がなく、種別丸もない別様式のため）。
     */
    private void populate24SideFurusato(Sheet sheet, int projectId, int colOffset) {
        Project project = projectMapper.findById(projectId);
        ProjectSummaryExpense summary = summaryMapper.findByProjectId(projectId);
        List<ProjectParticipant> participants = getLoadedParticipants(projectId);

        if (project.getEventDate() != null) {
            int rYear = getReiwaYear(project.getFiscalYear() != null
                    ? project.getFiscalYear() : project.getEventDate().getYear());
            writeSafeNumeric(sheet, 2, 4, rYear);
        }
        // Cycle 42: 団体名(D5)は左右両面で共有する1箇所だけの表記のため、colOffsetに関わらず
        // 毎回同じ値を書く（既存の年度書込みと同じ「両側で同じなので毎回書いて問題なし」方針）。
        writeSafe(sheet, 4, 3, IDENTITY_ORG_NAME_SHORT);

        writeSafe(sheet, 8, 3 + colOffset, formatPeriodRange(project.getEventDate(), project.getAccommodationNights()));
        writeSafeOverwritingStaleTemplate(sheet, 9, 3 + colOffset, project.getLocationVenue());
        writeSafeOverwritingStaleTemplate(sheet, 10, 3 + colOffset, project.getLocationAccommodation());

        int coachCount = 0, playerCount = 0;
        int accommodatedCount = 0;
        long transportSum = 0;
        int accommodationSum = 0;
        for (ProjectParticipant p : participants) {
            if ("指導者".equals(p.getMemberRole())) coachCount++;
            else playerCount++;
            if (p.getIsAccommodated()) accommodatedCount++;
            if (p.getExpense() != null) {
                // Cycle 46: 2-4ふるさとも燃料代＋有料道路代を1回だけ合算する。
                transportSum += totalTransportCost(p.getExpense());
                accommodationSum += nz(p.getExpense().getAccommodationCost());
            }
        }
        int participantTotal = coachCount + playerCount;
        String category = project.getTargetCategory();
        boolean isMale = "成年男子".equals(category) || "少年男子".equals(category);
        boolean isFemale = "成年女子".equals(category) || "少年女子".equals(category);
        writeSafeNumeric(sheet, 11, 6 + colOffset, isMale ? participantTotal : 0);
        writeSafeNumeric(sheet, 11, 15 + colOffset, isFemale ? participantTotal : 0);

        int suppliesCost = 0, serviceCost = 0;
        if (summary != null) {
            suppliesCost = nz(summary.getSuppliesCost());
            serviceCost = nz(summary.getServiceCost());
        }

        writeSafeNumeric(sheet, 14, 3 + colOffset, transportSum);
        writeSafeNumeric(sheet, 15, 3 + colOffset, accommodationSum);
        writeSafeNumeric(sheet, 16, 3 + colOffset, suppliesCost);
        writeSafeNumeric(sheet, 17, 3 + colOffset, serviceCost);
        writeSafeNumeric(sheet, 18, 3 + colOffset, 0);

        int accNights = (project.getAccommodationNights() != null && project.getAccommodationNights() > 0)
                ? project.getAccommodationNights() : (accommodationSum > 0 ? 1 : 0);
        int rateCol = 8 + colOffset;
        int countCol = 13 + colOffset;
        int daysCol = 17 + colOffset;
        int accDenom = accommodatedCount * accNights;
        if (accDenom > 0 && accommodationSum % accDenom == 0) {
            writeSafeNumeric(sheet, 15, rateCol, accommodationSum / accDenom);
            writeSafeNumeric(sheet, 15, countCol, accommodatedCount);
            writeSafeNumeric(sheet, 15, daysCol, accNights);
        } else {
            clearCell(sheet, 15, rateCol);
            clearCell(sheet, 15, countCol);
            clearCell(sheet, 15, daysCol);
        }

        long total = transportSum + accommodationSum + suppliesCost + serviceCost;
        writeSafeNumeric(sheet, 22, 3 + colOffset, total);

        writeSafeOverwritingStaleTemplate(sheet, 23, 3 + colOffset, project.getScheduleContent());
        applyLeftAlignment(sheet, 23, 3 + colOffset);
        writeSafeOverwritingStaleTemplate(sheet, 30, 3 + colOffset, project.getProjectOutcome());
        applyLeftAlignment(sheet, 30, 3 + colOffset);

        try {
            User activeUser = userSettingService.getActiveUser();
            if (activeUser != null) {
                String responsible = "記入責任者氏名（　" + activeUser.getName()
                        + "　）　　電話番号（　" + activeUser.getFormattedPhoneNumber() + "　）";
                writeSafe(sheet, 36, 0, responsible);
            }
        } catch (Exception e) {
            // ユーザー取得失敗時は空欄のまま
        }
    }

    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportForm25(List<Integer> projectIds, OutputStream outputStream) throws Exception {
        preflightCapacity(projectIds, true, false);
        exportMultiSheet("2-5", SHEET_25, projectIds, outputStream, PrintForm.FORM_25,
                (sheet, project, summary, participants) -> populate25(sheet, project, participants));
    }

    private void populate25(Sheet sheet, Project project, List<ProjectParticipant> participants) {
        // 年度数値 (R3C3, 0-based row=2 col=2)
        if (project.getEventDate() != null) {
            int fy = project.getFiscalYear() != null ? project.getFiscalYear() : project.getEventDate().getYear();
            writeSafeNumeric(sheet, 2, 2, getReiwaYear(fy));
        }
        // Cycle 42: 団体名(D5)は新原本で入力用空欄になったため固定表記を復元する
        writeSafe(sheet, 4, 3, IDENTITY_ORG_NAME_SHORT);

        // 宿泊あり判定: 画面の「宿泊あり」チェックを基準にする
        boolean hasAccommodation = participants.stream().anyMatch(p -> p.getIsAccommodated());

        int accommodationNights = (project.getAccommodationNights() != null && project.getAccommodationNights() > 0)
                ? project.getAccommodationNights() : (hasAccommodation ? 1 : 0);
        int nightCols = Math.min(accommodationNights, 3);

        // 事業実施日: 令和X年Y月Z日 / 宿泊あり: ～W日 (R6C3, 0-based row=5 col=2)
        if (project.getEventDate() != null) {
            String eventDateText = formatJapaneseDate(project.getEventDate());
            if (hasAccommodation && accommodationNights > 0) {
                LocalDate endDate = project.getEventDate().plusDays(accommodationNights);
                if (endDate.getMonthValue() == project.getEventDate().getMonthValue()) {
                    eventDateText += "～" + endDate.getDayOfMonth() + "日";
                } else {
                    eventDateText += "～" + endDate.getMonthValue() + "月" + endDate.getDayOfMonth() + "日";
                }
            }
            writeSafe(sheet, 5, 2, eventDateText);
        }

        // 宿泊対象者ヘッダー（最大3泊分）。未使用列はクリア
        for (int n = 0; n < 3; n++) {
            if (n < nightCols && hasAccommodation && project.getEventDate() != null) {
                LocalDate stayDate = project.getEventDate().plusDays(n);
                writeSafe(sheet, 7, 7 + n, stayDate.getMonthValue() + "月" + stayDate.getDayOfMonth() + "日");
            } else {
                clearCell(sheet, 7, 7 + n);
            }
        }

        int startRow = 8;
        int lastRow = 35;
        for (int i = 0; i < participants.size(); i++) {
            ProjectParticipant p = participants.get(i);
            int r = startRow + i;
            writeSafe(sheet, r, 1, p.getMemberRole());
            writeSafe(sheet, r, 3, p.getMemberName());
            if (p.getMemberAge() != null) writeSafeNumeric(sheet, r, 6, p.getMemberAge());
            else clearCell(sheet, r, 6);
            // 宿泊チェック済み参加者に〇（各泊分の列へ）
            boolean accommodated = p.getIsAccommodated();
            for (int n = 0; n < nightCols; n++) {
                writeSafe(sheet, r, 7 + n, accommodated ? "〇" : "");
            }
            for (int n = nightCols; n < 3; n++) {
                clearCell(sheet, r, 7 + n);
            }
        }
        // 参加者が存在しない行は表全体（Col B〜J: index1〜9）が仕様上空欄のため、
        // 個別列だけでなく範囲全体を値クリアし、結合の裏に残る原本ダミー値(936等)も駆逐する。
        // 参加者ありの行は上のループで各列を明示的に書込むため、ここでは一切触れない（Cycle 20 Dex P2指示）。
        for (int r = startRow + participants.size(); r <= lastRow; r++) {
            clearCellRangeValues(sheet, r, r, 1, 9);
        }

        // 記入責任者氏名・電話番号 (R37C1, 0-based row=36 col=0)
        try {
            User activeUser = userSettingService.getActiveUser();
            if (activeUser != null) {
                String line = "記入責任者氏名（　" + activeUser.getName()
                        + "　）　電話番号（　" + activeUser.getFormattedPhoneNumber() + "　）";
                writeSafe(sheet, 36, 0, line);
            } else {
                writeSafe(sheet, 36, 0, "");
            }
        } catch (Exception e) {
            // ignore
        }
    }

    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportForm26(List<Integer> projectIds, OutputStream outputStream) throws Exception {
        preflightCapacity(projectIds, false, true);
        // Dex(P4) NG-1: 高速代のみ(燃料0円)の参加者を様式2-6にどう記載するかが未確定なため、
        // 未確定の間は様式2-6単独出力も安全停止する（様式2-4等と同じpreflightTollConfirmationを適用）。
        preflightTollConfirmation(projectIds);
        // Dex(P4) NG-9: さらに、CONFIRMED済みでも「高速代のみ(燃料・宿泊・雑費すべて0円)」の参加者が
        // いれば、hasAnyCost()基準で黙って対象から除外されてしまうため、ここでも安全停止する。
        preflightTollOnlyParticipants(projectIds);
        exportMultiSheet("2-6", SHEET_26, projectIds, outputStream, PrintForm.FORM_26,
                (sheet, project, summary, participants) -> populate26(sheet, project, participants));
    }

    /**
     * Cycle 38 Stage2新原本: 従来の「交通費・宿泊費・雑費」3列構成から「旅費（＝交通費のみ。
     * 宿泊費は合算しない）・謝金（値を書き込まず常に空欄。必要時は出力後のExcelへ手入力）」の
     * 2列構成へ変更（Kazumax確定仕様）。宿泊費(accommodationCost)は様式2-4側の集計へ引き続き
     * 反映されるため、ここで単に個人別内訳から外れるだけでデータは失われない。個人雑費
     * (miscellaneousCost)は新原本に対応欄がなく、preflightCapacity()で1円以上あれば出力自体を
     * 事前に安全停止するため、ここへ到達する時点では常に0のはずだが、念のため書き込まない。
     */
    private void populate26(Sheet sheet, Project project, List<ProjectParticipant> allParticipants) {
        // 年度数値 (R3C10, 0-based row=2 col=9)
        if (project.getEventDate() != null) {
            int fy = project.getFiscalYear() != null ? project.getFiscalYear() : project.getEventDate().getYear();
            writeSafeNumeric(sheet, 2, 9, getReiwaYear(fy));
        }
        // Cycle 42: 団体名(G5)は新原本で入力用空欄になったため固定表記を復元する
        writeSafe(sheet, 4, 6, IDENTITY_ORG_NAME_FULL);

        // 2-6 は交通費か宿泊費か雑費が1円以上の人のみ（preflightCapacityのhasAnyCostと同一基準）
        List<ProjectParticipant> validParticipants = new ArrayList<>();
        for (ProjectParticipant p : allParticipants) {
            if (hasAnyCost(p)) {
                validParticipants.add(p);
            }
        }

        final int startRow = 9;
        final int block = 3;
        final int maxSlots = 10;

        int totalTransport = 0;

        for (int i = 0; i < validParticipants.size() && i < maxSlots; i++) {
            ProjectParticipant p = validParticipants.get(i);
            int r = startRow + (i * block);
            Expense e = p.getExpense();

            // 3行結合ブロックのうち、名前・期日・金額・受領日は結合の先頭行(r)だけが書込対象。
            // r+1/r+2は結合の裏に隠れる非表示セルだが、原本テンプレートのダミー値が残る可能性があるため、
            // 実際に書き込む列(2,9,19,23,27)に限定してブロック全高(r〜r+2)を値クリアする。
            // 23列(謝金)は値を書き込まないが、原本の残存値を残さないようクリア対象には含める。
            // Dex(P2)指示によりB:AHの一括blank化は不採用。書込列以外には一切触れない。
            clearColumnsAcrossRows(sheet, r, r + 2, 2, 9, 19, 23, 27);
            writeSafe(sheet, r, 2, p.getMemberName());

            // 期日: M/d 形式（Cycle 27: 活動日を唯一の正とする。個別expenseDateは参照しない）
            LocalDate expDate = project.getEventDate();
            writeSafe(sheet, r, 9, formatMonthDay(expDate));

            String method = (e != null) ? e.getTransportMethod() : null;
            Integer distKm = (e != null) ? e.getTransportDistanceKm() : null;

            String route = (e != null && e.getTransportRoute() != null) ? e.getTransportRoute() : "";
            // 交通手段を上段、区間を下段に分割表示（N:S x 上2行=手段、下1行=区間）
            writeSplitTransportText(sheet, r, buildMethodLabel(method, distKm), route);

            int tc = (e != null) ? nz(e.getTransportCost()) : 0;
            writeSafeNumeric(sheet, r, 19, tc); // 旅費（交通費のみ）
            // 23列(謝金)は常に空欄のまま（上のclearColumnsAcrossRowsで既にクリア済み）

            totalTransport += tc;

            // 受領日: M/d 形式（Cycle 27: 活動日を唯一の正とする。個別receiptDateは参照しない）
            // Cycle 38 Stage2: 新原本は受領日の列位置が旧col31→col27へ変更されている。
            LocalDate receiptDate = project.getEventDate();
            writeSafe(sheet, r, 27, formatMonthDay(receiptDate));
        }

        // 余り行のクリア (交通欄も3行結合に統一して空文字で上書き)
        for (int i = validParticipants.size(); i < maxSlots; i++) {
            int r = startRow + (i * block);
            clearColumnsAcrossRows(sheet, r, r + 2, 2, 9, 19, 23, 27);
            writeSplitTransportText(sheet, r, "", "");
        }

        // 合計金額の強制上書き。新原本は旅費合計(col19)・謝金合計(col23、常に0)・
        // 旅費合計(=T40+X40, col33=AH)の構成（0-based row=39）。
        writeSafeNumeric(sheet, 39, 19, totalTransport);
        writeSafeNumeric(sheet, 39, 23, 0);
        writeSafeNumeric(sheet, 39, 33, totalTransport);

        // 作成者名 (R7C25, 0-based row=6 col=24。新原本で旧col28→col24へ変更)
        // 記入責任者氏名 (R41C1, 0-based row=40 col=0) と 電話番号 (R41C24, 0-based row=40 col=23。
        // 新原本で旧col27→col23へ変更)
        try {
            User activeUser = userSettingService.getActiveUser();
            if (activeUser != null) {
                writeSafe(sheet, 6, 24, "作成者名（　" + activeUser.getName() + "　　）");
                writeSafe(sheet, 40, 0, "記入責任者氏名(　" + activeUser.getName() + "　　)");
                writeSafe(sheet, 40, 23, "電話番号(" + activeUser.getFormattedPhoneNumber() + "　)");
            } else {
                writeSafe(sheet, 6, 24, "作成者名（　　）");
                writeSafe(sheet, 40, 0, "記入責任者氏名(　　)");
                writeSafe(sheet, 40, 23, "電話番号(　)");
            }
        } catch (Exception e) {
            // ignore
        }
    }

    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportForm22Summary(List<Integer> projectIds, OutputStream outputStream) throws Exception {
        // Cycle 38 Stage2: この経路はExportControllerのneed24判定に含まれず個別ガードされていないため、
        // ここで最終防御する（新原本は旅行雑費・駐車料の欄がないため）。
        preflightAnnualFormCompatibility(projectIds);
        // Cycle 46判断C: 様式2-2(legacy単独出力)も燃料代＋有料道路代を合算するため同様に停止する。
        preflightTollConfirmation(projectIds);
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet22 = workbook.getSheet(SHEET_22);
            if (sheet22 != null) {
                populate22Summary(sheet22, projectIds);
            }

            for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--) {
                if (!workbook.getSheetName(i).equals(SHEET_22)) {
                    workbook.removeSheetAt(i);
                }
            }

            workbook.write(outputStream);
        }
    }

    /**
     * Cycle 38 Stage2: legacy単独出力 /export?exportType=2-2（選手強化費のみの決算集計、様式2-2-1と
     * 同一シートSHEET_22を対象）。新原本は旅行雑費・駐車料の欄がなくなり、費目行が
     * 交通費/宿泊費/使用料賃借料/報償費/需用費/役務費/対象外経費の7項目・行15/17/19/21/23/25/27へ
     * 整理された（writeTraining221と同じ行番号）。このメソッドはこの経路専用にpreflightAnnualFormCompatibility
     * を通していないため、呼び出し元(exportForm22Summary)が旅行雑費・駐車料のある活動を渡さないことを
     * 前提とする。
     */
    private void populate22Summary(Sheet sheet22, List<Integer> projectIds) {
        long[] catRental = new long[4];
        long[] catSupplies = new long[4];
        long[] catCompensation = new long[4];
        long[] catService = new long[4];
        long[] catTransport = new long[4];
        long[] catAccommodation = new long[4];

        long totalRental = 0, totalSupplies = 0, totalCompensation = 0, totalService = 0;
        long totalTransport = 0, totalAccommodation = 0;

        for (int id : projectIds) {
            Project p = projectMapper.findById(id);
            if (p == null) continue;

            String cat = p.getTargetCategory();
            int catIdx = -1;
            if ("成年男子".equals(cat)) catIdx = 0;
            else if ("少年男子".equals(cat)) catIdx = 1;
            else if ("成年女子".equals(cat)) catIdx = 2;
            else if ("少年女子".equals(cat)) catIdx = 3;

            ProjectSummaryExpense sum = summaryMapper.findByProjectId(id);
            List<ProjectParticipant> parts = getLoadedParticipants(id);

            long pRental = 0, pSupplies = 0, pComp = 0, pServ = 0;
            if (sum != null) {
                pRental = nz(sum.getRentalCost());
                pSupplies = nz(sum.getSuppliesCost());
                pComp = nz(sum.getCompensationCost());
                pServ = nz(sum.getServiceCost());
            }

            long pTrans = 0, pAccom = 0;
            for (ProjectParticipant part : parts) {
                if (part.getExpense() != null) {
                    // Cycle 46: 様式2-2（legacy単独出力）も燃料代＋有料道路代を1回だけ合算する。
                    pTrans += totalTransportCost(part.getExpense());
                    pAccom += nz(part.getExpense().getAccommodationCost());
                }
            }

            totalRental += pRental;
            totalSupplies += pSupplies;
            totalCompensation += pComp;
            totalService += pServ;
            totalTransport += pTrans;
            totalAccommodation += pAccom;

            if (catIdx >= 0) {
                catRental[catIdx] += pRental;
                catSupplies[catIdx] += pSupplies;
                catCompensation[catIdx] += pComp;
                catService[catIdx] += pServ;
                catTransport[catIdx] += pTrans;
                catAccommodation[catIdx] += pAccom;
            }
        }

        // 年度 (R2C8, 0-based row=1 col=7) - 先頭プロジェクトから令和年度を計算
        if (!projectIds.isEmpty()) {
            Project first = projectMapper.findById(projectIds.get(0));
            if (first != null && first.getEventDate() != null) {
                int fy = first.getFiscalYear() != null ? first.getFiscalYear() : first.getEventDate().getYear();
                writeSafeNumeric(sheet22, 1, 7, getReiwaYear(fy));
            }
        }

        // 1. ダミー数値をクリア (Rows 15,17,19,21,23,25,27 とその+1行の Cols 18, 31 をクリア)
        int[] itemRows = {15, 17, 19, 21, 23, 25, 27};
        for (int r : itemRows) {
            writeSafe(sheet22, r, 18, ""); // 成年男子
            writeSafe(sheet22, r + 1, 18, ""); // 少年男子
            writeSafe(sheet22, r, 31, ""); // 成年女子
            writeSafe(sheet22, r + 1, 31, ""); // 少年女子
        }

        // 2. 決算額（全合計）の書き込み (Col J = 9)
        writeSafeNumeric(sheet22, 15, 9, totalTransport);
        writeSafeNumeric(sheet22, 17, 9, totalAccommodation);
        writeSafeNumeric(sheet22, 19, 9, totalRental);       // 使用料賃借料
        writeSafeNumeric(sheet22, 21, 9, totalCompensation); // 報償費
        writeSafeNumeric(sheet22, 23, 9, totalSupplies);     // 需用費
        writeSafeNumeric(sheet22, 25, 9, totalService);      // 役務費
        writeSafeNumeric(sheet22, 27, 9, 0L);                // 対象外経費: DB項目なし

        // 3. 内訳（カテゴリ別合計）の書き込み
        for (int i = 0; i < 4; i++) {
            int col = (i == 0 || i == 1) ? 18 : 31;
            int offset = (i == 1 || i == 3) ? 1 : 0;

            // 決算額が0になる項目は空白にした方が綺麗なので、0より大きい場合のみ出力する
            if (catTransport[i] > 0) writeSafeNumeric(sheet22, 15 + offset, col, catTransport[i]);
            if (catAccommodation[i] > 0) writeSafeNumeric(sheet22, 17 + offset, col, catAccommodation[i]);
            if (catRental[i] > 0) writeSafeNumeric(sheet22, 19 + offset, col, catRental[i]);
            if (catCompensation[i] > 0) writeSafeNumeric(sheet22, 21 + offset, col, catCompensation[i]);
            if (catSupplies[i] > 0) writeSafeNumeric(sheet22, 23 + offset, col, catSupplies[i]);
            if (catService[i] > 0) writeSafeNumeric(sheet22, 25 + offset, col, catService[i]);
        }
    }

    // ===== シート名生成ヘルパー =====

    /** budgetTypeId → 補助金区分ラベル（ActivityController#budgetLabel と対応） */
    private String budgetTypeLabel(Integer budgetTypeId) {
        if (budgetTypeId == null) return "未設定";
        switch (budgetTypeId) {
            case 1: return "選手強化費";
            case 2: return "トップチーム活用事業";
            case 3: return "ふるさと選手活動支援";
            default: return "その他";
        }
    }

    /** targetCategory → ソート順（成年男子→1, 成年女子→2, 少年男子→3, 少年女子→4） */
    private int categoryOrder(String category) {
        if (category == null) return 99;
        switch (category) {
            case "成年男子": return 1;
            case "成年女子": return 2;
            case "少年男子": return 3;
            case "少年女子": return 4;
            default: return 5;
        }
    }

    /** Excelシート名禁止文字（/\?*[]:）を _ に置換 */
    private String sanitizeSheetName(String name) {
        return name.replaceAll("[/\\\\?*\\[\\]:]", "_");
    }

    /** 1→①, 2→②, ..., 10→⑩, それ以上は (n) */
    private String circledNumber(int n) {
        String[] circles = {"①","②","③","④","⑤","⑥","⑦","⑧","⑨","⑩"};
        return (n >= 1 && n <= circles.length) ? circles[n - 1] : "(" + n + ")";
    }

    // ===== Cycle 32: 印刷設定の共通復元 =====

    /** 2-4/2-5/2-6のうちどの様式向けの印刷設定を復元するかを表す */
    private enum PrintForm { FORM_24, FORM_25, FORM_26, FORM_27 }

    /**
     * Workbook.cloneSheet() 後の生成シートには印刷範囲（_xlnm.Print_Area定義名）が
     * 新シートへ引き継がれないため、clone直後・値や図形を操作する前に必ず呼び、
     * 印刷範囲・用紙(A4)・向き(縦)・倍率・fitToPageを明示的に復元する。原本参照・変更は行わない。
     * Cycle 38 Stage2: 印刷範囲・倍率は新原本(①宮崎国スポ強化戦略プロジェクト.xlsx)の実ファイルに
     * 保存されている値をそのまま採用した（2-4=A1:AK46/84%、2-6=A1:AN53/92%。openpyxlで
     * page_setup.scale/print_areaを直接確認済み）。
     */
    private void applyPrintSettings(Sheet sheet, PrintForm form) {
        Workbook wb = sheet.getWorkbook();
        int sheetIndex = wb.getSheetIndex(sheet);
        org.apache.poi.ss.usermodel.PrintSetup printSetup = sheet.getPrintSetup();
        printSetup.setPaperSize(org.apache.poi.ss.usermodel.PrintSetup.A4_PAPERSIZE);
        printSetup.setLandscape(false);
        sheet.setFitToPage(false);
        switch (form) {
            case FORM_24:
                wb.setPrintArea(sheetIndex, "A1:AK46");
                printSetup.setScale((short) 84);
                break;
            case FORM_25:
                wb.setPrintArea(sheetIndex, "A1:J40");
                // 倍率は原本どおり指定しない（Dex P2指示）
                break;
            case FORM_26:
                wb.setPrintArea(sheetIndex, "A1:AN53");
                printSetup.setScale((short) 92);
                break;
            case FORM_27:
                wb.setPrintArea(sheetIndex, "A1:J27");
                // 倍率は原本どおり指定しない。値の書込みも一切行わない（空欄のまま複製するだけ）。
                break;
        }
    }

    // ===== Cycle 32: 様式2-4テンプレート外側の未使用楕円削除 =====

    /**
     * 様式2-4テンプレートの印刷範囲(Cycle 38 Stage2新原本ではA1:AK46)の外側、AL〜AN列
     * (0-based col 37-39)・Excel 11〜18行(0-based row 10-17)に残る、活動名・対象区分の選択には
     * 使われていない未使用の楕円図形だけを削除する。既存のpruneTemplateEllipses24Side（印刷範囲内の
     * 選択丸ロジック、colOffset+4〜17／21〜34が対象）とは対象範囲・目的が異なる別関数。
     * 現行原本では8個の削除を想定し、想定を超えて削除される場合は誤爆防止のため出力を止める。
     */
    private void pruneStrayEllipses24(Sheet sheet) {
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) return;
        org.apache.poi.xssf.usermodel.XSSFSheet xssfSheet = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        org.apache.poi.xssf.usermodel.XSSFDrawing drawing = xssfSheet.getDrawingPatriarch();
        if (drawing == null) return;

        org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTDrawing ctd = drawing.getCTDrawing();
        int removed = 0;
        for (int i = ctd.sizeOfTwoCellAnchorArray() - 1; i >= 0; i--) {
            org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor anchor =
                    ctd.getTwoCellAnchorArray(i);
            int col1 = anchor.getFrom().getCol();
            int row1 = anchor.getFrom().getRow();
            if (col1 < 37 || col1 > 39) continue;
            if (row1 < 10 || row1 > 17) continue;
            if (!isEllipseAnchor(anchor)) continue;
            ctd.removeTwoCellAnchor(i);
            removed++;
        }
        if (removed > 8) {
            throw new IllegalStateException("様式2-4テンプレートの想定外図形削除数: " + removed);
        }
    }

    private boolean isEllipseAnchor(org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor anchor) {
        if (!anchor.isSetSp()) return false;
        org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTShape sp = anchor.getSp();
        if (sp == null || sp.getSpPr() == null) return false;
        org.openxmlformats.schemas.drawingml.x2006.main.CTShapeProperties spPr = sp.getSpPr();
        if (!spPr.isSetPrstGeom()) return false;
        org.openxmlformats.schemas.drawingml.x2006.main.CTPresetGeometry2D prstGeom = spPr.getPrstGeom();
        return prstGeom.getPrst() != null
                && prstGeom.getPrst().intValue() == org.openxmlformats.schemas.drawingml.x2006.main.STShapeType.INT_ELLIPSE;
    }

    // ===== Cycle 32: 様式2-5/2-6の人数上限を出力前に安全停止する read-only preflight =====

    private static final int FORM25_MAX_PARTICIPANTS = 28;
    private static final int FORM26_MAX_COST_PARTICIPANTS = 10;

    /** 出力を始める前に安全停止するための固定エラーコード付き例外。活動名・参加者名は含めない。 */
    public static class ExcelCapacityExceededException extends RuntimeException {
        private final String code;
        public ExcelCapacityExceededException(String code) {
            super(code);
            this.code = code;
        }
        public String getCode() { return code; }
    }

    /**
     * Cycle 46: 高速代混入が未確認(LEGACY_UNCONFIRMED)のまま、燃料代＋有料道路代を合算する帳票
     * （様式2-4・2-2-1・2-2・2-3）を出力しようとした場合に安全停止する例外。対象の活動IDのみ保持し、
     * 活動名・参加者名は含めない（Controller側で/activity編集画面へ誘導し、該当活動の編集画面で
     * 個別行ごとの確認を行わせる）。
     */
    public static class UnconfirmedTollDataException extends RuntimeException {
        private final List<Integer> projectIds;
        public UnconfirmedTollDataException(List<Integer> projectIds) {
            super("toll_unconfirmed");
            this.projectIds = projectIds;
        }
        public List<Integer> getProjectIds() { return projectIds; }
    }

    /**
     * Cycle 46判断C／Dex(P4) NG-1・NG-3: 旧データで高速代内訳が不明（自家用車・toll_status≠CONFIRMED、
     * 0円・NULLの交通費も対象に含める）な参加者が1件でも含まれる活動があれば、対象帳票（燃料代のみの
     * 様式2-6を含め、高速のみ・燃料0円の扱いが未確定である以上は安全側で全帳票）の生成前に直ちに
     * 安全停止する。様式2-5（名簿単独出力、金額を一切含まない）のみ対象外。
     * 集約後のExpense（aggregate()の戻り値）に対してisLegacyUnconfirmedToll()を呼び直すと、複数Expense
     * （1参加者1活動の前提が崩れたレガシーデータ）で先頭要素のtransportMethodに判定が引きずられ、
     * 後続要素の未確認が検出できない（Dex P4 NG-3）。aggregate()は各要素を個別に判定した結果を
     * tollStatusへ既に確定しているため、ここではhasUnconfirmedTollStatus()でtollStatusの値だけを見る。
     * DB更新・テンプレート更新は一切行わない読み取り専用の検査。
     */
    public void preflightTollConfirmation(List<Integer> projectIds) {
        if (projectIds == null) return;
        List<Integer> unconfirmed = new ArrayList<>();
        for (int id : projectIds) {
            for (ProjectParticipant part : getLoadedParticipants(id)) {
                if (part.getExpense() != null && part.getExpense().hasUnconfirmedTollStatus()) {
                    unconfirmed.add(id);
                    break;
                }
            }
        }
        if (!unconfirmed.isEmpty()) {
            throw new UnconfirmedTollDataException(unconfirmed);
        }
    }

    /**
     * Dex(P4) NG-9/NG-16是正: 様式2-6(`populate26`)は交通費(`transportCost`、燃料代・公共交通実費)
     * だけを「旅費」として書き込み、有料道路代は一切含めない。対象選定自体は`hasAnyCost()`
     * （交通費＋宿泊費＋個人雑費の合計）で行うため、「燃料代0円・有料道路代は1円以上」の参加者は、
     * 宿泊費や個人雑費が1円でもあれば対象選定には残り（2-6に行として出力され）、交通費欄へ
     * 確定値として「0」が書き込まれてしまう。これは「全費目0円で2-6から丸ごと除外される」
     * NG-9のケースとは別に、2-6へ出力されるが旅費だけが未確認のまま0円確定するケースであり、
     * 宿泊費・個人雑費の有無はこの判定に関係ない（Dex P4 Take3 NG-16: 「宿泊の有無で許可された
     * 根拠はない」）。したがって判定は`hasAnyCost()`に依らず、交通費が0円で有料道路代が1円以上
     * ある参加者（宿泊費・個人雑費の値を問わない）を対象とする。
     * 「0円で記載するか、記載自体をしないか」は利用者（Kazumax）の判断待ちで未確定のため、
     * どちらか一方を推測で実装せず、該当者が1人でもいれば様式2-6を含む全出力を生成前に安全停止する。
     * 呼び出し元は、様式2-6（SHEET_26）を実際に書き出す経路（exportForm26・buildCombinedWorkbook・
     * buildAnnualClosingWorkbook）に限定する。2-6を含まない2-4/2-2/2-2-1/2-3は、交通費内訳へ
     * 燃料代＋有料道路代を1回だけ合算して書き込むため、この欠落は発生せず対象外（過剰停止しない）。
     * DB更新・テンプレート更新は一切行わない読み取り専用の検査。
     */
    public void preflightTollOnlyParticipants(List<Integer> projectIds) {
        if (projectIds == null) return;
        List<Integer> affected = new ArrayList<>();
        for (int id : projectIds) {
            for (ProjectParticipant part : getLoadedParticipants(id)) {
                Expense e = part.getExpense();
                if (e == null) continue;
                if (nz(e.getTransportCost()) == 0 && e.getTollTotal() > 0) {
                    affected.add(id);
                    break;
                }
            }
        }
        if (!affected.isEmpty()) {
            throw new TollOnlyParticipantException(affected);
        }
    }

    /**
     * Dex(P4) NG-9で安全停止する例外。交通費・宿泊費・個人雑費がいずれも0円だが有料道路代だけが
     * 1円以上ある参加者（CONFIRMED・未確認いずれも含む）が様式2-6を含む出力に含まれる場合に投げる。
     * 「0円で記載」「記載しない」のどちらかを無断で決めず、利用者の判断が出るまで出力自体を止める。
     */
    public static class TollOnlyParticipantException extends RuntimeException {
        private final List<Integer> projectIds;
        public TollOnlyParticipantException(List<Integer> projectIds) {
            super("toll_only_participant");
            this.projectIds = projectIds;
        }
        public List<Integer> getProjectIds() { return projectIds; }
    }

    /**
     * 様式2-5(全参加者28名以下)・様式2-6(交通費・宿泊費・個人雑費の合計が1円以上ある参加者10名以下、
     * かつCycle 38 Stage2以降は個人雑費が1円もないこと)の人数上限・費目適合性を、実際の出力ストリームへ
     * 書き込む前に検査する。DB更新・テンプレート更新は行わない。
     * 検査対象のいずれか1件でも超過・不適合があれば直ちに例外を投げ、それ以降の事業・処理は行わない。
     * Controllerからの事前検査だけでなく、本メソッド呼び出し元のservice内部でも同じ基準を使うことで、
     * 検査と実際の出力とで数え方がずれることを防ぐ（populate26と同じhasAnyCost基準を共有）。
     */
    public void preflightCapacity(List<Integer> projectIds, boolean checkForm25, boolean checkForm26) {
        if (projectIds == null) return;
        if (checkForm25) {
            for (int id : projectIds) {
                int count = participantMapper.findByProjectId(id).size();
                if (count > FORM25_MAX_PARTICIPANTS) {
                    throw new ExcelCapacityExceededException(checkForm26 ? "form_capacity" : "form25_capacity");
                }
            }
        }
        if (checkForm26) {
            for (int id : projectIds) {
                int count = countForm26EligibleParticipants(id);
                if (count > FORM26_MAX_COST_PARTICIPANTS) {
                    throw new ExcelCapacityExceededException(checkForm25 ? "form_capacity" : "form26_capacity");
                }
            }
            preflightMiscCostSupported(projectIds);
        }
    }

    /**
     * Cycle 38 Stage2: 新原本の様式2-6は「旅費（交通費のみ）」「謝金（空欄）」の2列構成となり、
     * 個人雑費(miscellaneous_cost)を書き込む欄がない。値を黙って落とさず、対象者がいる場合は
     * 出力そのものを安全停止する。
     * Cycle 39 CCクルー観点B指摘: この検査は従来preflightCapacity(checkForm26=true)経由でしか
     * 呼ばれず、様式2-6を含まない単独の様式2-4出力経路(exportForm24)では一度も実行されていなかった。
     * 様式2-4を書き出すすべての経路で個人雑費の黙殺を防ぐため、独立メソッドとして切り出し、
     * exportForm24からも直接呼び出す。
     */
    public void preflightMiscCostSupported(List<Integer> projectIds) {
        if (projectIds == null) return;
        for (int id : projectIds) {
            boolean hasMisc = getLoadedParticipants(id).stream()
                    .anyMatch(p -> p.getExpense() != null && nz(p.getExpense().getMiscellaneousCost()) > 0);
            if (hasMisc) {
                throw new ExcelCapacityExceededException("form26_misc_unsupported");
            }
        }
    }

    // ===== Cycle 36 F-5 / Cycle 39: 非正式な活動名(コピー等)・未対応区分での様式2-4出力を安全停止する read-only preflight =====

    /**
     * Cycle 39: 区分ごとの正式事業名の許可表。区分2(トップチーム)は専用様式2-4が未実装のため
     * 空集合とし、preflightOfficialProjectNamesで名称に関わらず必ず停止させる
     * （キーが存在しない=許可なし、の意味も兼ねる）。
     */
    private static final Map<Integer, Set<String>> OFFICIAL_PROJECT_NAMES_BY_TYPE = Map.of(
            1, Set.of("強化練習", "遠征試合"),
            3, Set.of("強化練習", "遠征試合", "訪問")
    );

    /**
     * Cycle 39: Controller側（新規保存時の事業名検査）でも同じ許可表を使うための公開アクセサ。
     * ルールをController側で重複定義しない。区分に対応する許可がない場合はnullを返す
     * （区分2や未知区分は許可なし＝様式2-4自体が未対応であることを表す）。
     */
    public static Set<String> officialProjectNamesForType(Integer budgetTypeId) {
        return (budgetTypeId != null) ? OFFICIAL_PROJECT_NAMES_BY_TYPE.get(budgetTypeId) : null;
    }

    /** 様式2-4を含む出力の前に安全停止するための例外。活動データそのものは含めない。 */
    public static class NonOfficialProjectNameException extends RuntimeException {
        public NonOfficialProjectNameException(String message) {
            super(message);
        }
    }

    /**
     * Cycle 39: 区分2(トップチーム)の様式2-4は専用書式が未実装のため、出力ストリームへ書き込む前に
     * 安全停止するための例外。既存データは削除・変換しない。活動データそのものは含めない。
     */
    public static class UnsupportedBudgetTypeFormException extends RuntimeException {
        public UnsupportedBudgetTypeFormException(String message) {
            super(message);
        }
    }

    /**
     * 活動名が、その活動の補助金区分に対応する正式名（区分1=強化練習/遠征試合、区分3=強化練習/
     * 遠征試合/訪問の完全一致）であることを、様式2-4を含む出力ストリームへ書き込む前に検査する。
     * 区分2(トップチーム)は専用様式2-4が未実装のため、名称に関わらず必ず安全停止する。
     * DB更新・テンプレート更新は行わない副作用なしの検査。
     * Controllerからの事前検査だけでなく、exportForm24/buildCombinedWorkbook/年度末生成の各生成経路
     * 内部でも同じ基準を使うことで、legacy経路（Controller側で個別に検査していない旧URL等）でも
     * 不正な○付き/○なしの帳票・未対応区分の誤出力が生成されないようにする。
     */
    public void preflightOfficialProjectNames(List<Integer> projectIds) {
        if (projectIds == null) return;
        for (int id : projectIds) {
            Project p = projectMapper.findById(id);
            Integer bt = (p != null) ? p.getBudgetTypeId() : null;
            String name = (p != null) ? p.getName() : null;
            // Map.of()由来の不変Mapはget(null)でNullPointerExceptionを投げる(HashMapと異なりnullキーを
            // 許容しない)ため、bt==nullを先に弾いてから照会する（Cycle 39 mvn test回帰で発覚）。
            Set<String> allowed = (bt != null) ? OFFICIAL_PROJECT_NAMES_BY_TYPE.get(bt) : null;
            if (allowed == null) {
                // 区分2、または区分1/3以外の未設定・未知区分は、様式2-4の専用書式が
                // 用意されていないため、活動名の適否に関わらず安全停止する。
                throw new UnsupportedBudgetTypeFormException(bt == null ? "(未設定)" : String.valueOf(bt));
            }
            if (name == null || !allowed.contains(name)) {
                throw new NonOfficialProjectNameException(name == null ? "(未設定)" : name);
            }
        }
    }

    // ===== Cycle 37 F-3: 年度末様式(2-2-1)に存在しない費目を、Excel生成前に安全停止する read-only preflight =====

    /** 1件の活動について、年度末様式に書き込む欄がない費目（実際に正数だったものだけ）を表す。金額は含めない。 */
    public static class AnnualFormIncompatibility {
        private final String projectName;
        private final String budgetTypeLabel;
        private final List<String> excessCostLabels;

        public AnnualFormIncompatibility(String projectName, String budgetTypeLabel, List<String> excessCostLabels) {
            this.projectName = projectName;
            this.budgetTypeLabel = budgetTypeLabel;
            this.excessCostLabels = excessCostLabels;
        }

        public String getProjectName() { return projectName; }
        public String getBudgetTypeLabel() { return budgetTypeLabel; }
        public List<String> getExcessCostLabels() { return excessCostLabels; }
    }

    /** 年度末様式に存在しない費目が入力されている場合に、Excel生成前で安全停止するための専用例外。 */
    public static class AnnualFormCompatibilityException extends RuntimeException {
        private final List<AnnualFormIncompatibility> incompatibilities;

        public AnnualFormCompatibilityException(List<AnnualFormIncompatibility> incompatibilities) {
            super("年度末様式に存在しない費目が入力されています");
            this.incompatibilities = incompatibilities;
        }

        public List<AnnualFormIncompatibility> getIncompatibilities() { return incompatibilities; }
    }

    /**
     * 年度末様式2-2-1（および通常出力の様式2-4）には欄がない費目のルールを、実際の書込み欄と
     * ここだけで一致させ、二重定義しない。金額そのものは返さず、正数だった費目名だけを返す
     * （0円・未入力の費目は含めない）。
     *
     * Cycle 38 Stage2: 新原本では区分1(選手強化費)からも旅行雑費・駐車料の欄が消えたため、
     * 区分1にも同じ2費目の安全停止を適用する（区分1では使用料賃借料・報償費は新原本にも
     * 欄があるため引き続き有効な費目であり、除外対象に含めない）。
     */
    private List<String> annualFormExcessCostLabels(Integer budgetTypeId, ProjectSummaryExpense summary, int participantCount) {
        if (summary == null) return Collections.emptyList();
        long travelMisc = (long) nz(summary.getTravelMiscCost()) * participantCount * nz(summary.getTravelMiscDays());
        long parking = nz(summary.getParkingCost());
        long rental = nz(summary.getRentalCost());
        long compensation = nz(summary.getCompensationCost());

        List<String> excess = new ArrayList<>();
        if (budgetTypeId != null && budgetTypeId == 1) {
            if (travelMisc > 0) excess.add("旅行雑費");
            if (parking > 0) excess.add("駐車料金");
        } else if (budgetTypeId != null && budgetTypeId == 2) {
            if (travelMisc > 0) excess.add("旅行雑費");
            if (parking > 0) excess.add("駐車料金");
        } else if (budgetTypeId != null && budgetTypeId == 3) {
            // Cycle 39: ふるさと専用様式2-4には使用料賃借料・報償費・旅行雑費・駐車料のいずれの欄もない。
            if (travelMisc > 0) excess.add("旅行雑費");
            if (rental > 0) excess.add("借用料");
            if (parking > 0) excess.add("駐車料金");
            if (compensation > 0) excess.add("報償費");
        }
        return excess;
    }

    /**
     * 年度末出力（プレビュー・ダウンロードとも）の入口で、Excel生成前に費目の適合性を検査する。
     * DB更新・Excel作成・金額の変更は一切行わない読み取り専用の検査。不適合がある活動をすべて
     * 集めてから一括で例外化する（1件見つけて即停止ではなく、利用者が一度で全件把握できるようにする）。
     */
    public void preflightAnnualFormCompatibility(List<Integer> projectIds) {
        if (projectIds == null) return;
        List<AnnualFormIncompatibility> problems = new ArrayList<>();
        for (int id : projectIds) {
            Project p = projectMapper.findById(id);
            if (p == null) continue;
            Integer bt = p.getBudgetTypeId();
            // Cycle 38 Stage2: 区分1(選手強化費)も新原本では旅行雑費・駐車料の欄がないため検査対象に含める
            if (bt == null || (bt != 1 && bt != 2 && bt != 3)) continue;

            ProjectSummaryExpense summary = summaryMapper.findByProjectId(id);
            int participantCount = getLoadedParticipants(id).size();
            List<String> excess = annualFormExcessCostLabels(bt, summary, participantCount);
            if (!excess.isEmpty()) {
                problems.add(new AnnualFormIncompatibility(p.getName(), budgetTypeLabel(bt), excess));
            }
        }
        if (!problems.isEmpty()) {
            throw new AnnualFormCompatibilityException(problems);
        }
    }

    /** populate26のvalidParticipants判定と同じ基準（hasAnyCost）を検査でも共有する */
    private int countForm26EligibleParticipants(int projectId) {
        List<ProjectParticipant> participants = getLoadedParticipants(projectId);
        int count = 0;
        for (ProjectParticipant p : participants) {
            if (hasAnyCost(p)) count++;
        }
        return count;
    }

    /** 交通費・宿泊費・個人雑費の合計が1円以上あるか（個人雑費のみの参加者も対象に含む） */
    private boolean hasAnyCost(ProjectParticipant p) {
        if (p.getExpense() == null) return false;
        int t = nz(p.getExpense().getTransportCost());
        int a = nz(p.getExpense().getAccommodationCost());
        int m = nz(p.getExpense().getMiscellaneousCost());
        return (t + a + m) > 0;
    }

    // ===== テンプレートシート名 =====
    // Cycle 38 Stage2: 新原本(12シート)へ移行。2-1/2-2/2-2-1×3/2-3は新原本でも同名のため変更なし。
    // 2-4/2-5/2-6は新原本でシート名から丸数字接頭辞・活動区分の副題が外れたため更新し、2-7を新規追加した。
    private static final String SHEET_24 = "様式２－４　事業実施・実績報告書（選手強化費）";
    // Cycle 39: 区分3(ふるさと)専用の様式2-4。選手強化費用のレイアウト・費目・丸とは別物のため、
    // populate24Side（選手強化費用）を流用せず、専用のpopulate24SideFurusatoで書き込む。
    private static final String SHEET_24_FURUSATO = "様式２－４　事業実施・実績報告書（ふるさと）";
    private static final String SHEET_25 = "様式２－５　事業別参加者名簿";
    private static final String SHEET_26 = "様式２－６　事業別領収書１";
    private static final String SHEET_27 = "様式２－７　事業別領収書２";
    private static final String SHEET_22 = "様式２－２－１　事業別決算書（選手強化費）";
    private static final String SHEET_21 = "様式２－１";
    private static final String SHEET_22_OVERVIEW = "様式２－２";
    private static final String SHEET_22_1_TOP = "様式２－２－１　事業別決算書（トップチーム活用)";
    private static final String SHEET_22_1_FURUSATO = "様式２－２－１　事業別決算書（ふるさと）";
    private static final String SHEET_23 = "様式２－３";
    /** NG-41是正: 種別未設定/空の活動をbyTypeCategoryのキーで区別するための表示用ラベル（原本のどの行とも一致しない）。 */
    private static final String UNKNOWN_CATEGORY_LABEL = "(未設定)";
    /**
     * NG-43是正: findCategoryRow()の部分一致フォールバックは、原本セルにふりがな等の表記ゆれが
     * 付与されている既知4区分のみを救済する目的であり、未知種別（null/空/未設定/表記違いの入力ミス等）を
     * 既存の正式行へ部分一致で寄せてはならない（例: 未知種別「男子」が「成年男子」行へ誤って書き込まれる）。
     * 検索対象（category）がこの既知4区分のいずれでもない場合は、常に完全一致のみを試みる。
     */
    private static final Set<String> KNOWN_TARGET_CATEGORIES = Set.of("成年男子", "成年女子", "少年男子", "少年女子");

    /**
     * NG-45是正: buildAnnualClosingWorkbook()内で、preflightForm23Compatibility()直後・
     * populateForm23()が内示額を再読み取りする直前にのみ呼ばれるテスト専用の同期フック。
     * 本番コードパスでは常にデフォルトのno-opのまま変更しない。
     * テストのみが差し替え、別物理トランザクションでの競合コミットをsleepなしで
     * 決定的にこの一点へ挟み込むために使う（Dex(P4) NG-45要求のsnapshot実測）。
     * publicなのはcontroller/serviceパッケージ双方のテストから差し替えるためで、本番コードからの
     * 呼び出しは常にデフォルトのno-opのままであり、この可変性そのものを製品機能として使わない。
     */
    public static Runnable NG_45_TEST_HOOK = () -> { };

    /**
     * NG-44是正（Take3実HTTP検証用）: buildAnnualClosingWorkbook()の冒頭（Service内部の
     * 最終防御preflight群を呼ぶ直前）にのみ呼ばれるテスト専用の同期フック。本番では常にno-op。
     * Controller側の早期preflight（既に完了済み）とService内部の最終防御（これから実行される）の
     * 間に、別物理トランザクションの競合コミットをsleepなしで決定的に挟み込むために使う。
     */
    public static Runnable NG_40_TEST_HOOK = () -> { };

    // ===== Cycle 42: 新原本で入力用空欄化された競技名・団体名の固定表記 =====
    // Cycle 38の新原本移行で、旧原本が固定印字していた競技名・団体名のセルが入力用の空欄に変わった。
    // 旧原本(e8b69e4^:書類.xlsx)の表記をそのまま復元する。全角空白・括弧は変更しない。
    private static final String IDENTITY_SPORT_NAME = "（　アイスホッケー　）競技";
    private static final String IDENTITY_ORG_NAME_SHORT = "アイスホッケー連盟";
    private static final String IDENTITY_ORG_NAME_FULL = "宮崎県アイスホッケー連盟";

    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportAllFormsForProjects(List<Integer> projectIds, OutputStream outputStream) throws Exception {
        buildCombinedWorkbook(projectIds, false, outputStream);
    }

    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportYearlySummary(List<Integer> projectIds, OutputStream outputStream) throws Exception {
        buildCombinedWorkbook(projectIds, true, outputStream);
    }

    private void buildCombinedWorkbook(List<Integer> projectIds, boolean includeSummary22, OutputStream outputStream) throws Exception {
        // F-5: このメソッドは必ず様式2-4を含むため(SHEET_24はテンプレートに常在)、legacy呼び出し元
        // (/activity/export/year 等)を含め、ここで最終防御する。
        preflightOfficialProjectNames(projectIds);
        // Cycle 38 Stage2: 通常出力（組合せ）にも旅行雑費・駐車料の適合性検査を適用する。
        preflightAnnualFormCompatibility(projectIds);
        // Cycle 46判断C: 様式2-4・2-2(含む場合)を含むため、未確認の旧データがあれば停止する。
        preflightTollConfirmation(projectIds);
        // Dex(P4) NG-9: この組合せ出力は様式2-6(SHEET_26)を含むため、高速代のみの参加者がいれば
        // 黙って2-6から除外されないよう、ここでも安全停止する。
        preflightTollOnlyParticipants(projectIds);
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {
            disableFitToPage(workbook, SHEET_26);

            int idx24 = workbook.getSheetIndex(SHEET_24);
            int idx24Furusato = workbook.getSheetIndex(SHEET_24_FURUSATO);
            int idx25 = workbook.getSheetIndex(SHEET_25);
            int idx26 = workbook.getSheetIndex(SHEET_26);
            // Dex(P4) Take6 NG-30是正: Kazumax決定「様式2-7は年度末だけでなく活動ごとの一式にも含める」。
            // 年度末出力(generateActivityFormSheets)と同じく、値は書き込まず空欄のまま複製するだけ。
            int idx27 = workbook.getSheetIndex(SHEET_27);

            // 全プロジェクトをロードして仕様通りにソート
            // 順: 補助金区分ID昇順 → 種別順(成年男子→女子→少年男子→女子) → 活動日昇順 → ID昇順
            List<Project> allProjects = new ArrayList<>();
            for (int id : projectIds) {
                Project p = projectMapper.findById(id);
                if (p != null) allProjects.add(p);
            }
            allProjects.sort(Comparator
                .comparingInt((Project p) -> p.getBudgetTypeId() == null ? 99 : p.getBudgetTypeId())
                .thenComparingInt((Project p) -> categoryOrder(p.getTargetCategory()))
                .thenComparing((Project p) -> p.getEventDate() == null ? LocalDate.of(9999, 12, 31) : p.getEventDate())
                .thenComparingInt((Project p) -> p.getId() == null ? Integer.MAX_VALUE : p.getId()));

            List<Integer> preflightIds = new ArrayList<>();
            for (Project p : allProjects) preflightIds.add(p.getId());
            preflightCapacity(preflightIds, idx25 != -1, idx26 != -1);

            if (includeSummary22) {
                List<Integer> sortedIds = new ArrayList<>();
                for (Project p : allProjects) sortedIds.add(p.getId());
                Sheet sheet22 = workbook.getSheet(SHEET_22);
                if (sheet22 != null) populate22Summary(sheet22, sortedIds);
            }

            // 様式2-4: (budgetTypeId + targetCategory) グループ内でペアリング
            // シート順: 2-4全て → 2-5全て → 2-6全てになるよう2-4を先に生成
            if (idx24 != -1 || idx24Furusato != -1) {
                Map<String, List<Project>> groups24 = new LinkedHashMap<>();
                for (Project p : allProjects) {
                    String key = (p.getBudgetTypeId() == null ? "0" : p.getBudgetTypeId())
                            + "_" + (p.getTargetCategory() == null ? "" : p.getTargetCategory());
                    groups24.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
                }
                for (Map.Entry<String, List<Project>> entry : groups24.entrySet()) {
                    List<Project> gList = entry.getValue();
                    String btLabel = budgetTypeLabel(gList.get(0).getBudgetTypeId());
                    String cat = gList.get(0).getTargetCategory() == null ? "" : gList.get(0).getTargetCategory();
                    renderForm24Group(workbook, idx24, idx24Furusato, gList, btLabel, cat);
                }
            }

            // 様式2-5: ソート済み順に1シートずつ、グループ内連番を付与
            if (idx25 != -1) {
                Map<String, Integer> counter25 = new LinkedHashMap<>();
                for (Project project : allProjects) {
                    String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                            + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                    int num = counter25.merge(key, 1, Integer::sum);
                    String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                    String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                    List<ProjectParticipant> participants = getLoadedParticipants(project.getId());
                    Sheet s = workbook.cloneSheet(idx25);
                    applyPrintSettings(s, PrintForm.FORM_25);
                    String nm = sanitizeSheetName("2-5_" + btLabel + "_" + cat + "_" + circledNumber(num));
                    workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
                    populate25(s, project, participants);
                }
            }

            // 様式2-6: 同様に1シートずつ
            if (idx26 != -1) {
                Map<String, Integer> counter26 = new LinkedHashMap<>();
                for (Project project : allProjects) {
                    String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                            + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                    int num = counter26.merge(key, 1, Integer::sum);
                    String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                    String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                    List<ProjectParticipant> participants = getLoadedParticipants(project.getId());
                    Sheet s = workbook.cloneSheet(idx26);
                    applyPrintSettings(s, PrintForm.FORM_26);
                    String nm = sanitizeSheetName("2-6_" + btLabel + "_" + cat + "_" + circledNumber(num));
                    workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
                    populate26(s, project, participants);
                }
            }

            // Dex(P4) Take6 NG-30是正: 様式2-7（事業別領収書２）を活動ごとの一式出力にも含める。
            // 年度末出力と同じく、活動1件につき1枚、値は書き込まず空欄のまま複製する。
            if (idx27 != -1) {
                Map<String, Integer> counter27 = new LinkedHashMap<>();
                for (Project project : allProjects) {
                    String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                            + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                    int num = counter27.merge(key, 1, Integer::sum);
                    String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                    String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                    Sheet s = workbook.cloneSheet(idx27);
                    applyPrintSettings(s, PrintForm.FORM_27);
                    String nm = sanitizeSheetName("2-7_" + btLabel + "_" + cat + "_" + circledNumber(num));
                    workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
                    // 意図的に populate 呼び出しなし: 空欄のまま複製するだけ。
                }
            }

            // テンプレート原本を削除
            for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--) {
                String name = workbook.getSheetName(i);
                boolean generated = name.startsWith("2-4_") || name.startsWith("2-5_") || name.startsWith("2-6_")
                        || name.startsWith("2-7_");
                boolean keepSummary = includeSummary22 && name.equals(SHEET_22);
                if (!generated && !keepSummary) {
                    workbook.removeSheetAt(i);
                }
            }

            if (workbook.getNumberOfSheets() == 0) {
                workbook.createSheet("データなし");
            }

            workbook.write(outputStream);
        }
    }

    // ===== Cycle 12A: 年度末決算ファイル一括出力 =====

    /**
     * 様式2-1・様式2-2（数式で自動計算）・2-2-1×3区分（選手強化費/トップチーム活用/ふるさと）・
     * 様式2-3（内示額・決算額）と、既存の2-4/2-5/2-6一括出力を1ブックにまとめて出力する。
     * 大容量プレビューはCycle 12C対象のため今回は含めない。
     */
    /** Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。 */
    @Transactional(readOnly = true)
    public void exportAnnualClosingBook(int year, List<Integer> projectIds, OutputStream outputStream) throws Exception {
        exportAnnualClosingBook(year, projectIds, null, outputStream);
    }

    /**
     * Cycle 12C: 提出情報（提出日・団体名・代表者）を画面から指定して出力する版。
     * submissionInfoがnullの場合は従来通り（実行時点の日付、団体名/代表者はテンプレート値のまま）。
     * Dex(P4) Take5 NG-23是正: preflightと実際の帳票データの同一スナップショット保証。
     */
    @Transactional(readOnly = true)
    public void exportAnnualClosingBook(int year, List<Integer> projectIds, AnnualSubmissionInfo submissionInfo, OutputStream outputStream) throws Exception {
        AnnualBuildResult result = buildAnnualClosingWorkbook(year, projectIds, submissionInfo);
        try (Workbook workbook = result.workbook) {
            workbook.write(outputStream);
        }
    }

    /**
     * Cycle 12C: 年度末出力のプレビュー用データを構築する。Excel出力（buildAnnualClosingWorkbook）と
     * 完全に同じビルド処理を通すため、プレビューと実際の出力で数値が食い違うことはない。
     * NG-39是正(F4): このpublicメソッド自身を@Transactional(readOnly=true)化し、Controller側の
     * preflightForm23Compatibility呼び出しとは別トランザクションになる点は既存の他preflight群と
     * 同じ許容された窓だが、本メソッド内部（preflight相当の判定〜Excel生成）は単一スナップショットで
     * 実行されるようにする（従来はダウンロード経路のexportAnnualClosingBookのみ@Transactionalだった）。
     */
    @Transactional(readOnly = true)
    public AnnualPreviewData buildAnnualPreview(int year, List<Integer> projectIds, AnnualSubmissionInfo submissionInfo) throws Exception {
        AnnualBuildResult result = buildAnnualClosingWorkbook(year, projectIds, submissionInfo);
        result.workbook.close();
        return result.preview;
    }

    private static class AnnualBuildResult {
        final Workbook workbook;
        final AnnualPreviewData preview;
        AnnualBuildResult(Workbook workbook, AnnualPreviewData preview) {
            this.workbook = workbook;
            this.preview = preview;
        }
    }

    private AnnualBuildResult buildAnnualClosingWorkbook(int year, List<Integer> projectIds, AnnualSubmissionInfo submissionInfo) throws Exception {
        // NG-44是正（Take3実HTTP検証用）: Controller側の早期preflightが完了した直後・Service内部の
        // 最終防御群が始まる直前の一点。本番では常にno-op。
        NG_40_TEST_HOOK.run();
        // F-5: 年度末ブックは必ず様式2-4を含むため、buildAnnualPreview/exportAnnualClosingBookの
        // どちらの呼び出し経路でも、ここで最終防御する。
        preflightOfficialProjectNames(projectIds);
        // Cycle 37 F-3: 年度末様式2-2-1に書き込む欄がない費目も、同様にここで最終防御する。
        // Controller側のpreflightAnnualFormCompatibility()より後に必ず通るため、legacy経路や
        // 直接Service呼び出し時でも広いIllegalStateExceptionではなく専用例外で安全停止する。
        preflightAnnualFormCompatibility(projectIds);
        // Cycle 46判断C: 年度末2-2-1/2-2/2-3も燃料代＋有料道路代を合算するため同様に停止する。
        preflightTollConfirmation(projectIds);
        // Dex(P4) NG-9: 年度末ブックも様式2-6(SHEET_26)を含むため、高速代のみの参加者がいれば
        // 黙って2-6から除外されないよう、ここでも安全停止する。
        preflightTollOnlyParticipants(projectIds);
        // NG-39是正: 様式2-3（区分1の未知種別・区分3の例示行のみ）も、他のpreflightと同じ位置・同じ
        // 最終防御として検査する。Controller側のpreflightForm23Compatibility()より後に必ず通るため、
        // legacy経路や直接Service呼び出し時でも未捕捉の例外ではなく専用例外で安全停止する。
        preflightForm23Compatibility(year, projectIds);
        // NG-45是正: ここから先（populateForm23が内示額をbuildAllocatedByKey()で再度読み取る箇所）までは
        // 本メソッド1回の呼び出し内で、上のpreflightと同じ@Transactional(readOnly=true)トランザクション内に
        // とどまる。この一点にのみ、公開入口(buildAnnualPreview/exportAnnualClosingBook)の「検査直後・
        // 2回目の読み取り（生成）前」のタイミングを、sleepなしで決定的に同期するためのテスト専用フックを置く。
        // 本番では常にno-op（NG_45_TEST_HOOKはデフォルトで何もしない）。
        NG_45_TEST_HOOK.run();
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        Workbook workbook;
        try (InputStream is = resource.getInputStream()) {
            workbook = WorkbookFactory.create(is);
        }
        // Cycle 35 P2差し戻し: 年度末6シート（様式2-1/2-2/2-2-1×3/2-3）は書類.xlsxを読み込んだ時点で
        // 既に原本そのもののシート（クローンではない）であり、原本の印刷設定（scale/fitToPage/
        // 印刷範囲等）をそのまま保持している。Cycle 33〜34で「横幅1ページ固定」を目的に
        // disableFitToPage+applyAnnualBasePrintSettingsによる一律上書きを行っていたが、これが
        // 原本の正しい設定（例: 様式2-2は複数ページ相当の縦長帳票）を破壊し、Kazumax実機で
        // 様式2-2が1ページに収まらない不具合の原因となっていた。原本設定を変更しない（何もしない）
        // ことが最小かつ最も正確な復元であるため、一律上書きは完全に撤廃した。
        Sheet sheet22Overview = workbook.getSheet(SHEET_22_OVERVIEW);
        if (sheet22Overview != null) hideAnnualAuxiliaryColumns(sheet22Overview);

        AnnualPreviewData preview = new AnnualPreviewData();

        List<Project> allProjects = new ArrayList<>();
        for (int id : projectIds) {
            Project p = projectMapper.findById(id);
            if (p != null) allProjects.add(p);
        }
        sortProjectsForExport(allProjects);

        Sheet sheet21 = workbook.getSheet(SHEET_21);
        if (sheet21 != null) populateForm21(sheet21, year, submissionInfo, preview.getForm21());

        Map<String, CostTotals> byTypeCategory = populateAnnual221(workbook, allProjects, preview, year);
        populateBudgetAllocationIncome(workbook, year);

        Sheet sheet23 = workbook.getSheet(SHEET_23);
        if (sheet23 != null) {
            populateForm23(sheet23, year, byTypeCategory, preview.getForm23());
            hideAnnualAuxiliaryColumns(sheet23);
        }

        int idx24 = workbook.getSheetIndex(SHEET_24);
        int idx24Furusato = workbook.getSheetIndex(SHEET_24_FURUSATO);
        int idx25 = workbook.getSheetIndex(SHEET_25);
        int idx26 = workbook.getSheetIndex(SHEET_26);
        int idx27 = workbook.getSheetIndex(SHEET_27);
        List<Integer> preflightIds = new ArrayList<>();
        for (Project p : allProjects) preflightIds.add(p.getId());
        preflightCapacity(preflightIds, idx25 != -1, idx26 != -1);
        generateActivityFormSheets(workbook, allProjects, idx24, idx24Furusato, idx25, idx26, idx27);

        for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = workbook.getSheetName(i);
            boolean generated = name.startsWith("2-4_") || name.startsWith("2-5_") || name.startsWith("2-6_")
                    || name.startsWith("2-7_");
            boolean keepBase = name.equals(SHEET_21) || name.equals(SHEET_22_OVERVIEW)
                    || name.equals(SHEET_22) || name.equals(SHEET_22_1_TOP) || name.equals(SHEET_22_1_FURUSATO)
                    || name.equals(SHEET_23);
            if (!generated && !keepBase) {
                workbook.removeSheetAt(i);
            }
        }

        evaluateFormulasAndRecalculate(workbook);
        return new AnnualBuildResult(workbook, preview);
    }

    /** buildCombinedWorkbook等と同じソート順（補助金区分→種別→活動日→ID）を適用する */
    private void sortProjectsForExport(List<Project> projects) {
        projects.sort(Comparator
            .comparingInt((Project p) -> p.getBudgetTypeId() == null ? 99 : p.getBudgetTypeId())
            .thenComparingInt((Project p) -> categoryOrder(p.getTargetCategory()))
            .thenComparing((Project p) -> p.getEventDate() == null ? LocalDate.of(9999, 12, 31) : p.getEventDate())
            .thenComparingInt((Project p) -> p.getId() == null ? Integer.MAX_VALUE : p.getId()));
    }

    /**
     * 様式2-1に提出日・対象年度・団体名/代表者・担当者(AA42)/TEL(AA43)を書き込む。
     * submissionInfoが指定されていれば画面入力値を使い、なければ従来通り実行時点の日付とテンプレート値を使う
     * （12Aの `/activity/export/annual` はsubmissionInfo=nullで呼ばれるため、挙動は変えない）。
     * FAX/E-mail(AA44-45)は、DBに対応するデータ源が存在しないため引き続きテンプレートの既存値のまま。
     */
    private void populateForm21(Sheet sheet, int year, AnnualSubmissionInfo submissionInfo, Form21Preview previewOut) {
        int submitYear, submitMonth, submitDay;
        if (submissionInfo != null && submissionInfo.getSubmitYear() != null
                && submissionInfo.getSubmitMonth() != null && submissionInfo.getSubmitDay() != null) {
            submitYear = submissionInfo.getSubmitYear();
            submitMonth = submissionInfo.getSubmitMonth();
            submitDay = submissionInfo.getSubmitDay();
        } else {
            LocalDate today = LocalDate.now();
            submitYear = getReiwaYear(today.getYear());
            submitMonth = today.getMonthValue();
            submitDay = today.getDayOfMonth();
        }
        writeSafeNumeric(sheet, 2, 28, submitYear);  // AC3: 提出日(年)
        writeSafeNumeric(sheet, 2, 32, submitMonth); // AG3: 提出日(月)
        writeSafeNumeric(sheet, 2, 36, submitDay);   // AK3: 提出日(日)
        writeSafeNumeric(sheet, 14, 4, getReiwaYear(year)); // E15: 対象年度（選択年度を必ず反映）

        if (submissionInfo != null && submissionInfo.getOrganizationNamePart1() != null) {
            writeSafe(sheet, 8, 27, submissionInfo.getOrganizationNamePart1());  // AB9
        }
        if (submissionInfo != null && submissionInfo.getOrganizationNamePart2() != null) {
            writeSafe(sheet, 8, 34, submissionInfo.getOrganizationNamePart2());  // AI9
        }
        if (submissionInfo != null && submissionInfo.getRepresentativeTitleAndName() != null) {
            writeSafe(sheet, 10, 27, submissionInfo.getRepresentativeTitleAndName()); // AB11
        }

        previewOut.setSubmitYear(submitYear);
        previewOut.setSubmitMonth(submitMonth);
        previewOut.setSubmitDay(submitDay);
        previewOut.setFiscalYearReiwa(getReiwaYear(year));
        previewOut.setOrganizationNamePart1(getCellString(sheet, 8, 27));
        previewOut.setOrganizationNamePart2(getCellString(sheet, 8, 34));
        previewOut.setRepresentativeTitleAndName(getCellString(sheet, 10, 27));

        try {
            User activeUser = userSettingService.getActiveUser();
            if (activeUser != null) {
                writeSafe(sheet, 41, 26, activeUser.getName());                  // AA42: 担当者
                writeSafe(sheet, 42, 26, activeUser.getFormattedPhoneNumber());  // AA43: TEL
            }
        } catch (Exception e) {
            // ユーザー取得失敗時はテンプレート値のまま
        }
        previewOut.setContactName(getCellString(sheet, 41, 26));
        previewOut.setContactTel(getCellString(sheet, 42, 26));
        previewOut.setContactFax(getCellString(sheet, 43, 26));
        previewOut.setContactEmail(getCellString(sheet, 44, 26));
    }

    /** 区分別（選手強化費/トップチーム/ふるさと）の費目集計値 */
    private static class CostTotals {
        long transport, accommodation, travelMisc, parking, rental, compensation, supplies, service;

        long total() {
            return transport + accommodation + travelMisc + parking + rental + compensation + supplies + service;
        }
    }

    // ===== Cycle 12C: プレビュー用データ構造（Excel出力と同じ集計結果を参照する） =====

    /** 年度末出力の提出情報（画面から入力）。nullの場合は従来通り実行時点の日付・テンプレート値を使う。 */
    public static class AnnualSubmissionInfo {
        private Integer submitYear;  // 令和年（数値）
        private Integer submitMonth;
        private Integer submitDay;
        private String organizationNamePart1;
        private String organizationNamePart2;
        private String representativeTitleAndName;

        public Integer getSubmitYear() { return submitYear; }
        public void setSubmitYear(Integer submitYear) { this.submitYear = submitYear; }
        public Integer getSubmitMonth() { return submitMonth; }
        public void setSubmitMonth(Integer submitMonth) { this.submitMonth = submitMonth; }
        public Integer getSubmitDay() { return submitDay; }
        public void setSubmitDay(Integer submitDay) { this.submitDay = submitDay; }
        public String getOrganizationNamePart1() { return organizationNamePart1; }
        public void setOrganizationNamePart1(String v) { this.organizationNamePart1 = v; }
        public String getOrganizationNamePart2() { return organizationNamePart2; }
        public void setOrganizationNamePart2(String v) { this.organizationNamePart2 = v; }
        public String getRepresentativeTitleAndName() { return representativeTitleAndName; }
        public void setRepresentativeTitleAndName(String v) { this.representativeTitleAndName = v; }
    }

    /** 費目内訳の表示用ビュー。該当区分で対象外の費目はnullにする（画面側で「対象外」表示に使う）。 */
    public static class CostBreakdownView {
        private Long transport, accommodation, travelMisc, parking, rental, compensation, supplies, service;
        private long total;

        public Long getTransport() { return transport; }
        public void setTransport(Long v) { this.transport = v; }
        public Long getAccommodation() { return accommodation; }
        public void setAccommodation(Long v) { this.accommodation = v; }
        public Long getTravelMisc() { return travelMisc; }
        public void setTravelMisc(Long v) { this.travelMisc = v; }
        public Long getParking() { return parking; }
        public void setParking(Long v) { this.parking = v; }
        public Long getRental() { return rental; }
        public void setRental(Long v) { this.rental = v; }
        public Long getCompensation() { return compensation; }
        public void setCompensation(Long v) { this.compensation = v; }
        public Long getSupplies() { return supplies; }
        public void setSupplies(Long v) { this.supplies = v; }
        public Long getService() { return service; }
        public void setService(Long v) { this.service = v; }
        public long getTotal() { return total; }
        public void setTotal(long total) { this.total = total; }
    }

    public static class Form21Preview {
        private int submitYear, submitMonth, submitDay, fiscalYearReiwa;
        private String organizationNamePart1, organizationNamePart2, representativeTitleAndName;
        private String contactName, contactTel, contactFax, contactEmail;

        public int getSubmitYear() { return submitYear; }
        public void setSubmitYear(int v) { this.submitYear = v; }
        public int getSubmitMonth() { return submitMonth; }
        public void setSubmitMonth(int v) { this.submitMonth = v; }
        public int getSubmitDay() { return submitDay; }
        public void setSubmitDay(int v) { this.submitDay = v; }
        public int getFiscalYearReiwa() { return fiscalYearReiwa; }
        public void setFiscalYearReiwa(int v) { this.fiscalYearReiwa = v; }
        public String getOrganizationNamePart1() { return organizationNamePart1; }
        public void setOrganizationNamePart1(String v) { this.organizationNamePart1 = v; }
        public String getOrganizationNamePart2() { return organizationNamePart2; }
        public void setOrganizationNamePart2(String v) { this.organizationNamePart2 = v; }
        public String getRepresentativeTitleAndName() { return representativeTitleAndName; }
        public void setRepresentativeTitleAndName(String v) { this.representativeTitleAndName = v; }
        public String getContactName() { return contactName; }
        public void setContactName(String v) { this.contactName = v; }
        public String getContactTel() { return contactTel; }
        public void setContactTel(String v) { this.contactTel = v; }
        public String getContactFax() { return contactFax; }
        public void setContactFax(String v) { this.contactFax = v; }
        public String getContactEmail() { return contactEmail; }
        public void setContactEmail(String v) { this.contactEmail = v; }
    }

    public static class Form22Preview {
        private Map<String, CostBreakdownView> byBudgetType = new LinkedHashMap<>();
        private long grandTotal;
        private boolean matchesForm221Total;

        public Map<String, CostBreakdownView> getByBudgetType() { return byBudgetType; }
        public long getGrandTotal() { return grandTotal; }
        public void setGrandTotal(long v) { this.grandTotal = v; }
        public boolean isMatchesForm221Total() { return matchesForm221Total; }
        public void setMatchesForm221Total(boolean v) { this.matchesForm221Total = v; }
    }

    public static class Form23Row {
        private String budgetTypeLabel;
        private String targetCategory;
        private long allocated;
        private long decided;
        private long difference;

        public String getBudgetTypeLabel() { return budgetTypeLabel; }
        public void setBudgetTypeLabel(String v) { this.budgetTypeLabel = v; }
        public String getTargetCategory() { return targetCategory; }
        public void setTargetCategory(String v) { this.targetCategory = v; }
        public long getAllocated() { return allocated; }
        public void setAllocated(long v) { this.allocated = v; }
        public long getDecided() { return decided; }
        public void setDecided(long v) { this.decided = v; }
        public long getDifference() { return difference; }
        public void setDifference(long v) { this.difference = v; }
    }

    public static class Form23Preview {
        private List<Form23Row> rows = new ArrayList<>();
        private String topChumNote;

        public List<Form23Row> getRows() { return rows; }
        public String getTopChumNote() { return topChumNote; }
        public void setTopChumNote(String v) { this.topChumNote = v; }
    }

    /** 年度末プレビュー全体。Excel出力と同じ集計ヘルパーの結果をそのまま格納する（プレビュー専用の再計算はしない）。 */
    public static class AnnualPreviewData {
        private Form21Preview form21 = new Form21Preview();
        private Form22Preview form22 = new Form22Preview();
        private Map<String, CostBreakdownView> form221 = new LinkedHashMap<>(); // key: training/top/furusato
        private Form23Preview form23 = new Form23Preview();
        private List<String> warnings = new ArrayList<>();

        public Form21Preview getForm21() { return form21; }
        public Form22Preview getForm22() { return form22; }
        public Map<String, CostBreakdownView> getForm221() { return form221; }
        public Form23Preview getForm23() { return form23; }
        public List<String> getWarnings() { return warnings; }
    }

    /** budgetTypeごとの合計と、budgetTypeId_targetCategory単位の決算額集計をまとめて返す。 */
    private static class TypeCategoryAggregation {
        final Map<Integer, CostTotals> totalsByType;
        final Map<String, CostTotals> byTypeCategory;
        TypeCategoryAggregation(Map<Integer, CostTotals> totalsByType, Map<String, CostTotals> byTypeCategory) {
            this.totalsByType = totalsByType;
            this.byTypeCategory = byTypeCategory;
        }
    }

    /**
     * NG-39是正: budgetTypeId(1=選手強化費/2=トップチーム/3=ふるさと)・種別ごとの決算額集計を行う。
     * populateAnnual221（2-2-1書込）とpreflightForm23Compatibility（様式2-3の書込可否の事前検査）が
     * 完全に同一の集計結果を参照するよう、ここで一度だけ計算する（二重定義禁止）。
     * 費目適合性（annualFormExcessCostLabels）もここで検査し、不適合があれば既存どおり
     * AnnualFormCompatibilityExceptionで安全停止する（抽出前の挙動を変えない）。
     */
    private TypeCategoryAggregation aggregateDecidedCostsByTypeAndCategory(List<Project> allProjects) {
        Map<Integer, CostTotals> totalsByType = new LinkedHashMap<>();
        // budgetTypeId_targetCategory 単位の集計。2-2-1内訳欄（選手強化費のみ）と様式2-3（選手強化費・ふるさと）で共用する。
        Map<String, CostTotals> byTypeCategory = new LinkedHashMap<>();

        for (Project p : allProjects) {
            Integer bt = p.getBudgetTypeId();
            if (bt == null || bt < 1 || bt > 3) continue;

            ProjectSummaryExpense summary = summaryMapper.findByProjectId(p.getId());
            List<ProjectParticipant> participants = getLoadedParticipants(p.getId());

            long transport = 0, accommodation = 0;
            for (ProjectParticipant part : participants) {
                if (part.getExpense() != null) {
                    // Cycle 46: 年度末2-2-1/2-2/2-3も燃料代＋有料道路代を1回だけ合算する。
                    transport += totalTransportCost(part.getExpense());
                    accommodation += nz(part.getExpense().getAccommodationCost());
                }
            }
            long travelMisc = 0, parking = 0, rental = 0, compensation = 0, supplies = 0, service = 0;
            if (summary != null) {
                travelMisc = (long) nz(summary.getTravelMiscCost()) * participants.size() * nz(summary.getTravelMiscDays());
                parking = nz(summary.getParkingCost());
                rental = nz(summary.getRentalCost());
                compensation = nz(summary.getCompensationCost());
                supplies = nz(summary.getSuppliesCost());
                service = nz(summary.getServiceCost());
            }

            // Cycle 37 F-3: ここでの適合性判定はannualFormExcessCostLabels()に一本化し、
            // preflightAnnualFormCompatibility()と同じルールを共有する。広い IllegalStateException
            // ではなく、Controller側が識別してExcel生成前の安全なredirectへ変換できる専用例外を使う。
            // 通常はController側のpreflightAnnualFormCompatibility()が先に検査を通しているため、
            // ここに到達するのはlegacy経路や直接Service呼び出し時の最終防御としてのみ。
            List<String> excess = annualFormExcessCostLabels(bt, summary, participants.size());
            if (!excess.isEmpty()) {
                throw new AnnualFormCompatibilityException(
                        List.of(new AnnualFormIncompatibility(p.getName(), budgetTypeLabel(bt), excess)));
            }

            CostTotals totals = totalsByType.computeIfAbsent(bt, k -> new CostTotals());
            totals.transport += transport;
            totals.accommodation += accommodation;
            totals.travelMisc += travelMisc;
            totals.parking += parking;
            totals.rental += rental;
            totals.compensation += compensation;
            totals.supplies += supplies;
            totals.service += service;

            // NG-41是正: 以前はisKnownCategory()で既知4区分以外を黙って除外しており、未設定/空/
            // 未知種別の決算額が様式2-3の検出対象から漏れ得た（総額には含まれるのに様式2-3側の
            // 判定からは見えなくなり、preflightForm23Compatibility()が誤って通過させる恐れがあった）。
            // 既知4区分以外もそのままキーへ含めることで、2-2-1内訳欄（既知4区分のみ参照、他は無視）
            // には影響を与えず、様式2-3側の判定・preflightの両方が未知種別も正しく検出できるようにする。
            String rawCategory = p.getTargetCategory();
            String category = (rawCategory == null || rawCategory.isBlank()) ? UNKNOWN_CATEGORY_LABEL : rawCategory;
            String key = bt + "_" + category;
            CostTotals catTotals = byTypeCategory.computeIfAbsent(key, k -> new CostTotals());
            catTotals.transport += transport;
            catTotals.accommodation += accommodation;
            catTotals.travelMisc += travelMisc;
            catTotals.parking += parking;
            catTotals.rental += rental;
            catTotals.compensation += compensation;
            catTotals.supplies += supplies;
            catTotals.service += service;
        }
        return new TypeCategoryAggregation(totalsByType, byTypeCategory);
    }

    /**
     * budgetTypeId(1=選手強化費/2=トップチーム/3=ふるさと)ごとに費目を集計し、
     * 各2-2-1シートへ書き込む。各区分が対応していない費目（例:トップチームの旅行雑費・駐車料、
     * ふるさとの借用料・駐車料・報償費）にデータがある場合は、黙って捨てず例外で処理を止める。
     *
     * 戻り値は "budgetTypeId_targetCategory" をキーとした種別別集計。2-2-1の内訳欄と様式2-3の
     * 両方が同じ集計結果を参照できるよう、ここで一度だけ計算する（Cycle 12B: 集計の二重化を避ける）。
     */
    /**
     * Cycle 28 Take2: 4.1確定仕様。
     * 様式2-2 J7 = 当該年度の全budget_allocations.allocated_amountの合計。
     * 各様式2-2-1 J7 = 対応する補助金区分だけのallocated_amount合計。
     * 未登録の補助金区分は0（テンプレート原本の残存値2,625,000/1,871,541/0/605,000は必ず上書きする）。
     */
    private void populateBudgetAllocationIncome(Workbook workbook, int fiscalYear) {
        List<BudgetAllocation> allocations = budgetAllocationMapper.findByFiscalYear(fiscalYear);
        long total = 0, training = 0, top = 0, furusato = 0;
        for (BudgetAllocation a : allocations) {
            long amount = a.getAllocatedAmount() == null ? 0L : a.getAllocatedAmount();
            total += amount;
            Integer bt = a.getBudgetTypeId();
            if (bt == null) continue;
            if (bt == 1) training += amount;
            else if (bt == 2) top += amount;
            else if (bt == 3) furusato += amount;
        }
        writeSafeNumericIfPresent(workbook, SHEET_22_OVERVIEW, 6, 9, total);
        writeSafeNumericIfPresent(workbook, SHEET_22, 6, 9, training);
        writeSafeNumericIfPresent(workbook, SHEET_22_1_TOP, 6, 9, top);
        writeSafeNumericIfPresent(workbook, SHEET_22_1_FURUSATO, 6, 9, furusato);

        // Cycle 28 Take3: 様式2-2 J8/J9=全区分合計、各2-2-1 J8/J9=該当区分の値。
        // NULL（未入力）は必ず空欄へクリアし、0は数値0として区別して書き込む（テンプレート残値は残さない）。
        Map<Integer, YearlyBudgetIncome> incomeByType = new LinkedHashMap<>();
        for (YearlyBudgetIncome inc : yearlyBudgetIncomeMapper.findByFiscalYear(fiscalYear)) {
            incomeByType.put(inc.getBudgetTypeId(), inc);
        }
        Long burden1 = incomeByType.containsKey(1) ? incomeByType.get(1).getBurdenCharge() : null;
        Long other1 = incomeByType.containsKey(1) ? incomeByType.get(1).getOtherIncome() : null;
        Long burden2 = incomeByType.containsKey(2) ? incomeByType.get(2).getBurdenCharge() : null;
        Long other2 = incomeByType.containsKey(2) ? incomeByType.get(2).getOtherIncome() : null;
        Long burden3 = incomeByType.containsKey(3) ? incomeByType.get(3).getBurdenCharge() : null;
        Long other3 = incomeByType.containsKey(3) ? incomeByType.get(3).getOtherIncome() : null;

        // P4差し戻し(Take2) NG-2対応: 3区分すべてNULLなら総括セルもNULL（空欄）のまま。
        // 1区分でも非NULL（明示0を含む）があれば「入力済み」として合計値を書く。
        writeNullableNumeric(workbook, SHEET_22_OVERVIEW, 7, 9, sumIfAnyPresent(burden1, burden2, burden3));
        writeNullableNumeric(workbook, SHEET_22_OVERVIEW, 8, 9, sumIfAnyPresent(other1, other2, other3));

        writeNullableNumeric(workbook, SHEET_22, 7, 9, burden1);
        writeNullableNumeric(workbook, SHEET_22, 8, 9, other1);
        writeNullableNumeric(workbook, SHEET_22_1_TOP, 7, 9, burden2);
        writeNullableNumeric(workbook, SHEET_22_1_TOP, 8, 9, other2);
        writeNullableNumeric(workbook, SHEET_22_1_FURUSATO, 7, 9, burden3);
        writeNullableNumeric(workbook, SHEET_22_1_FURUSATO, 8, 9, other3);
    }

    private long nzLong(Long v) {
        return v == null ? 0L : v;
    }

    /**
     * Cycle 46: 様式2-6「旅費」専用。燃料代（自家用車）または公共交通実費のみ。
     * 有料道路代は絶対に含めない（hasAnyCost()の判定にもこの値だけを使う）。
     */
    private long form26TransportCost(Expense e) {
        return (e == null) ? 0L : nz(e.getTransportCost());
    }

    /**
     * Cycle 46: 様式2-4・2-2-1・2-2・2-3・画面集計（活動一覧／ダッシュボード／年度プレビュー）専用。
     * 燃料代（または公共交通実費）＋有料道路代を1回だけ合算する。long集計。
     */
    private long totalTransportCost(Expense e) {
        return (e == null) ? 0L : (long) nz(e.getTransportCost()) + e.getTollTotal();
    }

    /**
     * P4差し戻し(Take2) NG-2対応: 3区分のうち1つでも非NULL（明示0を含む）があれば合計値(nullを0扱いで加算)、
     * 全区分がNULLならnullを返す（呼び出し元でclearCellされ、様式2-2総括セルも空欄になる）。
     */
    private Long sumIfAnyPresent(Long v1, Long v2, Long v3) {
        if (v1 == null && v2 == null && v3 == null) return null;
        return nzLong(v1) + nzLong(v2) + nzLong(v3);
    }

    private void writeSafeNumericIfPresent(Workbook workbook, String sheetName, int row, int col, long value) {
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet != null) writeSafeNumeric(sheet, row, col, value);
    }

    private void writeNullableNumeric(Workbook workbook, String sheetName, int row, int col, Long value) {
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) return;
        if (value == null) clearCell(sheet, row, col);
        else writeSafeNumeric(sheet, row, col, value);
    }

    private Map<String, CostTotals> populateAnnual221(Workbook workbook, List<Project> allProjects, AnnualPreviewData preview, int fiscalYear) {
        int rYear = getReiwaYear(fiscalYear);
        writeSafeNumeric(workbook.getSheet(SHEET_22), 1, 7, rYear); // 選手強化費: H2 (0-indexed r=1, c=7)
        writeSafeNumeric(workbook.getSheet(SHEET_22_1_TOP), 2, 7, rYear); // トップチーム: H3 (0-indexed r=2, c=7)
        writeSafeNumeric(workbook.getSheet(SHEET_22_1_FURUSATO), 2, 7, rYear); // ふるさと: H3 (0-indexed r=2, c=7)

        // NG-39是正: budgetTypeId_targetCategory単位の集計は、preflightForm23Compatibility()とも
        // 完全に同一のロジックを共有するため、aggregateDecidedCostsByTypeAndCategory()へ抽出した（二重定義禁止）。
        TypeCategoryAggregation agg = aggregateDecidedCostsByTypeAndCategory(allProjects);
        Map<Integer, CostTotals> totalsByType = agg.totalsByType;
        Map<String, CostTotals> byTypeCategory = agg.byTypeCategory;

        Map<String, CostTotals> trainingByCategory = new LinkedHashMap<>();
        for (Map.Entry<String, CostTotals> e : byTypeCategory.entrySet()) {
            if (e.getKey().startsWith("1_")) {
                trainingByCategory.put(e.getKey().substring(2), e.getValue());
            }
        }

        writeTraining221(workbook.getSheet(SHEET_22), totalsByType.getOrDefault(1, new CostTotals()));
        writeTraining221Breakdown(workbook.getSheet(SHEET_22), trainingByCategory);
        writeTop221(workbook.getSheet(SHEET_22_1_TOP), totalsByType.getOrDefault(2, new CostTotals()));
        writeFurusato221(workbook.getSheet(SHEET_22_1_FURUSATO), totalsByType.getOrDefault(3, new CostTotals()));

        // ===== プレビュー用データ（Excel書込と同じtotalsByTypeから作る。二重集計はしない） =====
        CostTotals trainingTotals = totalsByType.getOrDefault(1, new CostTotals());
        CostTotals topTotals = totalsByType.getOrDefault(2, new CostTotals());
        CostTotals furusatoTotals = totalsByType.getOrDefault(3, new CostTotals());

        // Cycle 38 Stage2: 新原本は旅行雑費・駐車料の欄が3区分すべてで廃止されたため、
        // プレビュー表示もすべての区分でtravelMisc/parkingをnull（対象外）扱いにする。
        // 使用料賃借料(rental)・報償費(compensation)は選手強化費・トップチームでは引き続き対象。
        CostBreakdownView trainingView = toBreakdownView(trainingTotals, false, false, true, true);
        CostBreakdownView topView = toBreakdownView(topTotals, false, false, true, true);
        CostBreakdownView furusatoView = toBreakdownView(furusatoTotals, false, false, false, false);

        preview.getForm221().put("training", trainingView);
        preview.getForm221().put("top", topView);
        preview.getForm221().put("furusato", furusatoView);

        preview.getForm22().getByBudgetType().put(budgetTypeLabel(1), trainingView);
        preview.getForm22().getByBudgetType().put(budgetTypeLabel(2), topView);
        preview.getForm22().getByBudgetType().put(budgetTypeLabel(3), furusatoView);
        long grandTotal = trainingTotals.total() + topTotals.total() + furusatoTotals.total();
        preview.getForm22().setGrandTotal(grandTotal);
        long form221Sum = trainingView.getTotal() + topView.getTotal() + furusatoView.getTotal();
        boolean matches = grandTotal == form221Sum;
        preview.getForm22().setMatchesForm221Total(matches);
        if (!matches) {
            preview.getWarnings().add("様式2-2の合計と2-2-1の合計が一致しません。データを確認してください。");
        }

        return byTypeCategory;
    }

    /** CostTotalsを画面表示用に変換する。対象外の費目はnullにする（画面側で「対象外」表示に使う）。 */
    private CostBreakdownView toBreakdownView(CostTotals t, boolean travelMiscApplicable, boolean parkingApplicable,
            boolean rentalApplicable, boolean compensationApplicable) {
        CostBreakdownView v = new CostBreakdownView();
        v.setTransport(t.transport);
        v.setAccommodation(t.accommodation);
        v.setTravelMisc(travelMiscApplicable ? t.travelMisc : null);
        v.setParking(parkingApplicable ? t.parking : null);
        v.setRental(rentalApplicable ? t.rental : null);
        v.setCompensation(compensationApplicable ? t.compensation : null);
        v.setSupplies(t.supplies);
        v.setService(t.service);
        v.setTotal(t.total());
        return v;
    }

    /**
     * 選手強化費 2-2-1（Cycle 38 Stage2新原本）: J16交通費/J18宿泊費/J20使用料賃借料(借用料)/
     * J22報償費/J24需用費/J26役務費/J28対象外経費。旅行雑費・駐車料は新原本に書込み欄がないため
     * 書き込まない（欄そのものが存在しない）。
     */
    private void writeTraining221(Sheet sheet, CostTotals t) {
        if (sheet == null) return;
        writeSafeNumeric(sheet, 15, 9, t.transport);
        writeSafeNumeric(sheet, 17, 9, t.accommodation);
        writeSafeNumeric(sheet, 19, 9, t.rental);       // 使用料賃借料（借用料の改称。DB項目は変更しない）
        writeSafeNumeric(sheet, 21, 9, t.compensation);
        writeSafeNumeric(sheet, 23, 9, t.supplies);
        writeSafeNumeric(sheet, 25, 9, t.service);
        writeSafeNumeric(sheet, 27, 9, 0L); // 対象外経費: DB項目なしのため常に0
    }

    /**
     * 選手強化費2-2-1の内訳欄（O列:成年男子/少年男子ラベル→S列に値、AB列:成年女子/少年女子ラベル→AL列に値）へ、
     * 種別別の集計値を書き込む。原本の実データ（例:S16=830550）を必ず上書きし、過去データが残らないようにする。
     */
    private void writeTraining221Breakdown(Sheet sheet, Map<String, CostTotals> byCategory) {
        if (sheet == null) return;
        CostTotals male20 = byCategory.getOrDefault("成年男子", new CostTotals());
        CostTotals male10 = byCategory.getOrDefault("少年男子", new CostTotals());
        CostTotals female20 = byCategory.getOrDefault("成年女子", new CostTotals());
        CostTotals female10 = byCategory.getOrDefault("少年女子", new CostTotals());

        writeBreakdownPair(sheet, 15, male20.transport, male10.transport, female20.transport, female10.transport);           // 16/17 交通費
        writeBreakdownPair(sheet, 17, male20.accommodation, male10.accommodation, female20.accommodation, female10.accommodation); // 18/19 宿泊費
        writeBreakdownPair(sheet, 19, male20.rental, male10.rental, female20.rental, female10.rental);                       // 20/21 使用料賃借料
        writeBreakdownPair(sheet, 21, male20.compensation, male10.compensation, female20.compensation, female10.compensation); // 22/23 報償費
        writeBreakdownPair(sheet, 23, male20.supplies, male10.supplies, female20.supplies, female10.supplies);               // 24/25 需用費
        writeBreakdownPair(sheet, 25, male20.service, male10.service, female20.service, female10.service);                   // 26/27 役務費
        writeBreakdownPair(sheet, 27, 0L, 0L, 0L, 0L);                                                                        // 28/29 対象外経費（DB項目なし）
    }

    private void writeBreakdownPair(Sheet sheet, int topRow0idx, long adultMale, long youthMale, long adultFemale, long youthFemale) {
        writeSafeNumeric(sheet, topRow0idx, 18, adultMale);        // S列（成年男子、S:X結合の金額欄）
        writeSafeNumeric(sheet, topRow0idx + 1, 18, youthMale);    // S列 次行（少年男子、S:X結合の金額欄）
        writeSafeNumeric(sheet, topRow0idx, 31, adultFemale);      // AF列（成年女子、AF:AK結合の金額欄。AL列は単位「円」のため書き込み禁止）
        writeSafeNumeric(sheet, topRow0idx + 1, 31, youthFemale);  // AF列 次行（少年女子、AF:AK結合の金額欄）
    }

    /**
     * トップチーム活用 2-2-1（Cycle 38 Stage2新原本）: J16交通費/J18宿泊費/J20使用料賃借料(借用料)/
     * J22報償費/J24需用費/J26役務費/J28対象外経費。行位置は選手強化費と共通（新原本のシート行数は
     * 39行と40行で異なるが、費目ブロックの行番号自体は3区分とも同一であることを実ファイルで確認済み）。
     */
    private void writeTop221(Sheet sheet, CostTotals t) {
        if (sheet == null) return;
        writeSafeNumeric(sheet, 15, 9, t.transport);
        writeSafeNumeric(sheet, 17, 9, t.accommodation);
        writeSafeNumeric(sheet, 19, 9, t.rental);
        writeSafeNumeric(sheet, 21, 9, t.compensation);
        writeSafeNumeric(sheet, 23, 9, t.supplies);
        writeSafeNumeric(sheet, 25, 9, t.service);
        writeSafeNumeric(sheet, 27, 9, 0L);
    }

    /**
     * ふるさと 2-2-1（Cycle 38 Stage2新原本）: J16交通費/J18宿泊費/J24需用費/J26役務費/J28対象外経費。
     * 使用料賃借料(row19)・報償費(row21)は、ふるさとでは対象経費の合計式(J14)から除外されており
     * 引き続き適用対象外のため書き込まない。ただし新原本のセルには編集用ダミー数値(3,4)が残っているため、
     * 空欄化して出力へ残さない。旅行雑費は新原本に書込み欄がない。
     */
    private void writeFurusato221(Sheet sheet, CostTotals t) {
        if (sheet == null) return;
        writeSafeNumeric(sheet, 15, 9, t.transport);
        writeSafeNumeric(sheet, 17, 9, t.accommodation);
        clearCell(sheet, 19, 9); // 使用料賃借料: ふるさとは対象外。原本のダミー値(3)を残さない
        clearCell(sheet, 21, 9); // 報償費: ふるさとは対象外。原本のダミー値(4)を残さない
        writeSafeNumeric(sheet, 23, 9, t.supplies);
        writeSafeNumeric(sheet, 25, 9, t.service);
        writeSafeNumeric(sheet, 27, 9, 0L);
    }

    // ===== Cycle 12B: 様式2-3（変更実績報告書・下部表のみ） =====

    /** 様式2-3のB列種別ラベルが記載される行範囲（1-indexed、原本「補助額変更後」表基準） */
    private static final int FORM23_TRAINING_ROW_START = 25;
    private static final int FORM23_TRAINING_ROW_END = 28;
    private static final int FORM23_FURUSATO_ROW_START = 33;
    private static final int FORM23_FURUSATO_ROW_END = 33;
    // トップチーム(29〜31行)は原本が「例）」行のみのため、非例示行が見つからない限り書き込まない。

    /**
     * 様式2-3の下部「補助額変更後」表に、内示額(K列)と決算額(T列)・総額(AC列)を書き込む。
     * 上部の「変更理由・移動額」欄は自動計算しない（触らない）が、原本に残っている具体的な
     * 残存実データ（B17:AO18、Cycle 28 Take2でP2指示に基づき実測確定）だけは明示的にクリアする。
     * 「例）」で始まる例示行（B13/B21）は原本の記入案内そのものであり、残存データではないため触らない。
     * トップチームは原本に非例示行がないため、今回は書き込み対象外。
     */
    private void populateForm23(Sheet sheet, int fiscalYear, Map<String, CostTotals> byTypeCategory, Form23Preview previewOut) {
        // Cycle 42: 競技名見出し(V1)は新原本で入力用空欄になったため固定表記を復元する。
        // 下記の不可侵エリア・クリア処理とは無関係の独立したセルへの書込みであり、既存の順序に影響しない。
        writeSafe(sheet, 0, 21, IDENTITY_SPORT_NAME);

        // NG-39是正: preflightForm23Compatibility()と同一のallocatedByKey構築ロジックを共有する（二重定義禁止）。
        Map<String, Long> allocatedByKey = buildAllocatedByKey(fiscalYear);

        // Cycle 28 Take2: 上部（1〜23行）のうち、実測で確認した残存実データ8セルのみクリアする。
        // B17(種別/補助金名), K17(内示額), T17(移動額), AC17(移動先), AM17/AO17/AM18/AO18(内訳補助セル)。
        // AM19/AO19の合計・差引式、罫線、書式、他の全セル（例示行含む）は一切変更しない。
        clearCell(sheet, 16, 1);   // B17
        clearCell(sheet, 16, 10);  // K17
        clearCell(sheet, 16, 19);  // T17
        clearCell(sheet, 16, 28);  // AC17
        clearCell(sheet, 16, 38);  // AM17
        clearCell(sheet, 16, 40);  // AO17
        clearCell(sheet, 17, 38);  // AM18
        clearCell(sheet, 17, 40);  // AO18

        // 様式2-3 下部自動書込セクションの事前クリア（上部1〜23行のうち上記8セル以外は不可侵エリアとして保護）
        for (int r = FORM23_TRAINING_ROW_START - 1; r <= FORM23_TRAINING_ROW_END - 1; r++) {
            clearCell(sheet, r, 10); // K列: 内示額
            clearCell(sheet, r, 19); // T列: 決算額
        }
        clearCell(sheet, FORM23_TRAINING_ROW_START - 1, 28); // AC25: 総額結合セル先頭
        clearCell(sheet, FORM23_FURUSATO_ROW_START - 1, 10); // K33: 内示額 (原本の605,000等を消去)
        clearCell(sheet, FORM23_FURUSATO_ROW_START - 1, 19); // T33: 決算額 (原本の750,239等を消去)
        clearCell(sheet, FORM23_FURUSATO_ROW_START - 1, 28); // AC33: 総額

        long trainingSectionTotal = writeForm23Section(sheet, 1, FORM23_TRAINING_ROW_START, FORM23_TRAINING_ROW_END,
                byTypeCategory, allocatedByKey, previewOut);
        // 総額（合計）はAC25:AK28が1セルに結合されているため、セクション先頭行にのみ書き込む
        writeSafeNumeric(sheet, FORM23_TRAINING_ROW_START - 1, 28, trainingSectionTotal); // AC25

        long furusatoSectionTotal = writeForm23Section(sheet, 3, FORM23_FURUSATO_ROW_START, FORM23_FURUSATO_ROW_END,
                byTypeCategory, allocatedByKey, previewOut);
        writeSafeNumeric(sheet, FORM23_FURUSATO_ROW_START - 1, 28, furusatoSectionTotal); // AC33（単一行のためT列と同額）

        // トップチームの内示額・決算額があっても、原本に非例示行がないため様式2-3へは書き込まない。
        boolean hasTopData = false;
        for (String k : byTypeCategory.keySet()) if (k.startsWith("2_")) hasTopData = true;
        for (String k : allocatedByKey.keySet()) if (k.startsWith("2_")) hasTopData = true;
        if (hasTopData) {
            previewOut.setTopChumNote("トップチーム活用事業に内示額または決算額のデータがありますが、"
                    + "様式2-3の原本には正式な入力行（非例示行）が存在しないため、自動書込していません。");
        }
    }

    /**
     * 指定した補助金区分・行範囲内で、B列を動的検索してK列(内示額)・T列(決算額)を書き込む。
     * 該当カテゴリの実績または内示額があるのに一致する行が見つからない場合は、黙って捨てず例外で停止する。
     * 戻り値はセクション内の決算額合計（AC列の結合セルに使う）。
     */
    private long writeForm23Section(Sheet sheet, int budgetTypeId, int rowStart, int rowEnd,
            Map<String, CostTotals> byTypeCategory, Map<String, Long> allocatedByKey, Form23Preview previewOut) {
        java.util.LinkedHashSet<String> categories = new java.util.LinkedHashSet<>();
        String prefix = budgetTypeId + "_";
        for (String k : byTypeCategory.keySet()) if (k.startsWith(prefix)) categories.add(k.substring(prefix.length()));
        for (String k : allocatedByKey.keySet()) if (k.startsWith(prefix)) categories.add(k.substring(prefix.length()));

        long sectionTotal = 0;
        for (String category : categories) {
            long allocated = allocatedByKey.getOrDefault(prefix + category, 0L);
            CostTotals t = byTypeCategory.getOrDefault(prefix + category, new CostTotals());
            long decided = t.total();
            sectionTotal += decided;

            Form23Row row = new Form23Row();
            row.setBudgetTypeLabel(budgetTypeLabel(budgetTypeId));
            row.setTargetCategory(category);
            row.setAllocated(allocated);
            row.setDecided(decided);
            row.setDifference(decided - allocated);
            previewOut.getRows().add(row);

            if (allocated == 0 && decided == 0) continue; // 内示額も決算額も0円なら行探索・書込は不要

            int row1idx = findCategoryRow(sheet, rowStart, rowEnd, category);
            if (row1idx == -1) {
                // NG-39是正: 通常はpreflightForm23Compatibility()がController側で先に検出し安全な
                // redirectへ変換するため、ここに到達するのはlegacy経路や直接Service呼び出し時の
                // 最終防御としてのみ。広いIllegalStateExceptionではなく専用例外を投げる。
                throw new Form23UnsupportedSectionException(List.of(
                        new Form23Unsupported(budgetTypeLabel(budgetTypeId), category, allocated > 0, decided > 0)));
            }
            writeSafeNumeric(sheet, row1idx - 1, 10, allocated); // K列: 内示額
            writeSafeNumeric(sheet, row1idx - 1, 19, decided);   // T列: 移動後の総額（決算額）
        }
        return sectionTotal;
    }

    /** NG-39是正: 1件の区分・種別について、様式2-3に書き込める正式な種別行がないことを表す。金額は含めない。 */
    public static class Form23Unsupported {
        private final String budgetTypeLabel;
        private final String targetCategory;
        private final boolean hasAllocated;
        private final boolean hasDecided;

        public Form23Unsupported(String budgetTypeLabel, String targetCategory, boolean hasAllocated, boolean hasDecided) {
            this.budgetTypeLabel = budgetTypeLabel;
            this.targetCategory = targetCategory;
            this.hasAllocated = hasAllocated;
            this.hasDecided = hasDecided;
        }

        public String getBudgetTypeLabel() { return budgetTypeLabel; }
        public String getTargetCategory() { return targetCategory; }
        public boolean isHasAllocated() { return hasAllocated; }
        public boolean isHasDecided() { return hasDecided; }
    }

    /**
     * NG-39是正: 様式2-3の該当区分・行範囲に、内示額または決算額のデータがあるのに書き込める
     * 正式な種別行（非例示行）が見つからない場合に、Excel生成前に安全停止するための専用例外。
     * 原本の例示行への無断上書き・金額欠落・未捕捉の広いIllegalStateExceptionを防ぐ。
     */
    public static class Form23UnsupportedSectionException extends RuntimeException {
        private final List<Form23Unsupported> items;

        public Form23UnsupportedSectionException(List<Form23Unsupported> items) {
            super("様式２－３に書き込める正式な種別行がないデータがあります");
            this.items = items;
        }

        public List<Form23Unsupported> getItems() { return items; }
    }

    /** NG-39是正: populateForm23()とpreflightForm23Compatibility()が共有する内示額マップ構築（二重定義禁止）。 */
    private Map<String, Long> buildAllocatedByKey(int fiscalYear) {
        List<BudgetAllocation> allocations = budgetAllocationMapper.findByFiscalYear(fiscalYear);
        Map<String, Long> allocatedByKey = new LinkedHashMap<>();
        for (BudgetAllocation a : allocations) {
            long amount = a.getAllocatedAmount() == null ? 0L : a.getAllocatedAmount();
            allocatedByKey.put(a.getBudgetTypeId() + "_" + a.getTargetCategory(), amount);
        }
        return allocatedByKey;
    }

    /**
     * NG-39是正: 年度末出力（様式2-3を含む出力）のExcel生成前に、読み取り専用で安全停止対象を検出する。
     * populateForm23()・writeForm23Section()・findCategoryRow()と完全に同一の判定ロジックを共有し、
     * 二重定義しない。区分1（選手強化費, 25〜28行）・区分3（ふるさと, 33行。原本は例示行のみ）の
     * 両方を検査し、該当する不適合をすべて集めてから一括で例外化する（1件見つけて即停止ではなく、
     * 利用者が一度で全体像を把握できるようにする）。DB更新・Excel作成・金額の変更は一切行わない。
     * 区分3の内示額は年度全体（projectIdsの絞り込みとは無関係）で判定する既存のpopulateForm23の
     * 仕様と一致させるため、allocatedByKeyはfiscalYearのみから構築する。
     */
    public void preflightForm23Compatibility(int fiscalYear, List<Integer> projectIds) {
        List<Project> allProjects = new ArrayList<>();
        if (projectIds != null) {
            for (int id : projectIds) {
                Project p = projectMapper.findById(id);
                if (p != null) allProjects.add(p);
            }
        }
        TypeCategoryAggregation agg = aggregateDecidedCostsByTypeAndCategory(allProjects);
        Map<String, Long> allocatedByKey = buildAllocatedByKey(fiscalYear);

        List<Form23Unsupported> problems = new ArrayList<>();
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {
            Sheet sheet23 = workbook.getSheet(SHEET_23);
            if (sheet23 != null) {
                collectForm23Unsupported(sheet23, 1, FORM23_TRAINING_ROW_START, FORM23_TRAINING_ROW_END,
                        agg.byTypeCategory, allocatedByKey, problems);
                collectForm23Unsupported(sheet23, 3, FORM23_FURUSATO_ROW_START, FORM23_FURUSATO_ROW_END,
                        agg.byTypeCategory, allocatedByKey, problems);
            }
        } catch (java.io.IOException e) {
            throw new RuntimeException("様式２－３テンプレートの読み込みに失敗しました", e);
        }
        if (!problems.isEmpty()) {
            throw new Form23UnsupportedSectionException(problems);
        }
    }

    /**
     * writeForm23Section()と同じ対象（内示額または決算額がある区分・種別）を読み取り専用で走査し、
     * findCategoryRow()で一致する非例示行が見つからないものをすべてproblemsへ集める。
     */
    private void collectForm23Unsupported(Sheet sheet, int budgetTypeId, int rowStart, int rowEnd,
            Map<String, CostTotals> byTypeCategory, Map<String, Long> allocatedByKey, List<Form23Unsupported> problems) {
        java.util.LinkedHashSet<String> categories = new java.util.LinkedHashSet<>();
        String prefix = budgetTypeId + "_";
        for (String k : byTypeCategory.keySet()) if (k.startsWith(prefix)) categories.add(k.substring(prefix.length()));
        for (String k : allocatedByKey.keySet()) if (k.startsWith(prefix)) categories.add(k.substring(prefix.length()));

        for (String category : categories) {
            long allocated = allocatedByKey.getOrDefault(prefix + category, 0L);
            CostTotals t = byTypeCategory.getOrDefault(prefix + category, new CostTotals());
            long decided = t.total();
            if (allocated == 0 && decided == 0) continue; // 内示額も決算額も0円なら対象外（既存契約どおり）

            if (findCategoryRow(sheet, rowStart, rowEnd, category) == -1) {
                problems.add(new Form23Unsupported(budgetTypeLabel(budgetTypeId), category, allocated > 0, decided > 0));
            }
        }
    }

    /**
     * B列文字列を正規化して比較し、指定行範囲内でカテゴリ名と一致する行を探す。
     * 「例）」「例)」で始まる行（原本のサンプル行）は対象外とする。
     * 完全一致を最優先し、完全一致が無い場合のみ部分一致（前方/後方にふりがな等が付与された表記ゆれ想定）に
     * フォールバックする。完全一致が取れるならそちらを使うことで、部分一致による誤った行の混同を避ける。
     * NG-43是正: 部分一致フォールバックは、category自体が既知4区分（KNOWN_TARGET_CATEGORIES）の
     * いずれかである場合のみ試みる。未知種別（null/空/未設定/入力ミス等）は、既知区分の行名に
     * 部分一致してしまう恐れがある（例: 「男子」が「成年男子」に部分一致）ため、常に完全一致のみとし、
     * 一致しなければ安全に-1（未対応）を返す。
     * 見つからない場合は -1 を返す。
     */
    private int findCategoryRow(Sheet sheet, int rowStart, int rowEnd, String category) {
        String target = normalizeForMatch(category);
        boolean allowContainsFallback = KNOWN_TARGET_CATEGORIES.contains(category);
        Integer containsMatchRow = null;
        for (int r = rowStart; r <= rowEnd; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) continue;
            org.apache.poi.ss.usermodel.Cell bCell = row.getCell(1); // B列
            if (bCell == null || bCell.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) continue;
            String raw = bCell.getStringCellValue();
            if (raw == null) continue;
            String normalized = normalizeForMatch(raw);
            if (normalized.startsWith("例）") || normalized.startsWith("例)")) continue;
            if (normalized.equals(target)) return r; // 完全一致は即確定
            if (allowContainsFallback && containsMatchRow == null && normalized.contains(target)) {
                containsMatchRow = r; // 完全一致が見つからなかった場合のフォールバック候補（既知区分のみ）
            }
        }
        return containsMatchRow != null ? containsMatchRow : -1;
    }

    /** 空白（半角・全角）を除去して比較する簡易正規化 */
    private String normalizeForMatch(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\s　]", "");
    }

    /**
     * 既存2-4/2-5/2-6の生成ロジック（buildCombinedWorkbookと同じ内容）。
     * 既存メソッドへの影響を避けるため独立メソッドとして切り出している（意図的な重複、P3報告書に記載）。
     */
    private void generateActivityFormSheets(Workbook workbook, List<Project> allProjects, int idx24, int idx24Furusato, int idx25, int idx26, int idx27) {
        if (idx24 != -1 || idx24Furusato != -1) {
            Map<String, List<Project>> groups24 = new LinkedHashMap<>();
            for (Project p : allProjects) {
                String key = (p.getBudgetTypeId() == null ? "0" : p.getBudgetTypeId())
                        + "_" + (p.getTargetCategory() == null ? "" : p.getTargetCategory());
                groups24.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
            }
            for (Map.Entry<String, List<Project>> entry : groups24.entrySet()) {
                List<Project> gList = entry.getValue();
                String btLabel = budgetTypeLabel(gList.get(0).getBudgetTypeId());
                String cat = gList.get(0).getTargetCategory() == null ? "" : gList.get(0).getTargetCategory();
                renderForm24Group(workbook, idx24, idx24Furusato, gList, btLabel, cat);
            }
        }

        if (idx25 != -1) {
            Map<String, Integer> counter25 = new LinkedHashMap<>();
            for (Project project : allProjects) {
                String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                        + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                int num = counter25.merge(key, 1, Integer::sum);
                String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                List<ProjectParticipant> participants = getLoadedParticipants(project.getId());
                Sheet s = workbook.cloneSheet(idx25);
                applyPrintSettings(s, PrintForm.FORM_25);
                String nm = sanitizeSheetName("2-5_" + btLabel + "_" + cat + "_" + circledNumber(num));
                workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
                populate25(s, project, participants);
            }
        }

        if (idx26 != -1) {
            Map<String, Integer> counter26 = new LinkedHashMap<>();
            for (Project project : allProjects) {
                String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                        + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                int num = counter26.merge(key, 1, Integer::sum);
                String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                List<ProjectParticipant> participants = getLoadedParticipants(project.getId());
                Sheet s = workbook.cloneSheet(idx26);
                applyPrintSettings(s, PrintForm.FORM_26);
                String nm = sanitizeSheetName("2-6_" + btLabel + "_" + cat + "_" + circledNumber(num));
                workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
                populate26(s, project, participants);
            }
        }

        // Cycle 38 Stage2: 様式2-7（事業別領収書２）は年度末一括出力でのみ、活動1件につき1枚、
        // 空欄のまま複製する。値の書込み・印刷範囲外セル(O4:O6等)への読取り書込みは一切行わない。
        if (idx27 != -1) {
            Map<String, Integer> counter27 = new LinkedHashMap<>();
            for (Project project : allProjects) {
                String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                        + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                int num = counter27.merge(key, 1, Integer::sum);
                String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                Sheet s = workbook.cloneSheet(idx27);
                applyPrintSettings(s, PrintForm.FORM_27);
                String nm = sanitizeSheetName("2-7_" + btLabel + "_" + cat + "_" + circledNumber(num));
                workbook.setSheetName(workbook.getSheetIndex(s), uniqueName(workbook, nm));
                // 意図的に populate 呼び出しなし: 空欄のまま複製するだけ。
            }
        }
    }

    private String uniqueName(Workbook wb, String base) {
        if (base.length() > 31) base = base.substring(0, 31);
        String name = base;
        int n = 1;
        while (wb.getSheetIndex(name) != -1) {
            name = base + "_" + (n++);
        }
        return name;
    }

    private int nz(Integer v) { return v == null ? 0 : v; }

    private interface SheetPopulator {
        void populate(Sheet sheet, Project project, ProjectSummaryExpense summary, List<ProjectParticipant> participants);
    }

    /**
     * Cycle 28 Take1: 原本の一部シートは pageSetUpPr fitToPage="1" が立っているのに
     * pageSetup に fitToWidth/fitToHeight の明示指定がない（OOXML仕様上どちらも既定値1として扱われる＝
     * 実質 FitHeight=1 と同じ）。行数・内容量に関わらず縦1ページへ強制圧縮され、
     * 内容が多いと文字が potentially 判読不能なレベルまで縮小される「致命的バグ」の原因になるため、
     * 該当シートのfitToPageを明示的に無効化し、既存の手動scale%（原本作成者が調整済みの値）へ戻す。
     * scale値自体は一切変更しない。対象外のシート名は無視する（存在しなければ何もしない）。
     */
    /**
     * Cycle 34 Take3 P4差し戻し対応: 様式２－２（SHEET_22_OVERVIEW）・様式２－３（SHEET_23）とも、
     * 公式印刷範囲（それぞれA1:AK42・A1:AK35）の直後AL列から、原本の補助計算が続く右端AR列まで
     * (0-based 37〜43)に、見出し・元データ・行計・総計といった補助計算が残っている。
     * Take2までは様式2-2のAM:AP(38-41)だけを非表示にしていたが、Kazumax実機確認でAL・AQ:ARにも
     * 補助数値（29,510等・753,459の総計）が残っていることが判明したため、対象範囲をAL:AR(37-43)へ
     * 拡張し、様式2-3にも同じ非表示処理を適用する。値・数式・罫線・列幅・印刷範囲は変更しない
     * （列を隠すだけで、Excelで再表示すれば原本状態を確認できる）。年度末出力ブック生成
     * (exportAnnualClosingBook)だけで呼び出し、通常の活動別出力・様式2-4〜2-6・書類.xlsx本体・
     * DB/Mapper/schemaには一切触れない。
     */
    private void hideAnnualAuxiliaryColumns(Sheet sheet) {
        for (int col = 37; col <= 43; col++) {
            sheet.setColumnHidden(col, true);
        }
    }

    private void disableFitToPage(Workbook workbook, String... sheetNames) {
        for (String name : sheetNames) {
            Sheet s = workbook.getSheet(name);
            if (s != null) s.setFitToPage(false);
        }
    }

    private void exportMultiSheet(String prefix, String templateName, List<Integer> projectIds, OutputStream outputStream, PrintForm printForm, SheetPopulator populator) throws Exception {
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {
            disableFitToPage(workbook, SHEET_26);

            int templateIndex = workbook.getSheetIndex(templateName);
            if (templateIndex == -1) throw new IllegalArgumentException("Template sheet not found: " + templateName);

            // buildCombinedWorkbook と同じソート・グループ化ルールを適用
            List<Project> sorted = new ArrayList<>();
            for (int id : projectIds) {
                Project p = projectMapper.findById(id);
                if (p != null) sorted.add(p);
            }
            sorted.sort(Comparator
                .comparingInt((Project p) -> p.getBudgetTypeId() == null ? 99 : p.getBudgetTypeId())
                .thenComparingInt((Project p) -> categoryOrder(p.getTargetCategory()))
                .thenComparing((Project p) -> p.getEventDate() == null ? LocalDate.of(9999, 12, 31) : p.getEventDate())
                .thenComparingInt((Project p) -> p.getId() == null ? Integer.MAX_VALUE : p.getId()));

            Map<String, Integer> counter = new LinkedHashMap<>();
            for (Project project : sorted) {
                String key = (project.getBudgetTypeId() == null ? "0" : project.getBudgetTypeId())
                        + "_" + (project.getTargetCategory() == null ? "" : project.getTargetCategory());
                int num = counter.merge(key, 1, Integer::sum);
                String btLabel = budgetTypeLabel(project.getBudgetTypeId());
                String cat = project.getTargetCategory() == null ? "" : project.getTargetCategory();
                ProjectSummaryExpense summary = summaryMapper.findByProjectId(project.getId());
                List<ProjectParticipant> participants = getLoadedParticipants(project.getId());

                Sheet newSheet = workbook.cloneSheet(templateIndex);
                applyPrintSettings(newSheet, printForm);
                String nm = sanitizeSheetName(prefix + "_" + btLabel + "_" + cat + "_" + circledNumber(num));
                workbook.setSheetName(workbook.getSheetIndex(newSheet), uniqueName(workbook, nm));

                populator.populate(newSheet, project, summary, participants);
            }

            for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--) {
                if (!workbook.getSheetName(i).startsWith(prefix + "_")) {
                    workbook.removeSheetAt(i);
                }
            }

            workbook.write(outputStream);
        }
    }

    private void writeSafe(Sheet sheet, int rowIndex, int colIndex, String value) {
        if (value == null) return;
        Row row = sheet.getRow(rowIndex);
        if (row == null) row = sheet.createRow(rowIndex);
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIndex);
        if (cell == null) cell = row.createCell(colIndex);
        cell.setCellValue(value);
    }

    /**
     * 緊急差し戻し対応: writeSafe()はNULL時に何もしないため、任意入力（フォーム上は空欄保存可）の
     * 項目にこれを使うと、原本テンプレートに残る過去年の文言が消えずに残ってしまう。
     * 宿舎名・日程及び内容・事業の成果の3項目に限定して使う専用ヘルパー。
     * NULLのときは明示的にセルを空欄化（clearCell）し、共通のwriteSafe()自体の仕様は変えない。
     */
    private void writeSafeOverwritingStaleTemplate(Sheet sheet, int rowIndex, int colIndex, String value) {
        if (value == null) {
            clearCell(sheet, rowIndex, colIndex);
            return;
        }
        writeSafe(sheet, rowIndex, colIndex, value);
    }

    /**
     * Cycle 37 F-1: 様式2-4の「日程及び内容」「事業の成果」(左右両面、対象4セル限定)だけを
     * 左詰めにする。対象セル専用の新規CellStyleをcloneStyleFromで作り、既存の罫線・塗り・
     * フォント・表示形式・折返し・縦位置・結合はそのまま維持したまま、横位置だけをLEFTへ変更する。
     * cell.getCellStyle().setAlignment(...)のように既存スタイルを直接書き換えると、同じスタイルを
     * 共有する他セルまで左詰めになってしまうため、必ず新規スタイルを作成して適用する。
     */
    private void applyLeftAlignment(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) row = sheet.createRow(rowIndex);
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIndex);
        if (cell == null) cell = row.createCell(colIndex);
        CellStyle leftAligned = sheet.getWorkbook().createCellStyle();
        leftAligned.cloneStyleFrom(cell.getCellStyle());
        leftAligned.setAlignment(HorizontalAlignment.LEFT);
        cell.setCellStyle(leftAligned);
    }

    private void writeSafeNumeric(Sheet sheet, int rowIndex, int colIndex, int value) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) row = sheet.createRow(rowIndex);
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIndex);
        if (cell == null) cell = row.createCell(colIndex);
        clearFormulaIfPresent(cell);
        cell.setCellValue(value);
    }

    private void writeSafeNumeric(Sheet sheet, int rowIndex, int colIndex, long value) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) row = sheet.createRow(rowIndex);
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIndex);
        if (cell == null) cell = row.createCell(colIndex);
        clearFormulaIfPresent(cell);
        cell.setCellValue((double) value);
    }

    /**
     * 緊急差し戻し対応で判明: 原本テンプレートには、参加人員「計」(AI19)や合計セル(D34/U34)、
     * 宿泊費内訳(rate*count*daysの数式)など、数式が残っているセルが複数ある。
     * POIの Cell#setCellValue() は、セルがFORMULA型のとき数式自体は残したままキャッシュ値だけを
     * 書き換えるため、Excelで実際に開いて再計算されると、数式が参照する他セル（列範囲内の
     * 未管理列・原本の古い値等）を巻き込んで表示値が変わってしまう危険がある。
     * writeSafeNumeric()が書き込むセルは常に「アプリ側で計算し確定した値」であるべきなので、
     * 書込み前に数式そのものを除去し、真にNUMERIC型の確定値へ変換する。
     */
    private void clearFormulaIfPresent(org.apache.poi.ss.usermodel.Cell cell) {
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
            cell.removeFormula();
        }
    }

    private String getCellString(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) return null;
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIndex);
        if (cell == null) return null;
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) return cell.getStringCellValue();
        return null;
    }

    private void clearCell(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) return;
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIndex);
        if (cell == null) return;
        cell.setBlank();
    }

    /**
     * 指定した列群（cols）だけを、startRow〜endRowの全行にわたって値クリアする。
     * clearCellRangeValues(連続列範囲を丸ごとクリア)と異なり、実際に書込む列だけをピンポイントで
     * 対象にするため、書込対象外の列にある固定値・式・帳票ラベルを一切壊さない（Cycle 20 Dex P2指示）。
     */
    private void clearColumnsAcrossRows(Sheet sheet, int startRow, int endRow, int... cols) {
        if (sheet == null) return;
        for (int c : cols) {
            clearCellRangeValues(sheet, startRow, endRow, c, c);
        }
    }

    private void clearCellRangeValues(Sheet sheet, int startRow, int endRow, int startCol, int endCol) {
        if (sheet == null) return;
        for (int r = startRow; r <= endRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            for (int c = startCol; c <= endCol; c++) {
                org.apache.poi.ss.usermodel.Cell cell = row.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
    }

    /**
     * 年度末公式Excelの数式キャッシュを、出力直前にPOIで実評価して書き固める。
     * 非再計算ビューア（Excel再計算なし・data_only相当の読み取り）でも正しい合計を表示させるための処理。
     * Cycle 20指示（Dex P2）により、失敗を握りつぶして成功扱いにしてはならない。評価不能な式があれば
     * 例外をそのまま呼び出し元へ伝播させ、年度末出力そのものを失敗させて異常を可視化する。
     */
    private void evaluateFormulasAndRecalculate(Workbook workbook) {
        if (workbook == null) return;
        workbook.setForceFormulaRecalculation(true);
        org.apache.poi.ss.usermodel.FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        evaluator.evaluateAll();
    }

    private static final int FORM26_TRANSPORT_COL_START = 13; // N列
    private static final int FORM26_TRANSPORT_COL_END   = 18; // S列

    private void removeMergedRegionsOverlapping(Sheet sheet, int firstRow, int lastRow, int firstCol, int lastCol) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() <= lastRow && region.getLastRow() >= firstRow
                    && region.getFirstColumn() <= lastCol && region.getLastColumn() >= firstCol) {
                sheet.removeMergedRegion(i);
            }
        }
    }

    private String buildMethodLabel(String method, Integer distKm) {
        if (method == null || method.isEmpty()) return "";
        switch (method) {
            case "航空機": return "航空機";
            case "バス":   return "バス";
            case "電車":   return "電車";
            case "自家用車": {
                String d = (distKm != null) ? String.valueOf(distKm) : "    ";
                return "自家用車( " + d + " )㎞";
            }
            default: return method;
        }
    }

    // 交通手段を上段（row..row+1）、区間を下段（row+2）に分割して書き込む
    private void writeSplitTransportText(Sheet sheet, int row, String methodLabel, String route) {
        Workbook wb = sheet.getWorkbook();
        removeMergedRegionsOverlapping(sheet, row, row + 2, FORM26_TRANSPORT_COL_START, FORM26_TRANSPORT_COL_END);
        clearCellRangeValues(sheet, row, row + 2, FORM26_TRANSPORT_COL_START, FORM26_TRANSPORT_COL_END);

        // 上段: row～row+1 結合 → 交通手段
        sheet.addMergedRegion(new CellRangeAddress(row, row + 1, FORM26_TRANSPORT_COL_START, FORM26_TRANSPORT_COL_END));
        Row r1 = sheet.getRow(row); if (r1 == null) r1 = sheet.createRow(row);
        org.apache.poi.ss.usermodel.Cell c1 = r1.getCell(FORM26_TRANSPORT_COL_START);
        if (c1 == null) c1 = r1.createCell(FORM26_TRANSPORT_COL_START);
        c1.setCellValue(methodLabel != null ? methodLabel : "");
        CellStyle s1 = wb.createCellStyle(); s1.cloneStyleFrom(c1.getCellStyle());
        s1.setAlignment(HorizontalAlignment.CENTER); s1.setVerticalAlignment(VerticalAlignment.CENTER);
        c1.setCellStyle(s1);

        // 下段: row+2, N:S 結合 → 区間
        sheet.addMergedRegion(new CellRangeAddress(row + 2, row + 2, FORM26_TRANSPORT_COL_START, FORM26_TRANSPORT_COL_END));
        Row r2 = sheet.getRow(row + 2); if (r2 == null) r2 = sheet.createRow(row + 2);
        org.apache.poi.ss.usermodel.Cell c2 = r2.getCell(FORM26_TRANSPORT_COL_START);
        if (c2 == null) c2 = r2.createCell(FORM26_TRANSPORT_COL_START);
        c2.setCellValue(route != null ? route : "");
        CellStyle s2 = wb.createCellStyle(); s2.cloneStyleFrom(c2.getCellStyle());
        s2.setAlignment(HorizontalAlignment.CENTER); s2.setVerticalAlignment(VerticalAlignment.CENTER);
        s2.setWrapText(true);
        c2.setCellStyle(s2);
    }

    private void ensureLabel(Sheet sheet, int rowIndex, int colIndex, String label) {
        String cur = getCellString(sheet, rowIndex, colIndex);
        if (cur == null || cur.trim().isEmpty()) writeSafe(sheet, rowIndex, colIndex, label);
    }

    // ===== 様式2-4 テンプレート丸の選択削除 =====

    private String classifyTemplateEllipse24(int row1, int localCol) {
        if (row1 == 7 && localCol >= 4 && localCol <= 7)   return "PROJECT:強化練習";
        if (row1 == 7 && localCol >= 11 && localCol <= 14) return "PROJECT:遠征試合";
        if (row1 == 10 && localCol >= 4 && localCol <= 7)   return "CATEGORY:成年男子";
        if (row1 == 10 && localCol >= 11 && localCol <= 14) return "CATEGORY:成年女子";
        if (row1 == 11 && localCol >= 4 && localCol <= 7)   return "CATEGORY:少年男子";
        if (row1 == 11 && localCol >= 11 && localCol <= 14) return "CATEGORY:少年女子";
        return null;
    }

    private void pruneTemplateEllipses24Side(Sheet sheet, int colOffset, Project project) {
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) return;
        org.apache.poi.xssf.usermodel.XSSFSheet xssfSheet = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        org.apache.poi.xssf.usermodel.XSSFDrawing drawing = xssfSheet.getDrawingPatriarch();
        if (drawing == null) return;

        int colMin = colOffset + 4;
        int colMax = colOffset + 17;

        String keepProject  = (project != null) ? "PROJECT:"  + project.getName()           : null;
        String keepCategory = (project != null) ? "CATEGORY:" + project.getTargetCategory() : null;

        org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTDrawing ctd = drawing.getCTDrawing();

        // 後ろから削除してインデックスずれを防ぐ
        for (int i = ctd.sizeOfTwoCellAnchorArray() - 1; i >= 0; i--) {
            org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor anchor =
                    ctd.getTwoCellAnchorArray(i);
            int col1 = anchor.getFrom().getCol();
            int row1 = anchor.getFrom().getRow();

            if (col1 < colMin || col1 > colMax) continue;

            int localCol = col1 - colOffset;
            String label = classifyTemplateEllipse24(row1, localCol);
            if (label == null) continue;

            boolean keep = label.equals(keepProject) || label.equals(keepCategory);
            if (!keep) {
                ctd.removeTwoCellAnchor(i);
            }
        }
    }

    // ===== Cycle 39: 様式2-4（ふるさと）テンプレート丸の選択削除 =====
    // ふるさと様式には性別(CATEGORY)の丸はなく、事業名(PROJECT)3択のみ。

    private String classifyFurusatoEllipse24(int row1, int localCol) {
        if (row1 == 6 && localCol >= 3 && localCol <= 8)   return "PROJECT:強化練習";
        if (row1 == 6 && localCol >= 9 && localCol <= 14)  return "PROJECT:遠征試合";
        if (row1 == 6 && localCol >= 15 && localCol <= 19) return "PROJECT:訪問";
        return null;
    }

    private void pruneFurusatoEllipses24Side(Sheet sheet, int colOffset, Project project) {
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) return;
        org.apache.poi.xssf.usermodel.XSSFSheet xssfSheet = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        org.apache.poi.xssf.usermodel.XSSFDrawing drawing = xssfSheet.getDrawingPatriarch();
        if (drawing == null) return;

        int colMin = colOffset + 3;
        int colMax = colOffset + 19;

        String keepProject = (project != null) ? "PROJECT:" + project.getName() : null;

        org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTDrawing ctd = drawing.getCTDrawing();

        for (int i = ctd.sizeOfTwoCellAnchorArray() - 1; i >= 0; i--) {
            org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor anchor =
                    ctd.getTwoCellAnchorArray(i);
            int col1 = anchor.getFrom().getCol();
            int row1 = anchor.getFrom().getRow();

            if (col1 < colMin || col1 > colMax) continue;

            int localCol = col1 - colOffset;
            String label = classifyFurusatoEllipse24(row1, localCol);
            if (label == null) continue;

            boolean keep = label.equals(keepProject);
            if (!keep) {
                ctd.removeTwoCellAnchor(i);
            }
        }
    }
}
