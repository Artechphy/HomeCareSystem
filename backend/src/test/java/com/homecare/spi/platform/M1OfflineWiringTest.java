package com.homecare.spi.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.HomeCareApplication;
import com.homecare.contract.ServiceItemDto;
import com.homecare.mapper.platform.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = {HomeCareApplication.class, M1OfflineWiringTest.DatabaseOutage.class})
@AutoConfigureMockMvc
@TestExecutionListeners(DependencyInjectionTestExecutionListener.class)
class M1OfflineWiringTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private UserMapper userMapper;

    @Test
    void scansMappersAndModulesAndReportsDatabaseOutageWithoutLeakingDetails() throws Exception {
        assertThat(userMapper).isNotNull();
        mvc.perform(get("/api/common/modules")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", hasItem("m1_platform")));
        mvc.perform(get("/api/common/health").header("X-Trace-Id", "offline-test"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("X-Trace-Id", "offline-test"))
                .andExpect(jsonPath("$.code").value(10500))
                .andExpect(jsonPath("$.traceId").value("offline-test"))
                .andExpect(jsonPath("$.data.database").value("DOWN"))
                .andExpect(jsonPath("$.message").value("数据库暂时不可用"));
        mvc.perform(get("/api/common/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(10002)).andExpect(jsonPath("$.data").hasJsonPath())
                .andExpect(header().exists("X-Trace-Id"));
        mvc.perform(get("/api/m1/nonexistent")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(10004));

        var service = new ServiceItemDto("SVC-01", "保洁整理", "居家日常保洁", 120,
                new BigDecimal("45.00"), true, "说明");
        assertThat(json.valueToTree(service).path("isActive").asBoolean()).isTrue();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseOutage {
        @Bean
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource) {
                @Override
                public <T> T queryForObject(String sql, Class<T> requiredType) {
                    throw new CannotGetJdbcConnectionException("connection details");
                }
            };
        }
    }
}
