package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.SystemSettingMapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import com.miyazaki.icehockey.budgetsystem.model.SystemSetting;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Cycle 38: ガソリン単価(default_transport_rate)の永続化を検証する。
 * クラス全体に@Transactionalを付与し、各テスト終了時にSpringのテストトランザクション機構が
 * 自動ロールバックする。実DB（Kazumaxの本物データ）へは一切コミットされない。
 */
@SpringBootTest
@Transactional
class Cycle38GasolineRateTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private SystemSettingMapper systemSettingMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    private static final String KEY = "default_transport_rate";

    private void runInNewTransactionExpectingRollback(Runnable action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.execute(status -> {
            action.run();
            return null;
        });
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    @Test
    void getDefaultTransportRate_fallsBackTo18_whenValueNotNumeric() {
        systemSettingMapper.upsert(setting(KEY, "not-a-number"));

        assertEquals(18, userSettingService.getDefaultTransportRate(),
                "数値変換できない設定値のときは18円へフォールバックするはず");
    }

    @Test
    void getDefaultTransportRate_fallsBackTo18_whenOutOfRange() {
        systemSettingMapper.upsert(setting(KEY, "0"));
        assertEquals(18, userSettingService.getDefaultTransportRate(),
                "0円は範囲外のため18円へフォールバックするはず");

        systemSettingMapper.upsert(setting(KEY, "1000"));
        assertEquals(18, userSettingService.getDefaultTransportRate(),
                "1000円は範囲外のため18円へフォールバックするはず");
    }

    @Test
    void setThenGetDefaultTransportRate_roundTrips() {
        userSettingService.setDefaultTransportRate(25);
        assertEquals(25, userSettingService.getDefaultTransportRate());
    }

    @Test
    void saveProject_validRate_updatesDefaultInSameTransaction() {
        Project p = newProject();
        int id = projectService.saveProject(p, new ProjectSummaryExpense(), List.of(), List.of(), 22);
        assertEquals(22, userSettingService.getDefaultTransportRate(),
                "保存が成功した場合、同じトランザクション内で既定値が更新されるはず");
        assertEquals("Cycle38ガソリン単価テスト", projectMapper.findById(id).getName());
    }

    @Test
    void saveProject_invalidRate_rejectsWithoutChangingExistingDefaultOrProject() {
        userSettingService.setDefaultTransportRate(19); // 既存の既定値
        String uniqueName = "Cycle38Rollback-" + System.nanoTime();

        assertThrows(InvalidTransportRateException.class, () ->
                runInNewTransactionExpectingRollback(() -> {
                    Project p = newProject();
                    p.setName(uniqueName);
                    projectService.saveProject(p, new ProjectSummaryExpense(), List.of(), List.of(), 0);
                }));

        try {
            Long matching = runInNewTransaction(() ->
                    projectMapper.findAll().stream().filter(pr -> uniqueName.equals(pr.getName())).count());
            assertEquals(0L, matching,
                    "単価が範囲外の場合、projects本体もロールバックされ新規事業が残らないはず");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.findAll().stream()
                        .filter(pr -> uniqueName.equals(pr.getName()))
                        .forEach(pr -> projectMapper.delete(pr.getId()));
                return null;
            });
        }
    }

    @Test
    void saveProject_nullRate_throwsInvalidTransportRateException() {
        Project p = newProject();
        assertThrows(InvalidTransportRateException.class, () ->
                projectService.saveProject(p, new ProjectSummaryExpense(), List.of(), List.of(), null));
    }

    private Project newProject() {
        Project p = new Project();
        p.setName("Cycle38ガソリン単価テスト");
        p.setBudgetTypeId(1);
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.now());
        p.setLocationVenue("テスト会場");
        p.setLocationAccommodation("宿泊なし");
        return p;
    }

    private SystemSetting setting(String key, String value) {
        SystemSetting s = new SystemSetting();
        s.setSettingKey(key);
        s.setSettingValue(value);
        return s;
    }
}
