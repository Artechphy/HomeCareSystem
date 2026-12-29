package com.homecare.repository.dispatch;

import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.domain.dispatch.ReservationRecord;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 派单聚合仓储（纯 Java 接口，不依赖 Spring / MyBatis）。
 *
 * <p>{@code DispatchService} 通过本接口读写预约聚合、指派留痕与当前工单号；
 * 默认实现为内存版（供 T01~T11 回归），Spring 装配注入 PostgreSQL 版。</p>
 */
public interface DispatchStore {

    default void prepareIds() {}

    /** 在候选保存点内执行（JDBC 实现使用 PROPAGATION_NESTED，内存实现直接执行）。 */
    default <T> T runInSavepoint(Supplier<T> action) { return action.get(); }

    /** 按老人 + 请求键查原预约，用于提交幂等。 */
    Optional<ReservationRecord> findByRequest(String elderId, String requestId);

    Optional<ReservationRecord> find(String reservationId);

    /** 行锁读取预约（retry / cancel / giveBack）。 */
    default Optional<ReservationRecord> lockReservation(String reservationId) { return find(reservationId); }

    /** 行锁锁定指派行（giveBack / cancel）。 */
    default void lockAssignment(String assignmentId) {}

    /** elderId 为 null 时返回全部（监管视角）。 */
    List<ReservationRecord> listByElder(String elderId);

    /** 新增或更新预约状态 / 当前指派 / 退单记录。 */
    void save(ReservationRecord reservation);

    /** 写入一条指派留痕（status=ACTIVE）。 */
    void saveAssignment(Visit visit);

    /** 带 ADR-005 评分与解释写入指派留痕。 */
    default void saveAssignment(Visit visit, BigDecimal score, String reason) { saveAssignment(visit); }

    /** 回填指派对应的 M3 工单号。 */
    void setActiveOrder(String assignmentId, String orderId);

    String activeOrderId(String assignmentId);

    /** 结束后清除工作态（指派留痕保留）。 */
    void removeActiveOrder(String assignmentId, String status);

    /** 结束后清除工作态并保留实际原因。 */
    default void removeActiveOrder(String assignmentId, String status, String reason) {
        removeActiveOrder(assignmentId, status);
    }

    /** 结算后同事务标记预约与指派为 FINISHED。 */
    default void markFinished(String reservationId, String assignmentId) {}

    List<ReservationRecord> reservations();
}
