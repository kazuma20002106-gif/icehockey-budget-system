package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.BudgetType;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import com.miyazaki.icehockey.budgetsystem.service.BudgetSaveService;
import com.miyazaki.icehockey.budgetsystem.service.YearlyBudgetIncomeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Controller
@RequestMapping("/budget-allocations")
public class BudgetAllocationController {

    @Autowired private BudgetAllocationMapper budgetAllocationMapper;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private BudgetTypeMapper budgetTypeMapper;
    @Autowired private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;
    @Autowired private YearlyBudgetIncomeService yearlyBudgetIncomeService;
    @Autowired private BudgetSaveService budgetSaveService;

    // ===== 一覧・入力画面 =====
    @GetMapping
    public String index(@RequestParam(value = "year", required = false) Integer year,
                        @RequestParam(value = "saved", required = false) String saved,
                        @RequestParam(value = "error", required = false) String error,
                        Model model) {
        if (year == null) year = currentFiscalYear();

        Map<Integer, String> typeNames = new HashMap<>();
        for (BudgetType t : budgetTypeMapper.findAll()) {
            typeNames.put(t.getId(), t.getName());
        }

        // その年度に実績として登録済みの (budgetTypeId, targetCategory) 組だけを入力対象にする（Kazumax合意のB案）
        List<Project> projects = projectMapper.findFiltered(year, null, null, null, null, null);
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (Project p : projects) {
            Integer bt = p.getBudgetTypeId();
            String cat = p.getTargetCategory();
            if (bt == null || cat == null || cat.isBlank()) continue;
            keys.add(bt + "_" + cat);
        }
        List<String> sortedKeys = new ArrayList<>(keys);
        sortedKeys.sort((k1, k2) -> {
            String[] a = k1.split("_", 2);
            String[] b = k2.split("_", 2);
            int btCompare = Integer.compare(Integer.parseInt(a[0]), Integer.parseInt(b[0]));
            if (btCompare != 0) return btCompare;
            return Integer.compare(categoryOrder(a[1]), categoryOrder(b[1]));
        });

        Map<String, Long> allocatedMap = new HashMap<>();
        for (BudgetAllocation a : budgetAllocationMapper.findByFiscalYear(year)) {
            allocatedMap.put(a.getBudgetTypeId() + "_" + a.getTargetCategory(), a.getAllocatedAmount());
        }

        List<AllocationRow> rows = new ArrayList<>();
        for (String key : sortedKeys) {
            String[] parts = key.split("_", 2);
            int bt = Integer.parseInt(parts[0]);
            String cat = parts[1];
            AllocationRow row = new AllocationRow();
            row.setBudgetTypeId(bt);
            row.setBudgetTypeLabel(typeNames.getOrDefault(bt, "区分" + bt));
            row.setTargetCategory(cat);
            // 未登録は空欄表示（null）、既存の0円はそのまま0を表示する
            row.setAllocatedAmount(allocatedMap.get(key));
            rows.add(row);
        }

        // Cycle 28 Take3: 負担金・その他収入は年度×補助金区分単位（対象区分は問わない）。
        // 実績の有無にかかわらず、常に3区分（選手強化費/トップチーム/ふるさと）を表示対象にする。
        Map<Integer, YearlyBudgetIncome> incomeMap = new HashMap<>();
        for (YearlyBudgetIncome inc : yearlyBudgetIncomeMapper.findByFiscalYear(year)) {
            incomeMap.put(inc.getBudgetTypeId(), inc);
        }
        List<IncomeRow> incomeRows = new ArrayList<>();
        for (BudgetType t : budgetTypeMapper.findAll()) {
            YearlyBudgetIncome inc = incomeMap.get(t.getId());
            IncomeRow row = new IncomeRow();
            row.setBudgetTypeId(t.getId());
            row.setBudgetTypeLabel(t.getName());
            row.setBurdenCharge(inc != null ? inc.getBurdenCharge() : null);
            row.setOtherIncome(inc != null ? inc.getOtherIncome() : null);
            incomeRows.add(row);
        }

        model.addAttribute("rows", rows);
        model.addAttribute("incomeRows", incomeRows);
        model.addAttribute("selectedYear", year);
        model.addAttribute("years", availableFiscalYears());
        model.addAttribute("saved", "1".equals(saved));
        model.addAttribute("error", error);
        return "budget_allocations/index";
    }

