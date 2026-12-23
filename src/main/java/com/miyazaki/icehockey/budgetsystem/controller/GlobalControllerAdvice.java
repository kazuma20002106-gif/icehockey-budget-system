package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.model.ExpenseAmountOverflowException;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class GlobalControllerAdvice {

    @Autowired private UserSettingService userSettingService;

    @ModelAttribute
    public void addGlobalAttributes(Model model, HttpServletRequest request) {
        try {
            model.addAttribute("users", userSettingService.getAllUsers());
            model.addAttribute("activeUser", userSettingService.getActiveUser());
        } catch (Exception e) {
            model.addAttribute("users", java.util.Collections.emptyList());
            model.addAttribute("activeUser", null);
        }
        model.addAttribute("currentRequestUri", request.getRequestURI());
    }

    /**
     * Dex(P4) NG-17: Expense.aggregate()のオーバーフロー安全停止(NG-10是正)は、活動一覧・
     * ダッシュボード・出力プレビュー・ダウンロードなど多くの読み取り経路から共通で呼ばれるため、
     * 個別Controllerごとにcatchするのではなくここで一括して案内する。金額は変更されていない
     * （読み取り専用の集計でのみ発生し得る例外であり、DB書き込みは行っていない）。
     */
    @ExceptionHandler(ExpenseAmountOverflowException.class)
    public String handleAmountOverflow() {
        return "redirect:/activity?error=amount_overflow";
    }
}
