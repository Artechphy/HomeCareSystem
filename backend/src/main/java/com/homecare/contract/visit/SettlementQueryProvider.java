package com.homecare.contract.visit;

import java.util.*;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.contract.*;

public interface SettlementQueryProvider {
    SettlementRecordDto.SettlementType type();
    // principal 必须来自 AuthContext。各轨道先过滤再聚合分页。
    List<SettlementRecordDto> visibleTo(UserSummaryDto principal);
}
