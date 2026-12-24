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
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take10差し戻し NG-35是正: 「Aのcommit後からHTTP応答をAが処理する前にBが更新する」
 * という第二の順序を、実HTTP3回（A実トグル→B更新→A実削除/実一括削除）で再現する。
 * Aに返る版は常にA自身の版であり、その版が既にB更新後の実DBの版より古くなっているため、
 * その版のままAが削除を試みると安全停止し、Bの更新内容が消えないことを検証する。
 * 比較対象として、Bの割込みが一切ない場合はA自身のトグル後版での削除が正常に成功することも確認する。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class ActivityControllerNg35SecondOrderDeleteConflictTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    // delete/bulk-delete は"redirect:"によるHTTP 302を返すため、既定のRestTemplateが
    // リダイレクトを自動追従してしまうと最終応答が200になり、3xx・Locationヘッダーを
    // 検証できない。この用途専用に、リダイレクトを追従しないRestTemplateを使う。
    private final RestTemplate noRedirectRestTemplate = new RestTemplate(new SimpleClientHttpRequestFactory() {
        @Override
        protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
            super.prepareConnection(connection, httpMethod);
            connection.setInstanceFollowRedirects(false);
        }
    });

    @Test
    void screenA_togglesThenScreenB_updatesBeforeA_singleDelete_isRejected_andKeepsBsData() {
        int id = runInNewTransaction(this::createProject);
        try {
            // 1. 画面A: 実HTTPで印刷状態トグル。この時点でサーバー側commitが完了し、
            //    応答にはA自身の新しい版(1)が入る(Bの版ではない)。
            int versionAfterAToggle = toggleViaHttp(id, 0, true);
            assertEquals(1, versionAfterAToggle,
                    "Aのトグル応答に返る版はA自身のcommit結果でなければならない");

            // 2. 画面B: Aのcommit後・Aが応答を処理する前に、別の操作で同じ行を更新してcommitする。
            runInNewTransaction(() -> {
                Project p = projectMapper.findById(id);
                p.setEditVersion(versionAfterAToggle);
                p.setName("画面Bが割込みで保存した活動名");
                projectMapper.updateWithVersionCheck(p);
                return null;
            });

            // 3. 画面A: 自分のトグル応答で受け取った版(1)のまま、実HTTPで単独削除を試みる。
            //    実DBは既にBにより版2へ進んでいるため、版1は古く、安全停止しなければならない。
            MultiValueMap<String, String> deleteForm = new LinkedMultiValueMap<>();
            deleteForm.add("editVersion", String.valueOf(versionAfterAToggle));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<String> deleteResponse = noRedirectRestTemplate.postForEntity(
                    "http://localhost:" + port + "/activity/" + id + "/delete",
                    new HttpEntity<>(deleteForm, headers), String.class);

            assertTrue(deleteResponse.getStatusCode().is3xxRedirection());
            assertTrue(deleteResponse.getHeaders().getLocation().toString().contains("error=delete_conflict"),
                    "Aが保持する古い版での単独削除は安全停止(delete_conflict)でなければならない");

            Project afterConflict = runInNewTransaction(() -> projectMapper.findById(id));
            assertNotNull(afterConflict, "版不一致で削除が安全停止した場合、行は残っていなければならない");
            assertEquals("画面Bが割込みで保存した活動名", afterConflict.getName(),
                    "Bが割込みで保存した内容が削除試行によって失われてはならない");
            assertEquals(2, afterConflict.getEditVersion(), "Bの更新による版2が維持されていなければならない");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
    }

    @Test
    void screenA_togglesThenScreenB_updatesBeforeA_bulkDelete_isRejected_andKeepsBsData() {
        int id = runInNewTransaction(this::createProject);
        try {
            int versionAfterAToggle = toggleViaHttp(id, 0, true);
            assertEquals(1, versionAfterAToggle);

            runInNewTransaction(() -> {
                Project p = projectMapper.findById(id);
                p.setEditVersion(versionAfterAToggle);
                p.setName("画面Bが一括削除直前に割込みで保存した活動名");
                projectMapper.updateWithVersionCheck(p);
                return null;
            });

            // 画面A: 一括削除画面でも、自分のトグル応答で受け取った版(1)のまま一括削除を試みる。
            MultiValueMap<String, String> bulkDeleteForm = new LinkedMultiValueMap<>();
            bulkDeleteForm.add("projectIds", String.valueOf(id));
            bulkDeleteForm.add("editVersions", String.valueOf(versionAfterAToggle));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<String> bulkDeleteResponse = noRedirectRestTemplate.postForEntity(
                    "http://localhost:" + port + "/activity/bulk/delete",
                    new HttpEntity<>(bulkDeleteForm, headers), String.class);

            assertTrue(bulkDeleteResponse.getStatusCode().is3xxRedirection());
            assertTrue(bulkDeleteResponse.getHeaders().getLocation().toString().contains("error=delete_conflict"),
                    "Aが保持する古い版での一括削除は安全停止(delete_conflict)でなければならない");

            Project afterConflict = runInNewTransaction(() -> projectMapper.findById(id));
            assertNotNull(afterConflict, "版不一致で一括削除が安全停止した場合、行は残っていなければならない");
            assertEquals("画面Bが一括削除直前に割込みで保存した活動名", afterConflict.getName(),
                    "Bが割込みで保存した内容が一括削除試行によって失われてはならない");
            assertEquals(2, afterConflict.getEditVersion());
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
    }

    @Test
    void screenA_togglesThenDeletesImmediately_withNoInterveningUpdate_succeeds() {
        // 比較対象: Bの割込みが一切ない場合、A自身のトグル応答の版での削除は正常に成功する
        // （版照合自体が過剰に厳しく、無関係な理由で止まっていないことの確認）。
        int id = runInNewTransaction(this::createProject);
        boolean deleted = false;
        try {
            int versionAfterAToggle = toggleViaHttp(id, 0, true);
            assertEquals(1, versionAfterAToggle);

            MultiValueMap<String, String> deleteForm = new LinkedMultiValueMap<>();
            deleteForm.add("editVersion", String.valueOf(versionAfterAToggle));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<String> deleteResponse = noRedirectRestTemplate.postForEntity(
                    "http://localhost:" + port + "/activity/" + id + "/delete",
                    new HttpEntity<>(deleteForm, headers), String.class);

            assertTrue(deleteResponse.getStatusCode().is3xxRedirection());
            assertFalse(deleteResponse.getHeaders().getLocation().toString().contains("error=delete_conflict"),
                    "割込みがない場合、A自身のトグル応答の版での削除は競合停止してはならない");

            Project afterDelete = runInNewTransaction(() -> projectMapper.findById(id));
            assertNull(afterDelete, "割込みがない場合、削除は実際に行われなければならない");
            deleted = true;
        } finally {
            if (!deleted) {
                runInNewTransaction(() -> {
                    projectMapper.delete(id);
                    return null;
                });
            }
        }
    }

    @SuppressWarnings("unchecked")
    private int toggleViaHttp(int id, int currentVersion, boolean isPrinted) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("projectId", String.valueOf(id));
        form.add("isPrinted", String.valueOf(isPrinted));
        form.add("editVersion", String.valueOf(currentVersion));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        ResponseEntity<Map> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/activity/print-status",
                new HttpEntity<>(form, headers), Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        return ((Number) response.getBody().get("editVersion")).intValue();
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
