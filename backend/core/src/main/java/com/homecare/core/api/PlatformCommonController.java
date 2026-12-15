package com.homecare.core.api;

import com.homecare.core.spi.ModuleRegistry;
import com.homecare.core.spi.ModuleRegistry.ModuleInfo;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/common")
public class PlatformCommonController {
    private final JdbcTemplate jdbc;
    private final ModuleRegistry modules;

    public PlatformCommonController(JdbcTemplate jdbc, ModuleRegistry modules) {
        this.jdbc = jdbc;
        this.modules = modules;
    }

    @GetMapping("/health")
    public ResponseEntity<ApiResponse<Health>> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok(ApiResponse.ok(new Health("UP", "UP")));
        } catch (DataAccessException exception) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.of(ErrorCode.INTERNAL_ERROR.code(), "数据库暂时不可用",
                            new Health("UP", "DOWN")));
        }
    }

    @GetMapping("/modules")
    public ApiResponse<List<ModuleInfo>> modules() {
        return ApiResponse.ok(modules.modules());
    }

    public record Health(String application, String database) {}
}
