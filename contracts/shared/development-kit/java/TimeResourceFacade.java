package com.homecare.core.contract.visit;

import java.util.*;
import com.homecare.core.contract.visit.VisitTypes.*;

public interface TimeResourceFacade {
    List<Conflict> check(List<Visit> visits);
    void lockAll(List<Visit> visits);
    void release(Key key);
    boolean holds(Visit visit);
}
