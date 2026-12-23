package com.miyazaki.icehockey.budgetsystem.mapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface ProjectMapper {
    List<Project> findAll();
    Project findById(int id);
    List<Project> findFiltered(@Param("fiscalYear") Integer fiscalYear, @Param("budgetTypeId") Integer budgetTypeId, @Param("month") Integer month, @Param("targetCategory") String targetCategory, @Param("projectName") String projectName, @Param("printedStatus") String printedStatus);
    List<Project> findByFiscalYearOrdered(@Param("fiscalYear") Integer fiscalYear);
    int insert(Project project);
    /** Dex(P2) cycle_46_concurrency_contract: project.editVersionが現在のDB値と一致する場合のみ更新し、版を1進める。戻り値が1以外なら競合。 */
    int updateWithVersionCheck(Project project);
    int delete(int id);
    /** Dex(P4) Take6 NG-27是正: editVersionが現在のDB値と一致する行だけをCASCADE削除する。戻り値が0なら競合。 */
    int deleteWithVersionCheck(@Param("id") int id, @Param("editVersion") int editVersion);
    int updatePrinted(@Param("id") int id, @Param("isPrinted") boolean isPrinted);
    int updatePrintedWithVersionCheck(@Param("id") int id, @Param("isPrinted") boolean isPrinted,
                                       @Param("editVersion") int editVersion);
}
