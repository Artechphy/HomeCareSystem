package com.homecare.entity.dispatch;

import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

/** m2_reservation_service：每项服务的约定分钟与锁定时薪快照。联合主键(reservation_id, service_id)。 */
@TableName("m2_reservation_service")
public class ReservationServiceEntity {
    public String reservationId;
    public String serviceId;
    public Integer minutes;
    public BigDecimal hourlyRate;
}
