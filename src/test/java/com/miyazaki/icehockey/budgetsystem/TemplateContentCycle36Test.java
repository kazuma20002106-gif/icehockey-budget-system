package com.miyazaki.icehockey.budgetsystem;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cycle 36: F-1(通常出力画面から旧2-2選択肢を削除)・F-4(報償費を可視入力化)の
 * テンプレートHTML内容を、Spring コンテキストを起動せず静的にファイル内容だけで検証する。
 */
class TemplateContentCycle36Test {

    private String readTemplate(String path) throws IOException {
        try (InputStream is = new ClassPathResource(path).getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ===== F-1: 通常出力画面から旧「様式2-2」選択肢を削除 =====

    @Test
    void exportIndex_doesNotOfferLegacyForm22Option() throws IOException {
        String html = readTemplate("templates/export/index.html");
        assertFalse(html.contains("value=\"2-2\""),
                "通常出力画面の出力様式セレクトから value=\"2-2\" (旧様式2-2) の選択肢が削除されていること");
    }

    @Test
    void exportIndex_stillOffersForm24Form25Form26AndAll() throws IOException {
        String html = readTemplate("templates/export/index.html");
        assertTrue(html.contains("value=\"2-4\""), "様式2-4は引き続き選択可能であること");
        assertTrue(html.contains("value=\"2-5\""), "様式2-5は引き続き選択可能であること");
        assertTrue(html.contains("value=\"2-6\""), "様式2-6は引き続き選択可能であること");
        assertTrue(html.contains("value=\"all\""), "まとめて出力は引き続き選択可能であること");
    }

    @Test
    void exportIndex_guidesToAnnualExportForOfficialForm22() throws IOException {
        String html = readTemplate("templates/export/index.html");
        assertTrue(html.contains("年度末決算ファイル出力へ進む"),
                "正式な様式2-2は年度末決算ファイル出力から作成する旨の導線が残っていること");
    }

    // ===== F-4: 報償費を施設その他経費で可視入力化 =====

    @Test
    void activityForm_compensationCostIsVisibleNumberInput_notHidden() throws IOException {
        String html = readTemplate("templates/activity/form.html");
        assertFalse(html.contains("type=\"hidden\" name=\"summary.compensationCost\""),
                "summary.compensationCostはもうhidden inputであってはならない");
        assertTrue(html.contains("name=\"summary.compensationCost\" min=\"0\""),
                "summary.compensationCostはtype=numberの可視inputとして存在すること");
    }

    @Test
    void activityForm_compensationCostNameAppearsExactlyOnce() throws IOException {
        String html = readTemplate("templates/activity/form.html");
        int count = html.split("name=\"summary\\.compensationCost\"", -1).length - 1;
        assertTrue(count == 1, "summary.compensationCostのname属性はフォーム内に1つだけであること（重複禁止）。実際: " + count);
    }

    @Test
    void activityForm_compensationCostHasLabel() throws IOException {
        String html = readTemplate("templates/activity/form.html");
        assertTrue(html.contains("報償費（円）"), "報償費のラベルが表示されていること");
    }
}
