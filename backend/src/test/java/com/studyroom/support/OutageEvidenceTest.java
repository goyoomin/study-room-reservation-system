package com.studyroom.support;

import static org.assertj.core.api.Assertions.*;
import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OutageEvidenceTest {
    @TempDir Path temporary;

    @Test void recordsBothConnectionStatesWithoutResponseDetails() throws Exception {
        Path report = temporary.resolve("reports/outage.jsonl");
        OutageEvidence.record(report, "stopped", 503,
                "{\"code\":\"SERVICE_TEMPORARILY_UNAVAILABLE\",\"detail\":\"private-canary\"}");
        OutageEvidence.record(report, "evicted", 401,
                "{\"code\":\"AUTHENTICATION_REQUIRED\",\"email\":\"private-canary\"}");
        assertThat(report).exists();
        var lines = Files.readAllLines(report);
        assertThat(lines).hasSize(2);
        assertThat(JsonPath.<Map<String,Object>>read(lines.get(0), "$"))
                .containsOnlyKeys("phase", "status", "code")
                .containsEntry("phase", "stopped").containsEntry("status", 503)
                .containsEntry("code", "SERVICE_TEMPORARILY_UNAVAILABLE");
        assertThat(JsonPath.<String>read(lines.get(1), "$.code")).isEqualTo("AUTHENTICATION_REQUIRED");
        assertThat(Files.readString(report)).doesNotContain("private-canary", "email", "detail");
    }

    @Test void unknownOrMalformedResponseNeverBecomesDiagnosticText() throws Exception {
        Path report = temporary.resolve("outage.jsonl");
        for (String body : new String[]{"{\"code\":\"private-canary\"}", "private-canary", "{\"code\":[]}"}) {
            OutageEvidence.record(report, "stopped", 500, body);
        }
        assertThat(report).exists();
        for (String line : Files.readAllLines(report)) {
            assertThat(JsonPath.<String>read(line, "$.code")).isEqualTo("UNAVAILABLE");
        }
        assertThat(Files.readString(report)).doesNotContain("private-canary");
    }

    @Test void unrecognizedPhaseCannotInjectFileContent() {
        Path report = temporary.resolve("outage.jsonl");
        assertThatThrownBy(() -> OutageEvidence.record(report, "stopped\nprivate-canary", 503, "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(report).doesNotExist();
    }

    @ParameterizedTest @ValueSource(ints = {-1, 0, 99, 600})
    void rejectsValuesThatAreNotHttpResponseStatuses(int status) {
        Path report = temporary.resolve("outage.jsonl");
        assertThatThrownBy(() -> OutageEvidence.record(report, "stopped", status, "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(report).doesNotExist();
    }
}
