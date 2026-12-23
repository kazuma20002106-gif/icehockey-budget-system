package com.miyazaki.icehockey.budgetsystem.service;

/**
 * Dex(P2) cycle_46_concurrency_contract / P4 NG-19: 活動本体(projects)の楽観版(edit_version)が、
 * クライアントが編集画面を開いた時点の値から他の保存によって既に進んでいた（同時編集の競合）場合に
 * 投げる例外。StaleParticipantDataExceptionのサブクラスとして扱い、既存の例外処理（保存全体の
 * ロールバック）をそのまま使う。参加者ID集合の不一致（NG-14/NG-18）とは別の、行全体の版不一致を示す。
 */
public class ConcurrentEditConflictException extends StaleParticipantDataException {
    public ConcurrentEditConflictException(String message) {
        super(message);
    }
}
