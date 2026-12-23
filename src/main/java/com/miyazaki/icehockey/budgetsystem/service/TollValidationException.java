package com.miyazaki.icehockey.budgetsystem.service;

/**
 * Cycle 46: 有料道路代明細の検証失敗（金額範囲外・区間長超過・非自家用車での入力・
 * 金額>0かつ区間空欄）、または旧データの未確認二重計上リスクを確認せずに保存しようとした場合に投げる例外。
 * ProjectService.saveProject() の@Transactionalメソッド内で投げることで、
 * 事業本体（projects）・参加者・経費・有料道路代明細・既定単価のすべてを確実にロールバックさせる。
 */
public class TollValidationException extends RuntimeException {
    public TollValidationException(String message) {
        super(message);
    }
}
