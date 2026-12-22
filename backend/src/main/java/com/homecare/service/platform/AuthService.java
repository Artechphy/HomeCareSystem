package com.homecare.service.platform;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.auth.JwtTokenService;
import com.homecare.auth.PermissionCode;
import com.homecare.auth.RoleCode;
import com.homecare.auth.RolePermissionMatrix;
import com.homecare.auth.UserPrincipal;
import com.homecare.auth.UserStatus;
import com.homecare.entity.platform.UserCredentialEntity;
import com.homecare.entity.platform.UserEntity;
import com.homecare.mapper.platform.UserCredentialMapper;
import com.homecare.mapper.platform.UserMapper;
import com.homecare.service.platform.UserDirectory.UserProfile;
import jakarta.validation.constraints.Size;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class AuthService {
    private static final List<String> DEMO_IDS = List.of(
            "U-ELDER-01", "U-ELDER-02", "U-WORKER-01", "U-WORKER-02", "U-WORKER-03", "U-ADMIN-01");

    private final UserDirectory directory;
    private final UserMapper users;
    private final UserCredentialMapper credentials;
    private final JwtTokenService tokens;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String dummyHash = encoder.encode(UUID.randomUUID().toString());

    public AuthService(UserDirectory directory, UserMapper users, UserCredentialMapper credentials,
                       JwtTokenService tokens) {
        this.directory = directory;
        this.users = users;
        this.credentials = credentials;
        this.tokens = tokens;
    }

    public LoginResult login(LoginInput input) {
        Optional<UserEntity> matching = resolveAccount(input);
        String password = input.password();
        if (password == null || password.isEmpty() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw M1Error.BAD_CREDENTIALS.exception();
        }
        UserCredentialEntity credential = matching.map(user -> credentials.selectById(user.userId)).orElse(null);
        boolean correct = encoder.matches(password, credential == null ? dummyHash : credential.passwordHash);
        if (!correct || credential == null) {
            throw M1Error.BAD_CREDENTIALS.exception();
        }

        UserEntity user = matching.orElseThrow();
        JwtTokenService.IssuedToken token = tokens.issue(new UserPrincipal(user.userId, user.role, user.status));
        return new LoginResult(token.token(), token.expiresAt(), directory.profile(user),
                RolePermissionMatrix.permissionsFor(user.role));
    }

    private Optional<UserEntity> resolveAccount(LoginInput input) {
        long identifiers = Stream.of(input.account(), input.userId(), input.phone())
                .filter(value -> value != null && !value.isBlank()).count();
        if (identifiers != 1) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (input.userId() != null && !input.userId().isBlank()) {
            return directory.findById(input.userId().strip());
        }
        if (input.phone() != null && !input.phone().isBlank()) {
            return directory.findByPhone(input.phone().strip());
        }
        String account = input.account().strip();
        return directory.findById(account).or(() -> directory.findByPhone(account));
    }

    public SessionUser currentUser(UserPrincipal current) {
        UserEntity user = directory.require(current.userId());
        return new SessionUser(directory.profile(user), RolePermissionMatrix.permissionsFor(user.role));
    }

    public List<DemoAccount> demoAccounts() {
        return users.selectList(new QueryWrapper<UserEntity>().in("user_id", DEMO_IDS).orderByAsc("user_id"))
                .stream()
                .map(user -> new DemoAccount(user.userId, user.role, user.name, maskPhone(user.phone), user.status))
                .toList();
    }

    private static String maskPhone(String phone) {
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() < 8) {
            return "****";
        }
        return digits.substring(0, 3) + "-****-" + digits.substring(digits.length() - 4);
    }

    public record LoginInput(@Size(max = 32) String account, @Size(max = 32) String userId,
                             @Size(max = 32) String phone, String password) {}
    public record LoginResult(String token, OffsetDateTime expiresAt, UserProfile user,
                              List<PermissionCode> permissions) {}
    public record SessionUser(UserProfile user, List<PermissionCode> permissions) {}
    public record DemoAccount(String userId, RoleCode role, String name, String phone, UserStatus status) {}
}
