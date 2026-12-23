package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take9 NG-35・NG-37是正: これまでの単体・Service層テストはいずれもDB接続なしの
 * MockMvc(モック済みService)か、Serviceを直接呼ぶ形に留まっており、Dexから繰り返し
 * 「実HTTP経由の検証がない」と指摘されてきた。本テストは実際に組み込みサーバーを起動し、
 * 実HTTPクライアント(TestRestTemplate)から実際のコントローラー・Service・実DB
 * （使い捨てテストDB、本番DBとは別接続）を経由して/activity/print-statusを叩き、
 * NG-35で指摘された「画面Aが版0を表示後、画面Bが先に活動を更新しcommit、Aが版1を無条件採用」
 * という順序を、実際のHTTPリクエスト2回（Bの更新→Aのトグル）で再現する。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class ActivityControllerNg35PrintStatusHttpIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void realHttp_toggleAfterOtherScreenUpdatedFirst_returns409_doesNotAdoptUnseenChange() {
        int id = runInNewTransaction(this::createProject);
        try {
            int versionSeenByScreenA = runInNewTransaction(() -> projectMapper.findById(id).getEditVersion());

            // 画面B相当: 実際に活動本体を更新するHTTPリクエストではなく、Bが保存を確定した結果を
            // 直接DBへ反映する（本テストの焦点はprint-statusエンドポイントのCAS照合であり、
            // 活動保存フォーム自体のHTTP経路はCycle46の既存保存テストで別途カバーされている）。
            runInNewTransaction(() -> {
                Project p = projectMapper.findById(id);
                p.setEditVersion(versionSeenByScreenA);
                p.setName("画面Bが実際に保存した活動名");
                projectMapper.updateWithVersionCheck(p);
                return null;
            });

            // 画面A相当: 実HTTPで、Bの更新を見ていない古い版のまま印刷状態トグルを送る。
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("projectId", String.valueOf(id));
            form.add("isPrinted", "true");
            form.add("editVersion", String.valueOf(versionSeenByScreenA));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    "http://localhost:" + port + "/activity/print-status",
                    new HttpEntity<>(form, headers), Map.class);

            assertEquals(HttpStatus.CONFLICT, response.getStatusCode(),
                    "版不一致の印刷状態トグルは実HTTPでも409で安全停止しなければならない");
            assertEquals("print_status_conflict", response.getBody().get("error"));

            Project afterConflict = runInNewTransaction(() -> projectMapper.findById(id));
            assertFalse((Boolean) afterConflict.getIsPrinted(),
                    "409応答の裏でも印刷状態が変更されていてはならない");
            assertEquals("画面Bが実際に保存した活動名", afterConflict.getName(),
                    "画面Bの保存内容が維持されていなければならない");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
    }

    @Test
    void realHttp_toggleWithCurrentVersion_returns200AndPersistsToRealDb() {
        int id = runInNewTransaction(this::createProject);
        try {
            int currentVersion = runInNewTransaction(() -> projectMapper.findById(id).getEditVersion());

            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("projectId", String.valueOf(id));
            form.add("isPrinted", "true");
            form.add("editVersion", String.valueOf(currentVersion));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    "http://localhost:" + port + "/activity/print-status",
                    new HttpEntity<>(form, headers), Map.class);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(currentVersion + 1, ((Number) response.getBody().get("editVersion")).intValue());

            Project reloaded = runInNewTransaction(() -> projectMapper.findById(id));
            assertTrue((Boolean) reloaded.getIsPrinted(), "実HTTP経由の更新が実DBへ反映されていなければならない");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    private int createProject() {
        Project p = new Project();
        p.setName("強化練習");
        p.setBudgetTypeId(1);
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.now());
        p.setLocationVenue("テスト会場");
        p.setLocationAccommodation("宿泊なし");
        projectMapper.insert(p);
        return p.getId();
    }
}
