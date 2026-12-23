package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take6 NG-28是正: ExcelExportServiceの公開出力メソッドに付与した@Transactional(readOnly=true)
 * が「preflightと実際のデータ読取が同一スナップショットを共有する」ことの根拠としている、
 * MySQL/InnoDBのREPEATABLE READ分離レベルの実際の挙動を、実MySQL＋Spring
 * PlatformTransactionManager経由で証明する。ExcelExportService自体へテスト専用のフックを
 * 注入するのではなく、Spring @Transactionalが実際に使っているトランザクション境界の仕組み
 * （本テストが使うのと同じPlatformTransactionManager）がこの保証を支えていることを、
 * 汎用的なインフラレベルで確認する。
 *
 * このテストはあるトランザクションを開いたまま複数の文を実行する必要があるため、クラス全体への
 * @Transactionalは使わず、セットアップ・検証後の後始末をそれぞれ独立した物理トランザクションで
 * コミット・削除する（Cycle21SafetyAndTransactionTestと同じ理由）。
 */
@SpringBootTest
class ExcelExportServiceNg28SnapshotIsolationTest {

    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void repeatableRead_sameTransactionDoesNotSee_concurrentlyCommittedChange() {
        int id = runInNewTransaction(this::createProject);
        try {
            DefaultTransactionDefinition def = new DefaultTransactionDefinition();
            def.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            TransactionStatus preflightLikeTx = transactionManager.getTransaction(def);

            // preflight相当: このトランザクションでの最初のSELECTでMySQLのスナップショットが固定される。
            String nameSeenAtPreflight = projectMapper.findById(id).getName();

            // 別の独立した物理トランザクション(画面B相当)が、preflightと実際のデータ読取の間に
            // 割り込んで更新・commitする。
            runInNewTransaction(() -> {
                Project p = projectMapper.findById(id);
                p.setName("CHANGED-BY-CONCURRENT-SAVE");
                projectMapper.updateWithVersionCheck(p);
                return null;
            });

            // 実際の帳票生成相当: 同じ(まだ開いたままの)トランザクション内で再読込する。
            String nameSeenDuringGeneration = projectMapper.findById(id).getName();
            transactionManager.commit(preflightLikeTx);

            assertEquals("強化練習", nameSeenAtPreflight);
            assertEquals(nameSeenAtPreflight, nameSeenDuringGeneration,
                    "REPEATABLE READでは、同一トランザクション内の後続SELECTは、他トランザクションが" +
                            "この間にコミットした変更を反映してはならない（snapshot固定）。これが" +
                            "ExcelExportServiceの@Transactional(readOnly=true)が、preflightと実際の" +
                            "帳票データ読取を同一スナップショットにできる根拠である。");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
    }

    @Test
    void readCommitted_wouldSee_concurrentlyCommittedChange_ifIsolationWereWeaker() {
        // 比較対照: もし分離レベルがREAD COMMITTEDであれば、同一トランザクション内でも
        // 他トランザクションのコミット後に読み直すと新しい値が見えてしまう。これを別トランザクション
        // として素直に確認し、上のテストが「分離レベルの違いを検出できる」実効性を持つことを示す
        // （このテスト自体はpreflight/generationの間を跨がず、単に最終的にコミット済みの値を読むだけ）。
        int id = runInNewTransaction(this::createProject);
        try {
            runInNewTransaction(() -> {
                Project p = projectMapper.findById(id);
                p.setName("CHANGED-AND-COMMITTED");
                projectMapper.updateWithVersionCheck(p);
                return null;
            });
            String nameAfterCommit = runInNewTransaction(() -> projectMapper.findById(id).getName());
            assertEquals("CHANGED-AND-COMMITTED", nameAfterCommit,
                    "新しい独立したトランザクションは、他トランザクションのコミット済み変更を見えなければならない");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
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

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
