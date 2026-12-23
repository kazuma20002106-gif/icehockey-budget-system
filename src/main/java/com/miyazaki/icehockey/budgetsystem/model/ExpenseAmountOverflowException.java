package com.miyazaki.icehockey.budgetsystem.model;

/**
 * Dex(P4) NG-10是正: Expense.aggregate()の合算値がInteger範囲を超える場合に投げる。
 * 以前は(int)キャストでInteger.MAX_VALUEへ飽和させていたが、これは金額を無断で丸めて
 * 後続処理（画面表示・Excel出力）へ誤った値を流すことになり、PROJECT_RULES.md「全体の数値に
 * 関する部分は絶対に間違いがあってはならない」に反する。
 * aggregate()はこの例外を投げることで、丸めた値を返す代わりに呼び出し元（一覧・プレビュー・
 * ダッシュボード・Excel出力のいずれも、まだ何もHTTPレスポンスへ書き出していない段階で
 * aggregate()を呼ぶ）を直ちに停止させる。
 */
public class ExpenseAmountOverflowException extends RuntimeException {
    public ExpenseAmountOverflowException(String message) {
        super(message);
    }
}
