package com.homecare.contract.visit;

import java.util.*;
import com.homecare.contract.visit.VisitTypes.*;

public interface ContractFacade {
    Optional<Visit> occurrence(String visitId);
    Optional<ContractSummary> contract(String contractId);
}
