package com.homecare.contract.visit;

import java.util.*;
import com.homecare.contract.visit.VisitTypes.*;
import java.time.LocalDate;

public interface FulfillmentFacade {
    Optional<Evidence> evidence(Key key);
    List<Evidence> contractEvidence(String contractId, LocalDate fromInclusive, LocalDate toExclusive);
    History history(String elderId, String workerId);
}
