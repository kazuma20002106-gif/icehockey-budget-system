package com.miyazaki.icehockey.budgetsystem.service;

/**
 * ガソリン単価（円/km）が1〜999の範囲外、または未入力だった場合に投げる例外（Cycle 38）。
 * ProjectService.saveProject() の@Transactionalメソッド内で投げることで、
 * 事業本体（projects）・参加者・経費・既定単価のすべてを確実にロールバックさせる。
 */
public class InvalidTransportRateException extends RuntimeException {
    public InvalidTransportRateException(String message) {
        super(message);
    }
}
