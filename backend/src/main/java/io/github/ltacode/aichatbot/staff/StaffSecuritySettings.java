package io.github.ltacode.aichatbot.staff;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("chatbot.staff-auth")
record StaffSecuritySettings(
        @DefaultValue("512") @Min(1) @Max(1024) int sessionCapacity,
        @DefaultValue("1") @Min(1) @Max(5) int sessionsPerAccount,
        @DefaultValue("20") @Min(1) @Max(20) int attemptsPerIp,
        @DefaultValue("5") @Min(1) @Max(5) int failuresPerAccount,
        @DefaultValue("4") @Min(1) @Max(4) int concurrentVerifications,
        @DefaultValue("1024") @Min(2) @Max(1024) int throttleCapacity) { }
