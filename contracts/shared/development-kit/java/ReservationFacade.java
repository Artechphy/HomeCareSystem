package com.homecare.core.contract.visit;

import java.util.*;
import com.homecare.core.contract.visit.VisitTypes.*;

public interface ReservationFacade {
    Optional<Visit> assignment(String assignmentId);
}
