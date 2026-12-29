package com.homecare.contract.visit;

import java.util.*;
import com.homecare.contract.visit.VisitTypes.*;

public interface ReservationFacade {
    Optional<Visit> assignment(String assignmentId);
}
