package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseTollMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.ExpenseToll;
import com.miyazaki.icehockey.budgetsystem.model.Member;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ProjectService {

    @Autowired
    private ProjectMapper projectMapper;

    @Autowired
    private ProjectParticipantMapper participantMapper;

    @Autowired
    private ExpenseMapper expenseMapper;

    @Autowired
    private ExpenseTollMapper expenseTollMapper;

    @Autowired
    private ProjectSummaryExpenseMapper summaryExpenseMapper;

    @Autowired
    private MemberMapper memberMapper;

    @Autowired
    private UserSettingService userSettingService;

    /**
     * 対象活動の参加者のうち、1人でもExpenseが2件以上あればtrueを返す（Cycle 21）。
     * 「1参加者・1事業 = 1精算集約行」の前提が崩れている状態を検出し、
     * 編集画面が1件目だけを表示して残りを静かに握りつぶす・保存で消してしまう事故を防ぐために使う。
     * 読み取りのみで、DBは一切変更しない。
     */
    public boolean hasMultipleExpenses(int projectId) {
        List<ProjectParticipant> participants = participantMapper.findByProjectId(projectId);
        for (ProjectParticipant p : participants) {
            if (expenseMapper.findByProjectParticipantId(p.getId()).size() > 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * 活動の保存（新規・編集共通）を1トランザクションで行う（Cycle 21 P4 P1-1対応）。
     * 以前は Controller が projects の insert/update を先に（別トランザクションで）実行し、
     * 参加者・Expenseの保存だけを本Service内の@Transactionalに任せていたため、後段で失敗しても
     * projects本体だけがコミット済みのまま残り得た（新規なら空の事業、既存なら明細と矛盾した
     * 事業情報だけが残る部分保存）。既存活動のガード確認・projects保存・参加者/Expense再作成の
     * すべてをこのメソッド1つの中で行い、途中で例外が起きればprojectsを含めて全件ロールバックする。
     */
    @Transactional
    public int saveProject(Project project, ProjectSummaryExpense summary, List<ProjectParticipant> participants, List<Expense> expenses, Integer transportRate) {
        return saveProject(project, summary, participants, expenses, transportRate, null, null, null);
    }

    /**
     * Dex(P4) NG-14是正: baselineParticipantIdsCsv（フォームを開いた時点でDBに存在した参加者IDの
     * カンマ区切り一覧）と、deletedParticipantIdsCsv（この保存で利用者が画面上で明示的に削除した
     * 既存参加者IDのカンマ区切り一覧。removeRow()が追記し、baselineとは別のhidden input）の両方を
     * 受け取る版。既存活動（DBに参加者が1人以上いる活動）では、baselineが現在のDB状態と一致し、
     * かつ現在の行集合が「送信された既存行」∪「明示削除リスト」に過不足なく一致することまで
     * 検証する。baselineが渡されない（null）場合、既存活動では安全停止する（後方互換の弱い検査へは
     * 戻さない。新規活動にはそもそも保護対象がないため、この強い検査自体を行わない）。
     * 旧シグネチャはtoll削除リストなし(null)で委譲する。
     */
    @Transactional
    public int saveProject(Project project, ProjectSummaryExpense summary, List<ProjectParticipant> participants, List<Expense> expenses, Integer transportRate, String baselineParticipantIdsCsv, String deletedParticipantIdsCsv) {
        return saveProject(project, summary, participants, expenses, transportRate, baselineParticipantIdsCsv, deletedParticipantIdsCsv, null);
    }

    /**
     * Dex(P4) Take5 NG-22是正: deletedTollIdsCsv（この保存で利用者が画面上で明示的に削除した
     * 有料道路代明細IDのカンマ区切り一覧。removeTollRow()が追記）を追加で受け取る版。
     */
    @Transactional
    public int saveProject(Project project, ProjectSummaryExpense summary, List<ProjectParticipant> participants, List<Expense> expenses, Integer transportRate, String baselineParticipantIdsCsv, String deletedParticipantIdsCsv, String deletedTollIdsCsv) {
        boolean isNew = (project.getId() == null);
        // Cycle 38: ガソリン単価は1〜999円/kmのみ受け入れる。範囲外・未入力は保存全体を失敗させ、
        // 既存の活動・費用・既定値のいずれも変更しない（projects本体を含めて全件ロールバック）。
        if (transportRate == null || transportRate < 1 || transportRate > 999) {
            throw new InvalidTransportRateException("ガソリン単価は1〜999円/kmの範囲で入力してください。");
        }
        // HTMLのtextareaは「未入力」を空文字でしか表現できないため、無編集で保存しても
        // DBのNULLが空文字へ変わってしまう。空白のみの入力はNULLへ正規化し、既存のNULLを
        // 保存のたびに書き換えない（Cycle 21 Take3 P1-3対応）。
        if (project.getScheduleContent() != null && project.getScheduleContent().isBlank()) {
            project.setScheduleContent(null);
        }
        if (project.getProjectOutcome() != null && project.getProjectOutcome().isBlank()) {
            project.setProjectOutcome(null);
        }
        if (!isNew && hasMultipleExpenses(project.getId())) {
            throw new MultiExpenseGuardException(
                    "この活動は1人の参加者に対する支出データ（レシート）が複数登録されているため、安全のため保存できません。");
        }

        // Cycle 27: 活動日を様式2-4・2-5・2-6の期日・受領日の唯一の正とする。
        // 明示的な保存時にだけ、保存対象の参加者のexpenseDate/receiptDateを活動日へ正規化する
        // （画面を開いただけ・Excel出力だけではDBを書き換えない）。
        if (project.getEventDate() == null) {
            throw new IllegalArgumentException("活動日は必須です。");
        }
        if (expenses != null) {
            for (Expense e : expenses) {
                e.setExpenseDate(project.getEventDate());
                e.setReceiptDate(project.getEventDate());
            }
        }

        if (isNew) {
            projectMapper.insert(project);
            project.setEditVersion(0);
        } else {
            // Dex(P2) cycle_46_concurrency_contract / P4 NG-19: 編集画面を開いた時点でクライアントが
            // 受け取ったeditVersionを送り返させ、同一トランザクションで
            // 「UPDATE ... WHERE id=? AND edit_version=?」かつ版を一度だけ進める形でのみ更新を許可する。
            // 版が欠落・不一致なら、それ以降の参加者・経費の読取/削除/再作成へ一切進まず、ここで
            // 全件ロールバックする（他の保存が先にこの行を進めた、または版情報を持たない旧画面・
            // 改ざんPOST）。単にSELECTして比較するだけでは、読取と書込の間に競合が割り込める
            // （TOCTOU）ため、このUPDATE文自体の条件一致でのみ判定する。
            if (project.getEditVersion() == null) {
                throw new ConcurrentEditConflictException(
                        "この活動の保存に必要な版情報が不足しています。画面を再読み込みしてから保存し直してください。");
            }
            int updated = projectMapper.updateWithVersionCheck(project);
            if (updated != 1) {
                throw new ConcurrentEditConflictException(
                        "この活動は他の操作によって既に更新されています。別のタブ等で最新の内容を確認し、" +
                                "変更点を入力し直してから保存してください（今回の入力内容はいずれの項目も保存されていません）。");
            }
        }
        int projectId = project.getId();

        summary.setProjectId(projectId);
        saveProjectData(projectId, summary, participants, expenses, baselineParticipantIdsCsv, deletedParticipantIdsCsv, deletedTollIdsCsv);

        // Cycle 38: プロジェクト本体・参加者・経費の保存が成功した場合に限り、同じトランザクションで
        // ガソリン単価の既定値を更新する（次回以降の新規入力の初期値。保存済み交通費は再計算しない）。
        userSettingService.setDefaultTransportRate(transportRate);

        return projectId;
    }

    /**
     * Dex(P4) Take6 NG-28是正: このメソッドはprojects.edit_versionの楽観ロック(CAS)を一切通らずに
     * 参加者・経費・toll明細を書き換えられる。以前は4引数・6引数の委譲オーバーロードも含めて
     * publicだったため、将来productionコードが版チェックを素通りして直接呼び得る経路として残って
     * いた（Dex指摘: 「テストが使うから公開のまま安全検証なし」は不採用）。grep調査の結果、
     * 4引数・6引数の委譲版はテスト・本番ともに呼び出し元が一切なく(完全な死に経路)削除し、
     * 唯一の実体であるこの7引数版は、同一クラス内のsaveProject()（必ず先にprojects本体の
     * edit_version CASを通過させる）からしか呼べないようprivateへ変更する。
     */
    @Transactional
    private void saveProjectData(int projectId, ProjectSummaryExpense summary, List<ProjectParticipant> participants, List<Expense> expenses, String baselineParticipantIdsCsv, String deletedParticipantIdsCsv, String deletedTollIdsCsv) {
        // Update summary expense
        var existingSummary = summaryExpenseMapper.findByProjectId(projectId);
        if (existingSummary != null) {
            // Cycle 38 Stage2: 旅行雑費(travel_misc_cost/days)・駐車料(parking_cost)は新書式に
            // 入力欄がなく画面から除去したため、送信フォームのsummaryは常にnullで届く。
            // これらは今後この保存経路からは二度と更新しない項目として、既存値を必ず引き継ぐ
            // （0/nullで上書きしない。Cycle 21で確立した「フォームから消えた項目は無条件に
            // 上書きしない」パターンを踏襲）。
            summary.setParkingCost(existingSummary.getParkingCost());
            summary.setTravelMiscCost(existingSummary.getTravelMiscCost());
            summary.setTravelMiscDays(existingSummary.getTravelMiscDays());
            summary.setId(existingSummary.getId());
            summaryExpenseMapper.update(summary);
        } else {
            summaryExpenseMapper.insert(summary);
        }

        // Dex(P4) NG-2是正: 参加者・経費は毎回全削除→新IDで作り直すため、expense_tollsもCASCADEで消える。
        // 以前は氏名由来のmember_idで旧Expenseと対応付けていたが、氏名変更・同名・重複member_id・
        // 並替えで対応が崩れ、未確認データを誤ってCONFIRMEDにしたり他人の明細に付け替え得た。
        // 安定した行ID（participant.id）を基準に、削除前のDB現在値（クライアント送信値ではなく）と
        // 照合してから削除・再作成する。
        List<ProjectParticipant> currentParticipants = participantMapper.findByProjectId(projectId);
        Map<Integer, Expense> oldExpenseByParticipantId = new HashMap<>();
        java.util.Set<Integer> currentParticipantIds = new java.util.HashSet<>();
        for (ProjectParticipant cur : currentParticipants) {
            currentParticipantIds.add(cur.getId());
            List<Expense> oldExList = expenseMapper.findByProjectParticipantId(cur.getId());
            if (!oldExList.isEmpty()) {
                oldExpenseByParticipantId.put(cur.getId(), oldExList.get(0));
            }
        }

        // 事前検証: 削除する前に、送信された行IDがこの活動に実在する参加者か確認する。
        // 存在しないID・他活動のID・同一IDの重複使用は改ざんまたは競合とみなし、保存全体を拒否する。
        java.util.Set<Integer> submittedParticipantIds = new java.util.HashSet<>();
        for (ProjectParticipant p : participants) {
            if (p.getMemberName() == null || p.getMemberName().trim().isEmpty()) continue;
            int submittedId = p.getId();
            if (submittedId > 0) {
                if (!currentParticipantIds.contains(submittedId)) {
                    throw new StaleParticipantDataException(
                            "この活動の参加者情報が他の操作で変更されています。画面を再読み込みしてから保存し直してください。");
                }
                if (!submittedParticipantIds.add(submittedId)) {
                    throw new StaleParticipantDataException(
                            "同一の参加者行が重複して送信されました。画面を再読み込みしてから保存し直してください。");
                }
            }
        }

        // Dex(P4) NG-14是正: 旧NG-11是正（baselineと現在DB状態の集合一致）だけでは、A,Bの2名の
        // baselineと現在DBが共にA,Bで一致するのに送信行がAだけ、という同一のPOST形状が
        // 「利用者がBを画面で明示的に削除した場合」と「Bの送信が何らかの理由で欠落した場合」の
        // 両方で生じてしまい、区別できない（Dex指摘: 「同じPOST形状は両方の場合に生じるため、
        // P3『区別できる』という記載は成立しない」）。
        // この区別は、baselineとは別経路のhidden input（removeRow()が追記するdeletedParticipantIds、
        // 明示削除の証拠）をサーバーが検証して初めて成立する: 現在のDB行集合（＝baseline一致後は
        // currentParticipantIdsと同値）が「送信された既存行」∪「明示削除リスト」に過不足なく
        // 一致することを要求し、どちらにも現れないIDを「説明のつかない欠落」として拒否する。
        // 既存活動（DBに参加者が1人以上いる）でbaselineが渡されない場合は、この強い検査自体が
        // 行えないため、弱い検査へ後退させず安全停止する（hidden値だけを証拠として無条件に信用
        // せず、実データの保全を優先する）。新規活動（現在DBに参加者がいない）は保護対象がなく
        // この検査を行わない。
        if (!currentParticipants.isEmpty()) {
            if (baselineParticipantIdsCsv == null) {
                throw new StaleParticipantDataException(
                        "この活動の参加者情報を安全に保存するための情報が不足しています。画面を再読み込みしてから保存し直してください。");
            }
            java.util.Set<Integer> baselineIds = parseIdCsv(baselineParticipantIdsCsv, "参加者情報");
            if (!baselineIds.equals(currentParticipantIds)) {
                throw new StaleParticipantDataException(
                        "この活動の参加者情報が他の操作で変更されています。画面を再読み込みしてから保存し直してください。");
            }
            java.util.Set<Integer> deletedIds = parseIdCsv(
                    deletedParticipantIdsCsv != null ? deletedParticipantIdsCsv : "", "削除指定");
            for (int delId : deletedIds) {
                if (!baselineIds.contains(delId)) {
                    throw new StaleParticipantDataException(
                            "削除指定の参加者情報が不正です。画面を再読み込みしてから保存し直してください。");
                }
            }
            for (int delId : deletedIds) {
                if (submittedParticipantIds.contains(delId)) {
                    throw new StaleParticipantDataException(
                            "削除指定された参加者が送信内容にも含まれています。画面を再読み込みしてから保存し直してください。");
                }
            }
            java.util.Set<Integer> accountedFor = new java.util.HashSet<>(submittedParticipantIds);
            accountedFor.addAll(deletedIds);
            if (!accountedFor.equals(baselineIds)) {
                throw new StaleParticipantDataException(
                        "この活動の参加者情報に説明のつかない変更があります。画面を再読み込みしてから保存し直してください。");
            }
        }

        // Dex(P4) NG-18是正: 上記の参加者ID検査だけでは、既存参加者に対応するはずの経費行
        // (expenses[i]、1参加者=1経費行、hasMultipleExpensesガードで保証)がPOSTから欠落・
        // 差し替えられた場合を検出できない。expensesはparticipantsと同じ添字で1対1対応する前提の
        // リストだが、以前はこの対応を検証せず、欠落時は黙って`new Expense()`(空の経費)で埋めていた
        // ため、再作成(全削除→新規insert)で既存の交通費・宿泊費・有料道路代が消失し得た
        // （P4 Take4 NG-18）。既存参加者については、対応するexpenses[i]が実在し、そのid(経費の
        // 安定ID、form.htmlのhidden inputでクライアントへ渡し画面上では書き換えない値)が、削除前に
        // 読み取ったこの参加者の現在の経費IDと一致することを要求する。新規参加者については、
        // 対応する経費idが0(新規)以外であってはならない(他経費IDの横取りを防ぐ)。
        //
        // Dex(P4) Take5 NG-22是正: 経費ID一致検査だけでは、既存expenseに紐づくtoll明細のうち一部が
        // 送信から単に欠落した場合（利用者の明示操作ではない、送信漏れ・JSバグ・改ざん等）も、
        // 経費IDさえ一致すれば子tollsを無条件に全置換してしまい、画面値・DB・印刷結果が確認なしに
        // 減り得た（P4 Take5 NG-22、CCの「tolls全置換で検出できる不正は増えない」という判断は
        // Dexにより不採用）。各既存expenseについて、削除前DBのtoll ID集合＝「送信された既存toll行」
        // ∪「この参加者のexpenseに属する明示削除ID(deletedTollIds)」に過不足なく一致することを
        // 要求する。新規toll行(id未設定または0)は自由に追加できる。他expense・他参加者のtoll IDを
        // 名乗ることは、1件のtoll IDを複数expenseにまたがって二重に使えないことも含め拒否する。
        java.util.Set<Integer> deletedTollIds = parseIdCsv(
                deletedTollIdsCsv != null ? deletedTollIdsCsv : "", "有料道路代削除指定");
        // Dex(P4) Take6 NG-26是正: 削除指定IDは必ずこの活動の既存toll（削除予定の参加者分も含めた
        // 全体）に属していなければならない。不明・他活動のIDを無言で無視せず拒否する。
        java.util.Set<Integer> allOldTollIdsInProject = new java.util.HashSet<>();
        for (Expense oldEx : oldExpenseByParticipantId.values()) {
            if (oldEx.getTolls() == null) continue;
            for (ExpenseToll t : oldEx.getTolls()) {
                if (t.getId() != null) allOldTollIdsInProject.add(t.getId());
            }
        }
        for (int delId : deletedTollIds) {
            if (!allOldTollIdsInProject.contains(delId)) {
                throw new StaleParticipantDataException(
                        "削除指定された有料道路代明細がこの活動に存在しません。画面を再読み込みしてから保存し直してください。");
            }
        }
        java.util.Set<Integer> claimedTollIdsAcrossRequest = new java.util.HashSet<>();
        for (int i = 0; i < participants.size(); i++) {
            ProjectParticipant p = participants.get(i);
            if (p.getMemberName() == null || p.getMemberName().trim().isEmpty()) continue;
            int submittedId = p.getId();
            Integer submittedExpenseId = (i < expenses.size()) ? expenses.get(i).getId() : null;
            if (submittedId > 0) {
                if (i >= expenses.size()) {
                    throw new StaleParticipantDataException(
                            "この参加者の経費情報が送信されていません。画面を再読み込みしてから保存し直してください。");
                }
                Expense oldExpense = oldExpenseByParticipantId.get(submittedId);
                Integer expectedOldExpenseId = (oldExpense != null) ? oldExpense.getId() : null;
                boolean mismatch = (expectedOldExpenseId == null)
                        ? (submittedExpenseId != null && submittedExpenseId > 0)
                        : !expectedOldExpenseId.equals(submittedExpenseId);
                if (mismatch) {
                    throw new StaleParticipantDataException(
                            "この参加者の経費情報が他の操作で変更されています。画面を再読み込みしてから保存し直してください。");
                }
                // Dex(P4) Take5 NG-22: 経費IDが一致した場合のみ、その配下のtoll明細を検証する。
                validateTollIdentity(expenses.get(i), oldExpense, deletedTollIds, claimedTollIdsAcrossRequest);
            } else if (submittedExpenseId != null && submittedExpenseId > 0) {
                // 新規参加者のはずなのに、既存の経費IDを名乗っている(改ざん・他参加者の経費の横取り)。
                throw new StaleParticipantDataException(
                        "新規参加者の経費情報が不正です。画面を再読み込みしてから保存し直してください。");
            } else if (i < expenses.size()) {
                // 新規参加者の新規経費。tollに既存IDを名乗る行があれば改ざんとして拒否する。
                validateTollIdentity(expenses.get(i), null, deletedTollIds, claimedTollIdsAcrossRequest);
            }
        }

        // Recreate participants and expenses for simplicity
        // 経費(expenses)は participant の ON DELETE CASCADE によって自動削除されるため個別の削除は不要
        participantMapper.deleteByProjectId(projectId);

        for (int i = 0; i < participants.size(); i++) {
            ProjectParticipant p = participants.get(i);
            int submittedParticipantId = p.getId();
            p.setProjectId(projectId);
            Expense e = (i < expenses.size()) ? expenses.get(i) : new Expense();

            // Handle Member Name and Auto-Registration
            String mName = p.getMemberName();
            // 氏名が空の行はスキップ（外部キー制約違反を防ぐ）
            if (mName == null || mName.trim().isEmpty()) {
                continue;
            }
            // Dex(P4) NG-2是正: 旧Expenseとの対応付けは氏名(member_id)ではなく安定ID(participant.id)で行う。
            // Memberマスタの自動登録・更新自体は引き続き氏名ベースで行う（表記揺れ補正が目的のため）。
            Expense oldExpenseForThisMember = (submittedParticipantId > 0)
                    ? oldExpenseByParticipantId.get(submittedParticipantId) : null;
            {
                String departure = extractDeparture(e);
                Member existing = memberMapper.findByName(mName);
                if (existing == null) {
                    existing = new Member();
                    existing.setName(mName);
                    existing.setDeparturePoint(departure);
                    existing.setRole(normalizeRole(p.getMemberRole()));
                    existing.setAge(p.getMemberAge());
                    memberMapper.insert(existing);
                } else {
                    // 登録済みでも、入力値が登録内容と違えば上書きして登録し直す
                    boolean dirty = false;
                    if (departure != null && !departure.isEmpty() && !departure.equals(existing.getDeparturePoint())) {
                        existing.setDeparturePoint(departure); dirty = true;
                    }
                    String role = normalizeRole(p.getMemberRole());
                    if (role != null && !role.equals(existing.getRole())) { existing.setRole(role); dirty = true; }
                    if (p.getMemberAge() != null && !p.getMemberAge().equals(existing.getAge())) { existing.setAge(p.getMemberAge()); dirty = true; }
                    if (dirty) memberMapper.update(existing);
                }
                p.setMemberId(existing.getId());
            }

            participantMapper.insert(p);

            // 自家用車以外は距離をDB保存しない
            if (!"自家用車".equals(e.getTransportMethod())) {
                e.setTransportDistanceKm(null);
            }
            // Cycle 46: 有料道路代の検証・toll_status確定（金額・DB保存より前に必ず行う）
            resolveTollStatusAndValidateTolls(e, oldExpenseForThisMember);

            e.setProjectParticipantId(p.getId());
            expenseMapper.insert(e);

            for (ExpenseToll t : e.getTolls()) {
                t.setExpenseId(e.getId());
                expenseTollMapper.insert(t);
            }
        }
    }

    /**
     * Dex(P4) Take5 NG-22是正: 1件のexpenseについて、送信されたtoll明細のID集合が、削除前DBの
     * oldExpense（既存expense。新規expenseならnull）が持っていたtoll ID集合に対して過不足なく
     * 一致することを検証する。oldExpenseのtoll ID集合＝「送信された既存toll行のID」∪
     * 「deletedTollIdsのうちoldExpenseに属するID」でなければ、削除・差し替えの説明がつかない
     * 欠落として拒否する。新規toll行(id未設定または0)は自由に追加でき、他expenseのtoll IDを
     * 名乗ること・同一toll IDを複数expenseで重複使用することは改ざんとして拒否する。
     */
    private void validateTollIdentity(Expense submittedExpense, Expense oldExpense,
                                       java.util.Set<Integer> deletedTollIds,
                                       java.util.Set<Integer> claimedTollIdsAcrossRequest) {
        java.util.Set<Integer> oldTollIds = new java.util.HashSet<>();
        if (oldExpense != null && oldExpense.getTolls() != null) {
            for (ExpenseToll t : oldExpense.getTolls()) {
                if (t.getId() != null) oldTollIds.add(t.getId());
            }
        }
        java.util.Set<Integer> submittedTollIds = new java.util.HashSet<>();
        List<ExpenseToll> submittedTolls = submittedExpense.getTolls();
        if (submittedTolls != null) {
            for (ExpenseToll t : submittedTolls) {
                if (t == null || t.getId() == null || t.getId() <= 0) continue;
                int tid = t.getId();
                if (!oldTollIds.contains(tid)) {
                    throw new StaleParticipantDataException(
                            "有料道路代明細の情報が他の操作で変更されています。画面を再読み込みしてから保存し直してください。");
                }
                if (!claimedTollIdsAcrossRequest.add(tid)) {
                    throw new StaleParticipantDataException(
                            "同一の有料道路代明細が重複して送信されました。画面を再読み込みしてから保存し直してください。");
                }
                if (deletedTollIds.contains(tid)) {
                    // Dex(P4) Take6 NG-26是正: 同一IDが送信行にも明示削除指定にも現れるのは矛盾
                    // （空欄化で黙示的に落としつつ辻褄合わせでdeletedTollIdsにも入れる改ざん等）。
                    throw new StaleParticipantDataException(
                            "有料道路代明細の削除指定と送信内容が矛盾しています。画面を再読み込みしてから保存し直してください。");
                }
                // Dex(P4) Take6 NG-26是正: resolveTollStatusAndValidateTolls()が「未使用行」として
                // 除外する基準（区間・金額とも空欄または0）と同じ基準で、既存ID付きの行が空欄になって
                // いる場合は「送信された」とみなさない。明示削除の意思とは別物であり、ここで
                // submittedTollIdsへ加えなければ、下のaccountedFor検証がdeletedTollIdsでの説明を
                // 要求するため、無言の空欄化による欠落を拒否できる。
                String route = (t.getRouteLabel() != null) ? t.getRouteLabel().trim() : null;
                Integer amount = t.getAmount();
                boolean routeBlank = (route == null || route.isEmpty());
                boolean amountBlank = (amount == null);
                boolean blank = routeBlank && (amountBlank || amount == 0);
                if (!blank) {
                    submittedTollIds.add(tid);
                }
            }
        }
        if (oldTollIds.isEmpty()) {
            return; // 保護対象の既存明細がないため、これ以上の突合は不要
        }
        java.util.Set<Integer> accountedFor = new java.util.HashSet<>(submittedTollIds);
        for (int delId : deletedTollIds) {
            if (oldTollIds.contains(delId)) accountedFor.add(delId);
        }
        if (!accountedFor.equals(oldTollIds)) {
            throw new StaleParticipantDataException(
                    "有料道路代明細に説明のつかない変更があります。画面を再読み込みしてから保存し直してください。");
        }
    }

    /** カンマ区切りのID一覧を解析する。空トークンは無視し、正の整数以外は不正として拒否する（Dex P4 NG-14）。 */
    private java.util.Set<Integer> parseIdCsv(String csv, String label) {
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (String token : csv.split(",")) {
            String t = token.trim();
            if (t.isEmpty()) continue;
            int parsed;
            try {
                parsed = Integer.parseInt(t);
            } catch (NumberFormatException ex) {
                throw new StaleParticipantDataException(
                        "この活動の" + label + "の送信内容が不正です。画面を再読み込みしてから保存し直してください。");
            }
            if (parsed > 0) ids.add(parsed);
        }
        return ids;
    }

    /**
     * Cycle 46: 有料道路代明細の検証と、保存するExpenseのtoll_status/toll_confirmed_atの確定。
     * - 区間・金額とも空欄（または0）の行は「未使用」として除外する（Air P1 4.2.1）。
     * - 金額>0なのに区間が空欄はバリデーションエラー（領収書との突合漏れ防止）。
     * - 区間が入力されているのに金額が未入力(null)はバリデーションエラー（Dex P4 NG-5:
     *   「未入力」を無断で0円へ変換しない）。
     * - 自家用車以外の交通手段で有料道路代（1件以上）が送信された場合はバリデーションエラー。
     * - 金額は0〜999,999の整数、区間は200文字以内でなければバリデーションエラー。
     * - oldExpenseForThisMember（DBから読んだ現在値。クライアント送信値は信用しない）が
     *   未確認(isLegacyUnconfirmedToll)のままなら、利用者がこの行で明示確認（tollConfirmed）した
     *   ときだけCONFIRMEDへ遷移させる。確認せずに有料道路代（1件以上）を新規追加しようとした場合は
     *   二重計上防止のため保存を拒否する（Dex P2 1-4「二重計上防止ガード」）。
     *   未確認のまま有料道路代を追加しない保存（他の項目だけの編集）は、ステータスをLEGACY_UNCONFIRMEDの
     *   まま維持して通す（Air P1 5.1.3「確認チェックを入れずに無変更保存…誤って確定扱いになるのを防ぐ」）。
     */
    private void resolveTollStatusAndValidateTolls(Expense e, Expense oldExpenseForThisMember) {
        boolean isCar = "自家用車".equals(e.getTransportMethod());

        List<ExpenseToll> cleaned = new ArrayList<>();
        for (ExpenseToll t : e.getTolls()) {
            if (t == null) continue;
            String route = (t.getRouteLabel() != null) ? t.getRouteLabel().trim() : null;
            Integer amount = t.getAmount();
            boolean routeBlank = (route == null || route.isEmpty());
            boolean amountBlank = (amount == null);

            if (routeBlank && (amountBlank || amount == 0)) {
                continue; // 未使用行は除外
            }
            if (!isCar) {
                throw new TollValidationException(
                        "自家用車以外の交通手段では有料道路代を入力できません。交通手段を自家用車にするか、有料道路代を削除してください。");
            }
            // Dex(P4) NG-5: 区間が入力されているのに金額が未入力(null)の行を、無断で0円に変換しない。
            // 「未入力」と「明示的な0円」は別の意味を持つため、未入力のまま保存させず入力を求める。
            if (!routeBlank && amountBlank) {
                throw new TollValidationException("有料道路代の区間が入力されていますが、金額が未入力です。金額を入力するか、区間を削除してください。");
            }
            int amt = amountBlank ? 0 : amount;
            if (amt > 0 && routeBlank) {
                throw new TollValidationException("有料道路代の金額が入力されていますが、区間が未入力です。領収書の区間を入力してください。");
            }
            if (amt < 0 || amt > 999999) {
                throw new TollValidationException("有料道路代の金額は0〜999,999円の範囲で入力してください。");
            }
            if (route != null && route.length() > 200) {
                throw new TollValidationException("有料道路代の区間は200文字以内で入力してください。");
            }
            t.setRouteLabel(route);
            t.setAmount(amt);
            cleaned.add(t);
        }
        if (cleaned.size() > 10) {
            throw new TollValidationException("有料道路代は1人あたり10区間までです。");
        }
        for (int i = 0; i < cleaned.size(); i++) {
            ExpenseToll t = cleaned.get(i);
            t.setSortOrder(i + 1);
            if (t.getDirectionLabel() == null || t.getDirectionLabel().isBlank()) {
                t.setDirectionLabel(i == 0 ? "往路" : (i == 1 ? "復路" : "その他"));
            }
        }
        e.setTolls(cleaned);

        boolean oldWasLegacyUnconfirmed = oldExpenseForThisMember != null && oldExpenseForThisMember.isLegacyUnconfirmedToll();
        if (!oldWasLegacyUnconfirmed) {
            // 新規参加者、または旧データが既に確認済み/対象外(非自家用車等)。常にCONFIRMEDとして保存する。
            e.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);
            e.setTollConfirmedAt(oldExpenseForThisMember != null ? oldExpenseForThisMember.getTollConfirmedAt() : null);
            return;
        }
        // ここに来るのは「旧データが自家用車・未確認(0円・NULL含む)」のケースのみ（Dex P4 NG-1/NG-3是正）。
        if (e.isTollConfirmed()) {
            e.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);
            e.setTollConfirmedAt(LocalDateTime.now());
        } else {
            if (!cleaned.isEmpty()) {
                // 未確認のまま有料道路代を新規追加すると、既存の交通費に含まれているかもしれない
                // 高速代と二重計上になり得るため、明示確認なしでは保存させない。
                throw new TollValidationException(
                        "対象行は旧版で登録されたデータです。元の交通費に有料道路代が含まれていないか確認してから、有料道路代を追加してください。");
            }
            e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
            e.setTollConfirmedAt(null);
        }
    }

    /**
     * 活動の複製（入力ひな形目的）。
     * Project基本情報・参加者はコピーするが、決算書計上額に影響する金額項目（交通費・宿泊費・個人雑費・
     * 事業サマリ経費・旅行雑費単価/日数）は0にリセットし、二重計上を防ぐ。受領日は誤提出防止のためコピーしない。
     *
     * Dex(P4) Take5 NG-23是正: 以前はController側が複製元の読み取り（存在確認・1参加者複数Expense
     * チェック・参加者一覧の取得）を行い、このメソッドへ読み取り済みのJavaオブジェクトを渡していた。
     * Controller側の読み取りは@Transactional外（複数の別コネクション・別トランザクション）であり、
     * その読み取りとこのメソッドの書き込みの間に複製元へ別の保存・削除が割り込んでも検出できず、
     * 「複製元のreadを一貫したsnapshotに置く」という契約条件を満たせなかった（P4 Take5 NG-23）。
     * 複製元のID(sourceProjectId)だけを受け取り、存在確認・複数Expenseチェック・参加者取得を含めて
     * このメソッド1つの@Transactional内（1つのDBスナップショット）で行う。
     */
    @Transactional
    public int duplicateProject(int sourceProjectId) {
        Project source = projectMapper.findById(sourceProjectId);
        if (source == null) {
            throw new IllegalArgumentException("複製元の活動が見つかりません。画面を再読み込みしてください。");
        }
        List<ProjectParticipant> sourceParticipants = participantMapper.findByProjectId(sourceProjectId);
        for (ProjectParticipant sp : sourceParticipants) {
            if (expenseMapper.findByProjectParticipantId(sp.getId()).size() > 1) {
                // 1参加者に複数Expenseがある活動は、編集画面が1参加者1Expense前提のため安全のため複製不可とする
                throw new MultiExpenseGuardException(
                        "この活動は1参加者に複数の経費行が存在するため、複製できません。");
            }
        }
        Project copy = new Project();
        copy.setName("[コピー] " + source.getName());
        copy.setBudgetTypeId(source.getBudgetTypeId());
        copy.setTargetCategory(source.getTargetCategory());
        copy.setEventDate(source.getEventDate());
        copy.setLocationVenue(source.getLocationVenue());
        copy.setLocationAccommodation(source.getLocationAccommodation());
        copy.setScheduleContent(source.getScheduleContent());
        copy.setProjectOutcome(source.getProjectOutcome());
        copy.setAccommodationNights(source.getAccommodationNights());
        projectMapper.insert(copy); // is_printed は挿入時にDB defaultのFALSEになる
        int newProjectId = copy.getId();

        ProjectSummaryExpense newSummary = new ProjectSummaryExpense();
        newSummary.setProjectId(newProjectId);
        newSummary.setRentalCost(0);
        newSummary.setSuppliesCost(0);
        newSummary.setParkingCost(0);
        newSummary.setCompensationCost(0);
        newSummary.setServiceCost(0);
        newSummary.setTravelMiscCost(0);
        newSummary.setTravelMiscDays(0);
        summaryExpenseMapper.insert(newSummary);

        for (ProjectParticipant sp : sourceParticipants) {
            ProjectParticipant np = new ProjectParticipant();
            np.setProjectId(newProjectId);
            np.setMemberId(sp.getMemberId());
            np.setIsAccommodated(sp.getIsAccommodated());
            participantMapper.insert(np);

            List<Expense> exList = expenseMapper.findByProjectParticipantId(sp.getId());
            Expense se = exList.isEmpty() ? null : exList.get(0);
            Expense ne = new Expense();
            ne.setProjectParticipantId(np.getId());
            if (se != null) {
                ne.setExpenseDate(se.getExpenseDate());
                ne.setTransportMethod(se.getTransportMethod());
                ne.setTransportRoute(se.getTransportRoute());
                // transportDistanceKmはコピーしない: 編集画面のJS（自家用車の距離×単価の自動計算）が
                // 距離が入っているとページ読込時に交通費入力へ 距離×単価 を再セットしてしまい、
                // サーバー側で0にリセットした金額を保存前に静かに復活させてしまうため（実機検証で確認）。
            }
            ne.setTransportCost(0);
            ne.setAccommodationCost(0);
            ne.setMiscellaneousCost(0);
            ne.setReceiptDate(null); // 受領日は誤提出防止のためコピーしない
            expenseMapper.insert(ne);
        }

        return newProjectId;
    }

    /**
     * 出力画面からの一括印刷状態更新（Cycle 21）。全件更新できる場合だけコミットし、
     * 1件でも存在しないIDが混ざっていれば例外を投げて全件ロールバックする
     * （@Transactionalの既定の巻き戻し対象はRuntimeExceptionのため、明示的にRuntimeExceptionを使う）。
     * 呼び出し元のControllerでforループを回すだけの実装（コミット単位が行ごとになり得る）を避けるため、
     * このメソッド全体を1トランザクションにする。
     */
    @Transactional
    public void updatePrintedStatusAtomic(List<Integer> projectIds, boolean isPrinted) {
        if (projectIds == null || projectIds.isEmpty()) {
            throw new IllegalArgumentException("更新対象が選択されていません。");
        }
        java.util.LinkedHashSet<Integer> uniqueIds = new java.util.LinkedHashSet<>();
        for (Integer id : projectIds) {
            if (id != null) uniqueIds.add(id);
        }
        if (uniqueIds.isEmpty()) {
            throw new IllegalArgumentException("更新対象が選択されていません。");
        }
        for (Integer id : uniqueIds) {
            if (projectMapper.findById(id) == null) {
                throw new IllegalStateException("選択された活動(ID=" + id + ")が見つかりません。更新を中止しました。");
            }
        }
        for (Integer id : uniqueIds) {
            int updated = projectMapper.updatePrinted(id, isPrinted);
            if (updated != 1) {
                // 存在確認後・更新前に対象が削除される等で更新件数が1以外になった場合、
                // 黙って先へ進めず例外を投げて全件ロールバックする（Cycle 21 P4 P1-2対応）
                throw new IllegalStateException(
                        "活動(ID=" + id + ")の印刷状態更新が想定件数(1件)と一致しませんでした。更新を中止しました。");
            }
        }
    }

    /**
     * Dex(P4) Take9 NG-35是正: 一覧画面の1件AJAX印刷状態トグル(/activity/print-status)は、画面を
     * 再読込せず同じ行の表示を保ち続けるため、updatePrinted（版照合なし）のまま無条件更新すると、
     * 画面Aが古い版を見たまま(別画面Bの先行更新を確認せず)トグルした場合でも無条件に版を進めてしまい、
     * Aがその新しい版を「自分が確認した内容」として削除等に使えてしまう。クライアントが保持する
     * editVersionと一致する場合のみ更新し、確定した最新版を返す。editVersionがnull・不一致なら
     * 競合として安全停止し、画面の表示・保持版は一切更新しない（利用者には再読込を案内する）。
     */
    @Transactional
    public int updatePrintedStatusWithVersionCheck(int projectId, boolean isPrinted, Integer editVersion) {
        if (editVersion == null) {
            throw new ConcurrentEditConflictException(
                    "この活動の印刷状態変更に必要な版情報が不足しています。画面を再読み込みしてから変更し直してください。");
        }
        int updated = projectMapper.updatePrintedWithVersionCheck(projectId, isPrinted, editVersion);
        if (updated != 1) {
            throw new ConcurrentEditConflictException(
                    "この活動は他の操作によって既に更新されています。画面を再読み込みして最新の内容を確認してから変更し直してください。");
        }
        Project updatedProject = projectMapper.findById(projectId);
        if (updatedProject == null) {
            throw new ConcurrentEditConflictException(
                    "この活動は他の操作によって既に削除されています。画面を再読み込みしてください。");
        }
        return updatedProject.getEditVersion();
    }

    /**
     * Dex(P4) Take6 NG-27是正: 利用者が削除確認を表示した時点のedit_versionと一致する行だけを
     * CASCADE削除する。一覧画面Aで確認を表示した後、別画面Bが金額・明細を更新しcommitした場合、
     * Aが古い確認のまま送信しても版不一致でここが競合として拒否し、更新後のデータを守る
     * （版照合なしの直接delete(id)は、更新後の活動を無条件に削除できてしまうため採用しない）。
     * editVersionがnullの場合は、版情報を持たない旧画面・改ざんPOSTとして安全停止する。
     */
    @Transactional
    public void deleteProjectWithVersionCheck(int id, Integer editVersion) {
        if (editVersion == null) {
            throw new ConcurrentEditConflictException(
                    "この活動の削除に必要な版情報が不足しています。画面を再読み込みしてから削除し直してください。");
        }
        int deleted = projectMapper.deleteWithVersionCheck(id, editVersion);
        if (deleted != 1) {
            throw new ConcurrentEditConflictException(
                    "この活動は他の操作によって既に更新または削除されています。画面を再読み込みして最新の内容を確認してから削除し直してください。");
        }
    }

    /**
     * Dex(P4) Take6 NG-27是正: 一括削除版。1件でも版が不一致・対象不在なら、他の行も含めて
     * 全件ロールバックする（「一括なら件数と版が不一致の活動があれば他行も消さない」契約）。
     * projectIds/editVersionsはUIが各行の削除確認チェック時点で保持していたedit_versionを
     * 同じ並び順で運ぶ2つのリスト。
     * Dex(P4) Take7 NG-32是正: 以前はMap<Integer,Integer>へ変換してから処理していたため、同じ
     * projectIdが複数回届いた場合（同一IDに古い版と新しい版が混在するPOST等）、Map.putが
     * 黙って後勝ちで上書きし、矛盾を検出できなかった。削除処理に進む前に、null・重複ID・
     * 件数不一致をすべて検出して一切削除せず拒否するよう、変換せず生のリストのまま検証する。
     */
    @Transactional
    public void bulkDeleteProjectsWithVersionCheck(List<Integer> projectIds, List<Integer> editVersions) {
        if (projectIds == null || projectIds.isEmpty()) {
            throw new IllegalArgumentException("削除対象が選択されていません。");
        }
        if (editVersions == null || editVersions.size() != projectIds.size()) {
            throw new ConcurrentEditConflictException(
                    "この一括削除に必要な版情報の件数が一致していません。画面を再読み込みしてから削除し直してください。");
        }
        java.util.Set<Integer> seenIds = new java.util.HashSet<>();
        for (int i = 0; i < projectIds.size(); i++) {
            Integer id = projectIds.get(i);
            Integer editVersion = editVersions.get(i);
            if (id == null || editVersion == null) {
                throw new ConcurrentEditConflictException(
                        "この一括削除の送信内容が不正です（IDまたは版が欠落しています）。画面を再読み込みしてから削除し直してください。");
            }
            if (!seenIds.add(id)) {
                throw new ConcurrentEditConflictException(
                        "同一の活動が一括削除に重複して指定されています。画面を再読み込みしてから削除し直してください。");
            }
        }
        for (int i = 0; i < projectIds.size(); i++) {
            deleteProjectWithVersionCheck(projectIds.get(i), editVersions.get(i));
        }
    }

    private String extractDeparture(Expense e) {
        if (e == null || e.getTransportRoute() == null) return null;
        String route = e.getTransportRoute();
        if (route.contains("〜")) return route.split("〜")[0].trim();
        if (route.contains("～")) return route.split("～")[0].trim();
        return null;
    }

    private String normalizeRole(String role) {
        if (role == null) return null;
        role = role.trim();
        return role.isEmpty() ? null : role;
    }
}