    // ===== Cycle 34 F-2: 内示額・負担金・その他収入を1フォームで統合保存 =====
    // 空欄は「更新しない」を意味する。0円にする場合は利用者が明示的に「0」を入力する。
    // 不正値が1件でもあれば、allocation・incomeとも0件更新でエラー画面へ戻す（書込み開始前に全件検証）。
    @PostMapping("/save")
    public String save(@RequestParam("year") int year,
                       @RequestParam(value = "budgetTypeIds", required = false) List<Integer> budgetTypeIds,
                       @RequestParam(value = "targetCategories", required = false) List<String> targetCategories,
                       @RequestParam(value = "allocatedAmounts", required = false) List<String> allocatedAmounts,
                       @RequestParam(value = "incomeBudgetTypeIds", required = false) List<Integer> incomeBudgetTypeIds,
                       @RequestParam(value = "burdenCharges", required = false) List<String> burdenCharges,
                       @RequestParam(value = "otherIncomes", required = false) List<String> otherIncomes) {
        // Spring既知の挙動対策: @RequestParam List<String>は、その名前のパラメータが
        // 「ちょうど1回だけ」出現し、かつ値が空文字の場合、単一Stringとして解決された後
        // カンマ区切りとして分割され、要素0件の空リストになる（複数行・一部空欄の場合は
        // 通常どおり空文字を含む配列として保持されるため、この収縮は「1行だけ・かつ空欄」の
        // ときにだけ起きる）。年度末画面のhidden入力は行数ぶん必ず送信されるため、対応する
        // キー配列（budgetTypeIds/incomeBudgetTypeIds）が1件のときに限り、値側が空リストへ
        // 収縮していたら要素1件の空文字へ復元する。
        allocatedAmounts = restoreSingleBlankElement(budgetTypeIds, allocatedAmounts);
        burdenCharges = restoreSingleBlankElement(incomeBudgetTypeIds, burdenCharges);
        otherIncomes = restoreSingleBlankElement(incomeBudgetTypeIds, otherIncomes);

        // その年度に内示額の対象行が1件もない（=画面上テーブルごと非表示）場合、
        // hidden入力自体が送信されず3つとも丸ごとnullになる。これは不正入力ではなく
        // 「内示額の変更なし」を意味するため、空リストとして扱い、負担金・その他収入だけの
        // 保存を妨げない。
        if (budgetTypeIds == null && targetCategories == null && allocatedAmounts == null) {
            budgetTypeIds = Collections.emptyList();
            targetCategories = Collections.emptyList();
            allocatedAmounts = Collections.emptyList();
        }

        if (budgetTypeIds == null || targetCategories == null || allocatedAmounts == null
                || budgetTypeIds.size() != targetCategories.size() || budgetTypeIds.size() != allocatedAmounts.size()) {
            return "redirect:/budget-allocations?year=" + year + "&error=invalid_input";
        }
        if (incomeBudgetTypeIds == null || burdenCharges == null || otherIncomes == null
                || incomeBudgetTypeIds.size() != burdenCharges.size() || incomeBudgetTypeIds.size() != otherIncomes.size()) {
            return "redirect:/budget-allocations?year=" + year + "&error=invalid_input";
        }

        // その年度に実在する (budgetTypeId, targetCategory) の組み合わせのみ保存を許可する
        Set<String> validKeys = new java.util.HashSet<>();
        for (Project p : projectMapper.findFiltered(year, null, null, null, null, null)) {
            Integer bt = p.getBudgetTypeId();
            String cat = p.getTargetCategory();
            if (bt == null || cat == null || cat.isBlank()) continue;
            validKeys.add(bt + "_" + cat);
        }
        for (int i = 0; i < budgetTypeIds.size(); i++) {
            Integer bt = budgetTypeIds.get(i);
            String cat = targetCategories.get(i);
            if (bt == null || cat == null || cat.isBlank() || !validKeys.contains(bt + "_" + cat)) {
                return "redirect:/budget-allocations?year=" + year + "&error=invalid_input";
            }
        }

        // 既知の補助金区分・重複行チェック（負担金・その他収入）
        Set<Integer> knownTypeIds = new java.util.HashSet<>();
        for (BudgetType t : budgetTypeMapper.findAll()) knownTypeIds.add(t.getId());
        Set<Integer> seenIncomeTypes = new java.util.HashSet<>();
        for (Integer bt : incomeBudgetTypeIds) {
            if (bt == null || !knownTypeIds.contains(bt) || !seenIncomeTypes.add(bt)) {
                return "redirect:/budget-allocations?year=" + year + "&error=invalid_input";
            }
        }

        // 書込み開始前に全件検証する（空欄=更新しない を表す null と、不正値の区別）
        List<Long> parsedAllocationAmounts = new ArrayList<>();
        for (String raw : allocatedAmounts) {
            ParsedAmount parsed = parseNullableAmount(raw);
            if (!parsed.valid) {
                return "redirect:/budget-allocations?year=" + year + "&error=invalid_amount";
            }
            parsedAllocationAmounts.add(parsed.value);
        }
        List<Long> parsedBurdenCharges = new ArrayList<>();
        List<Long> parsedOtherIncomes = new ArrayList<>();
        for (int i = 0; i < incomeBudgetTypeIds.size(); i++) {
            ParsedAmount burden = parseNullableAmount(burdenCharges.get(i));
            ParsedAmount other = parseNullableAmount(otherIncomes.get(i));
            if (!burden.valid || !other.valid) {
                return "redirect:/budget-allocations?year=" + year + "&error=invalid_amount";
            }
            parsedBurdenCharges.add(burden.value);
            parsedOtherIncomes.add(other.value);
        }

        // 空欄（null）の行・列は更新リストへ入れない。既存値は一切触らない。
        List<BudgetAllocation> allocationUpdates = new ArrayList<>();
        for (int i = 0; i < budgetTypeIds.size(); i++) {
            Long amount = parsedAllocationAmounts.get(i);
            if (amount == null) continue; // 空欄 = 既存の内示額を変更しない
            BudgetAllocation a = new BudgetAllocation();
            a.setFiscalYear(year);
            a.setBudgetTypeId(budgetTypeIds.get(i));
            a.setTargetCategory(targetCategories.get(i));
            a.setAllocatedAmount(amount);
            allocationUpdates.add(a);
        }

        // 負担金・その他収入は行単位ではなく列単位で「更新しない」を保持する必要があるため、
        // 既存値を取得し、空欄の列だけ既存値をそのまま引き継いでマージする（Mapper変更なしで実現）。
        Map<Integer, YearlyBudgetIncome> existingIncome = new HashMap<>();
        for (YearlyBudgetIncome inc : yearlyBudgetIncomeMapper.findByFiscalYear(year)) {
            existingIncome.put(inc.getBudgetTypeId(), inc);
        }
        List<YearlyBudgetIncome> incomeUpdates = new ArrayList<>();
        for (int i = 0; i < incomeBudgetTypeIds.size(); i++) {
            Long burden = parsedBurdenCharges.get(i);
            Long other = parsedOtherIncomes.get(i);
            if (burden == null && other == null) continue; // 両方空欄 = 何も変更しない

            Integer bt = incomeBudgetTypeIds.get(i);
            YearlyBudgetIncome existing = existingIncome.get(bt);
            Long finalBurden = burden != null ? burden : (existing != null ? existing.getBurdenCharge() : null);
            Long finalOther = other != null ? other : (existing != null ? existing.getOtherIncome() : null);

            YearlyBudgetIncome inc = new YearlyBudgetIncome();
            inc.setFiscalYear(year);
            inc.setBudgetTypeId(bt);
            inc.setBurdenCharge(finalBurden);
            inc.setOtherIncome(finalOther);
            incomeUpdates.add(inc);
        }

        // 内示額・負担金その他収入を1トランザクションで実行。Mapper例外なら両表ともロールバック。
        budgetSaveService.saveAll(allocationUpdates, incomeUpdates);

        return "redirect:/budget-allocations?year=" + year + "&saved=1";
    }

