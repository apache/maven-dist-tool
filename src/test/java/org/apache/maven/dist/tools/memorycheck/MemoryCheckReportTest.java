/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.maven.dist.tools.memorycheck;

import java.io.IOException;
import java.io.StringWriter;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.apache.maven.dist.tools.jobs.GitHubApi;
import org.apache.maven.doxia.sink.impl.Xhtml5BaseSink;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryCheckReportTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Instant STARTED_AT = Instant.parse("2026-12-23T07:23:18Z");

    private static JobResult job(String name, String conclusion, String... messages) {
        JsonNode job = MAPPER.createObjectNode()
                .put("name", name)
                .put("html_url", "https://example.org/job")
                .put("conclusion", conclusion);
        if (messages.length == 0) {
            return JobResult.of(job, MissingNode.getInstance());
        }
        var annotations = MAPPER.createArrayNode();
        for (String message : messages) {
            annotations.addObject().put("message", message);
        }
        return JobResult.of(job, annotations);
    }

    private static String render(List<RunResult> runs, Instant now) {
        StringWriter writer = new StringWriter();
        Xhtml5BaseSink sink = new Xhtml5BaseSink(writer) {};
        MemoryCheckReport.generateReport(sink, runs, now);
        sink.flush();
        return writer.toString();
    }

    private static List<RunResult> runs(JobResult... jobs) {
        return List.of(new RunResult(STARTED_AT, "https://example.org/run", List.of(jobs)));
    }

    @Test
    void readsAllocationFromAnnotations() {
        JobResult success = job("Maven 3.10.x", "success", "Allocated 4.30 Giga bytes (4 619 214 424 bytes)");
        assertThat(success.allocation()).isEqualTo("4.30 GB");
        assertThat(success.isSuccess()).isTrue();
        assertThat(success.isLimitExceeded()).isFalse();

        JobResult failure = job(
                "Maven 4.0.x",
                "failure",
                "Process completed with exit code 2.",
                "Allocated 26.60 Giga bytes (28 557 941 304 bytes)");
        assertThat(failure.allocation()).isEqualTo("26.60 GB");
        assertThat(failure.isLimitExceeded()).isTrue();
    }

    @Test
    void failureWithoutAllocationIsNotAnExceededLimit() {
        assertThat(job("Maven 4.0.x", "failure", "Process completed with exit code 2.")
                        .isLimitExceeded())
                .isFalse();
        assertThat(job("Maven 4.0.x", "failure").isLimitExceeded()).isFalse();
    }

    @Test
    void displaysOneColumnPerVersion() {
        String html = render(
                runs(
                        job("Maven 4.0.x", "failure", "Allocated 26.60 Giga bytes (28 557 941 304 bytes)"),
                        job("Maven 3.10.x", "success", "Allocated 4.30 Giga bytes (4 619 214 424 bytes)")),
                STARTED_AT.plus(Duration.ofDays(1)));
        assertThat(html)
                .containsSubsequence("Maven 3.10.x", "Maven 4.0.x", "2026-12-23", "4.30 GB", "26.60 GB")
                .doesNotContain("outdated");
    }

    @Test
    void sortsColumnsByVersion() {
        String html = render(
                runs(
                        job("Maven 4.2.x (master)", "success"),
                        job("Maven 3.10.x", "success"),
                        job("Maven 4.0.x", "success"),
                        job("Maven 3.9.x", "success")),
                STARTED_AT);
        assertThat(html).containsSubsequence("Maven 3.9.x", "Maven 3.10.x", "Maven 4.0.x", "Maven 4.2.x (master)");
    }

    /** Two runs with one job each: 1 request for the list and 2 for each run. */
    private static List<RunResult> fetch(int failingRequest, IOException failure) throws InterruptedException {
        AtomicInteger requests = new AtomicInteger();
        return new MemoryCheckReport().fetchRuns(resource -> {
            if (requests.incrementAndGet() >= failingRequest) {
                throw failure;
            }
            if (resource.startsWith("actions/workflows/")) {
                return MAPPER.readTree("{\"workflow_runs\": ["
                        + "{\"id\": 2, \"run_started_at\": \"2026-12-23T07:23:18Z\"},"
                        + "{\"id\": 1, \"run_started_at\": \"2026-12-22T07:23:18Z\"}]}");
            }
            return resource.endsWith("/jobs")
                    ? MAPPER.readTree("{\"jobs\": [{\"id\": 3, \"name\": \"Maven\", \"conclusion\": \"success\"}]}")
                    : MAPPER.readTree("[{\"message\": \"Allocated 4.30 Giga bytes (4 619 214 424 bytes)\"}]");
        });
    }

    @Test
    void readsAllRuns() throws Exception {
        assertThat(fetch(Integer.MAX_VALUE, null))
                .hasSize(2)
                .allSatisfy(run -> assertThat(run.getJob("Maven").allocation()).isEqualTo("4.30 GB"));
    }

    @Test
    void keepsCompleteRunsIfRateLimitIsReached() throws Exception {
        IOException failure = new GitHubApi.RateLimitException("limit");
        assertThat(fetch(5, failure)).hasSize(1);
        assertThat(fetch(4, failure)).hasSize(1);
        assertThat(fetch(3, failure)).isNull();
        assertThat(fetch(1, failure)).isNull();
    }

    @Test
    void displaysRunWithoutAllocationOnOtherErrors() throws Exception {
        List<RunResult> runs = fetch(5, new IOException("HTTP 500"));
        assertThat(runs).hasSize(2);
        assertThat(runs.get(1).getJob("Maven").allocation()).isNull();
    }

    @Test
    void warnsAboutOutdatedResults() {
        assertThat(render(runs(job("Maven 3.10.x", "success")), STARTED_AT.plus(Duration.ofDays(4))))
                .contains("outdated", "2026-12-23");
    }

    @Test
    void displaysMissingResults() {
        assertThat(render(null, STARTED_AT)).contains("could not be read").doesNotContain("<table");
        assertThat(render(List.of(), STARTED_AT))
                .contains("There are no results")
                .doesNotContain("<table");
    }
}
