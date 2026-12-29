package com.homecare.service.dispatch;

import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.ServiceItemDto;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.domain.dispatch.M2Exception;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** M2-02 报价试算：按约定分钟 × 预约锁定时薪，HALF_UP 至分。 */
public class QuoteService {

    private final M1PlatformFacade platform;

    public QuoteService(M1PlatformFacade platform) { this.platform = platform; }

    public record ServiceLine(String serviceId, int minutes, BigDecimal hourlyRate, BigDecimal amount) {}
    public record Quote(List<ServiceLine> lines, int totalMinutes, BigDecimal total) {}

    /**
     * 试算报价。校验：服务项目上架、分钟正整数、合计恰好覆盖窗口。
     * 时薪取预约提交时快照（来自 M1 服务项目目录），目录变价提交时服务端重新核价。
     */
    public Quote quote(Window window, Map<String, Integer> minuteByService) {
        if (minuteByService == null || minuteByService.isEmpty()) throw new M2Exception(12001);
        int totalMinutes = 0;
        BigDecimal rawTotal = BigDecimal.ZERO;
        List<ServiceLine> lines = new ArrayList<>();
        for (Map.Entry<String, Integer> e : minuteByService.entrySet()) {
            int minutes = e.getValue();
            if (minutes < 1 || minutes > 1439) throw new M2Exception(12001);
            ServiceItemDto svc = platform.findServiceById(e.getKey())
                    .orElseThrow(() -> new M2Exception(12001));
            if (!svc.isActive()) throw new M2Exception(12001);
            BigDecimal rawLine = svc.hourlyRate().multiply(BigDecimal.valueOf(minutes));
            rawTotal = rawTotal.add(rawLine);
            BigDecimal amount = rawLine.divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            lines.add(new ServiceLine(e.getKey(), minutes, svc.hourlyRate(), amount));
            totalMinutes += minutes;
        }
        int windowMinutes = (int) java.time.Duration.between(window.startTime(), window.endTime()).toMinutes();
        if (totalMinutes != windowMinutes) throw new M2Exception(12001);
        BigDecimal total = rawTotal.divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        return new Quote(lines, totalMinutes, total);
    }
}
