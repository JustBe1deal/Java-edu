package ru.repairdesk.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class InvalidSlaTest {
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SlaProperties.class)
    static class SlaConfiguration {}

    @ParameterizedTest
    @CsvSource({"48h,0h", "-1h,8h", "8h,8h", "4h,8h", ",8h", "48h,"})
    void rejectsInvalidConfigurationAtStartup(String normal, String urgent) {
        var runner = new ApplicationContextRunner().withUserConfiguration(SlaConfiguration.class);
        if (normal != null) {
            runner = runner.withPropertyValues("repair.sla.normal=" + normal);
        }
        if (urgent != null) {
            runner = runner.withPropertyValues("repair.sla.urgent=" + urgent);
        }
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .hasStackTraceContaining("repair.sla.");
        });
    }
}