    // ===== Cycle 28 Take3: 負担金・その他収入の一括保存（年度×補助金区分単位） =====
    @PostMapping("/save-income")
    public String saveIncome(@RequestParam("year") int year,
                             @RequestParam(value = "incomeBudgetTypeIds", required = false) List<Integer> budgetTypeIds,
                             @RequestParam(value = "burdenCharges", required = false) List<String> burdenCharges,
                             @RequestParam(value = "otherIncomes", required = false) List<String> otherIncomes) {
        if (budgetTypeIds == null || burdenCharges == null || otherIncomes == null
                || budgetTypeIds.size() != burdenCharges.size() || budgetTypeIds.size() != otherIncomes.size()) {
            return "redirect:/budget-allocations?year=" + year + "&error=invalid_input";
        }

        // 未知の補助金区分・重複行は保存前にエラーとする
        Set<Integer> knownTypeIds = new java.util.HashSet<>();
        for (BudgetType t : budgetTypeMapper.findAll()) knownTypeIds.add(t.getId());
        Set<Integer> seen = new java.util.HashSet<>();
        for (Integer bt : budgetTypeIds) {
            if (bt == null || !knownTypeIds.contains(bt) || !seen.add(bt)) {
                return "redirect:/budget-allocations?year=" + year + "&error=invalid_input";
            }
        }

        List<YearlyBudgetIncome> rows = new ArrayList<>();
        for (int i = 0; i < budgetTypeIds.size(); i++) {
            ParsedAmount burden = parseNullableAmount(burdenCharges.get(i));
            ParsedAmount other = parseNullableAmount(otherIncomes.get(i));
            if (!burden.valid || !other.valid) {
                // 不正入力（負数・小数・数値変換不可）は1件でもあれば全区分とも保存しない
                return "redirect:/budget-allocations?year=" + year + "&error=invalid_amount";
            }
            YearlyBudgetIncome income = new YearlyBudgetIncome();
            income.setFiscalYear(year);
            income.setBudgetTypeId(budgetTypeIds.get(i));
            income.setBurdenCharge(burden.value);
            income.setOtherIncome(other.value);
            rows.add(income);
        }

        // 3区分を1トランザクションで保存。途中失敗時は全区分ロールバック（YearlyBudgetIncomeService側）
        yearlyBudgetIncomeService.saveAll(rows);
        return "redirect:/budget-allocations?year=" + year + "&saved=income";
    }

