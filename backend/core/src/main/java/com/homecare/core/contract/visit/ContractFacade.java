package com.homecare.core.contract.visit;

import java.util.*;
import com.homecare.core.contract.visit.VisitTypes.*;

public interface ContractFacade {
    Optional<Visit> occurrence(String visitId);
    Optional<ContractSummary> contract(String contractId);
}
