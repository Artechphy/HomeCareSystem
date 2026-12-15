package com.homecare.m1.web;

import com.homecare.core.api.ApiResponse;
import com.homecare.core.auth.AuthContext;
import com.homecare.core.auth.RequireAuth;
import com.homecare.m1.service.AuthService;
import com.homecare.m1.service.AuthService.DemoAccount;
import com.homecare.m1.service.AuthService.LoginInput;
import com.homecare.m1.service.AuthService.LoginResult;
import com.homecare.m1.service.AuthService.SessionUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/common/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public ApiResponse<LoginResult> login(@RequestBody @Valid LoginInput input) {
        return ApiResponse.ok(auth.login(input));
    }

    @RequireAuth
    @GetMapping("/me")
    public ApiResponse<SessionUser> me() {
        return ApiResponse.ok(auth.currentUser(AuthContext.requireCurrentUser()));
    }

    @RequireAuth
    @PostMapping("/logout")
    public ApiResponse<LogoutResult> logout() {
        return ApiResponse.ok(new LogoutResult(true));
    }

    @GetMapping("/demo-accounts")
    public ApiResponse<List<DemoAccount>> demoAccounts() {
        return ApiResponse.ok(auth.demoAccounts());
    }

    public record LogoutResult(boolean loggedOut) {}
}
