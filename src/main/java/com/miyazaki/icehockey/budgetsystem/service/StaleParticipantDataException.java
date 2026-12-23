package com.miyazaki.icehockey.budgetsystem.service;

/**
 * Dex(P4) NG-2: 保存されたparticipants/expensesの行IDが、この活動に現在実在する参加者と
 * 一致しない（存在しないID・他活動のID・同一IDの重複使用）、または画面が古く安定IDを
 * 一切送っていない（現在DBに参加者がいるのに送信行が全て新規行扱い）場合に投げる例外。
 * ProjectService.saveProject() の@Transactionalメソッド内で投げることで、事業本体・参加者・
 * 経費・有料道路代明細・既定単価のすべてを確実にロールバックさせる（未確認データの誤確定・
 * 他人の明細への誤付替えを防ぐ）。
 */
public class StaleParticipantDataException extends RuntimeException {
    public StaleParticipantDataException(String message) {
        super(message);
    }
}