    /**
     * キー配列（budgetTypeIds等）がちょうど1件で、対応する値配列がSpringの単一空文字収縮により
     * 空リストになっている場合だけ、要素1件の空文字リストへ復元する。それ以外（null、行数不一致、
     * 複数行）はそのまま返し、後続の通常のnull/サイズ検証に委ねる。
     */
    private List<String> restoreSingleBlankElement(List<?> keys, List<String> values) {
        if (keys != null && keys.size() == 1 && values != null && values.isEmpty()) {
            return Collections.singletonList("");
        }
        return values;
    }

    /**
     * 負担金・その他収入用。カンマ区切り除去後、空欄は明示的にNULL（valid=true, value=null）として
     * 保持する。負数・小数・数値変換不可はvalid=falseとし、呼び出し元で保存全体を中止させる。
     */
    private ParsedAmount parseNullableAmount(String raw) {
        ParsedAmount result = new ParsedAmount();
        if (raw == null || raw.isBlank()) {
            result.valid = true;
            result.value = null;
            return result;
        }
        String cleaned = raw.replace(",", "").trim();
        if (cleaned.contains(".") || cleaned.contains(",")) {
            result.valid = false;
            return result;
        }
        try {
            long v = Long.parseLong(cleaned);
            if (v < 0) {
                result.valid = false;
                return result;
            }
            result.valid = true;
            result.value = v;
            return result;
        } catch (NumberFormatException e) {
            result.valid = false;
            return result;
        }
    }

    private static class ParsedAmount {
        boolean valid;
        Long value;
    }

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

    public static class AllocationRow {
        private int budgetTypeId;
        private String budgetTypeLabel;
        private String targetCategory;
        private Long allocatedAmount;

        public int getBudgetTypeId() { return budgetTypeId; }
        public void setBudgetTypeId(int budgetTypeId) { this.budgetTypeId = budgetTypeId; }
        public String getBudgetTypeLabel() { return budgetTypeLabel; }
        public void setBudgetTypeLabel(String budgetTypeLabel) { this.budgetTypeLabel = budgetTypeLabel; }
        public String getTargetCategory() { return targetCategory; }
        public void setTargetCategory(String targetCategory) { this.targetCategory = targetCategory; }
        public Long getAllocatedAmount() { return allocatedAmount; }
        public void setAllocatedAmount(Long allocatedAmount) { this.allocatedAmount = allocatedAmount; }
    }

    public static class IncomeRow {
        private int budgetTypeId;
        private String budgetTypeLabel;
        private Long burdenCharge;
        private Long otherIncome;

        public int getBudgetTypeId() { return budgetTypeId; }
        public void setBudgetTypeId(int budgetTypeId) { this.budgetTypeId = budgetTypeId; }
        public String getBudgetTypeLabel() { return budgetTypeLabel; }
        public void setBudgetTypeLabel(String budgetTypeLabel) { this.budgetTypeLabel = budgetTypeLabel; }
        public Long getBurdenCharge() { return burdenCharge; }
        public void setBurdenCharge(Long burdenCharge) { this.burdenCharge = burdenCharge; }
        public Long getOtherIncome() { return otherIncome; }
        public void setOtherIncome(Long otherIncome) { this.otherIncome = otherIncome; }
    }
}
