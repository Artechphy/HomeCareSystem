package com.homecare.core.contract.visit;

import java.util.*;
import com.homecare.core.contract.visit.VisitTypes.*;

public interface VisitContactFacade {
    // 服务端取当前身份，核验工单指派、状态、当日和账号后再读地址。
    Contact requireForCurrentWorker(String orderId);
}
