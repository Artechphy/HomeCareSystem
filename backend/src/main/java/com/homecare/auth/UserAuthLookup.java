package com.homecare.auth;

import java.util.Optional;

public interface UserAuthLookup {
    Optional<UserPrincipal> findPrincipalById(String userId);
}
