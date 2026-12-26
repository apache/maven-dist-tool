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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.apache.maven.artifact.versioning.ComparableVersion;
import org.apache.maven.dist.tools.AbstractDistCheckReport;
import org.apache.maven.dist.tools.ConfigurationLineInfo;
import org.apache.maven.dist.tools.jobs.GitHubApi;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.doxia.sink.SinkEventAttributes;
import org.apache.maven.doxia.sink.impl.SinkEventAttributeSet;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.reporting.MavenReportException;

/**
 * Generate a single page with the latest results of the
 * <a href="https://github.com/Bukama/maven-test-bench">Maven Test Bench</a>, which measures daily how much heap
 * several Maven versions allocate when running `mvn validate` on a third party project.
 *
 * @author Patrice Cavezzan
 */
@Mojo(name = "memory-check", requiresProject = false)
public class MemoryCheckReport extends AbstractDistCheckReport {

    private static final String GITHUB_REPOSITORY = "Bukama/maven-test-bench";
    /** Constant <code>GITHUB_REPOSITORY_URL="<a href="https://github.com/">...</a> + GITHUB_REPOSITORY"</code> */
    public static final String GITHUB_REPOSITORY_URL = "https://github.com/" + GITHUB_REPOSITORY;

    private static final String WORKFLOW = "memorycheck.yml";

    private static final String LIMITS_URL = GITHUB_REPOSITORY_URL
            + "/blob/master/maven-perf/src/test/java/org/quickperf/maven/bench/MvnValidateMaxAllocation.java";

    private static final int HISTORY_SIZE = 10;

    private static final Duration MAX_AGE = Duration.ofDays(3);

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneId.of("UTC"));

    /** Sorts by version, as 3.9.x would be displayed after 3.10.x in alphabetical order. */
    private static final Comparator<String> BY_VERSION =
            Comparator.comparing(ComparableVersion::new).thenComparing(Comparator.naturalOrder());

    /**
     * Memory Check Report constructor.
     */
    public MemoryCheckReport() {}

    /** {@inheritDoc} */
    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        try {
            List<RunResult> runs = fetchRuns(resource -> GitHubApi.read(GITHUB_REPOSITORY, resource));
            generateReport(getSink(), runs, Instant.now());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MavenReportException("Interrupted while reading the results of the memory check", e);
        }
    }

    /** Reads a resource of the GitHub repository. */
    @FunctionalInterface
    interface ResourceReader {
        JsonNode read(String resource) throws IOException, InterruptedException;
    }

    /**
     * Fetch the latest runs. If a request fails, e.g. because the rate limit of GitHub is reached, only the runs read
     * completely until then are returned.
     *
     * @param reader reads the resources
     * @return the results starting with the latest one, or {@code null} if none could be read
     * @throws InterruptedException if a request is interrupted
     */
    List<RunResult> fetchRuns(ResourceReader reader) throws InterruptedException {
        List<RunResult> results = new ArrayList<>();
        try {
            JsonNode runs = reader.read(
                    "actions/workflows/" + WORKFLOW + "/runs?branch=master&status=completed&per_page=" + HISTORY_SIZE);
            for (JsonNode run : runs.path("workflow_runs")) {
                results.add(fetchRun(reader, run));
            }
        } catch (IOException e) {
            getLog().warn("Only " + results.size() + " results of the memory check could be read: " + e.getMessage());
            return results.isEmpty() ? null : results;
        }
        return results;
    }

    private RunResult fetchRun(ResourceReader reader, JsonNode run) throws IOException, InterruptedException {
        List<JobResult> jobResults = new ArrayList<>();
        for (JsonNode job :
                reader.read("actions/runs/" + run.path("id").asText() + "/jobs").path("jobs")) {
            jobResults.add(JobResult.of(job, fetchAnnotations(reader, job)));
        }
        return new RunResult(
                Instant.parse(run.path("run_started_at").asText()),
                run.path("html_url").asText(),
                jobResults);
    }

    /** The jobs publish the measured allocation as annotation. Without it the status can still be displayed. */
    private JsonNode fetchAnnotations(ResourceReader reader, JsonNode job) throws IOException, InterruptedException {
        try {
            return reader.read("check-runs/" + job.path("id").asText() + "/annotations");
        } catch (GitHubApi.RateLimitException e) {
            throw e;
        } catch (IOException e) {
            getLog().warn("Failed to read the allocation of " + job.path("name").asText() + ": " + e.getMessage());
            return MissingNode.getInstance();
        }
    }

    /**
     * Generate the report.
     *
     * @param sink the sink to write to
     * @param runs the results starting with the latest one, or {@code null} if they could not be read
     * @param now the current time
     */
    static void generateReport(Sink sink, List<RunResult> runs, Instant now) {
        sink.head();
        sink.title();
        sink.text("Memory Check");
        sink.title_();
        sink.head_();

        sink.body();
        generateIntroduction(sink);
        if (runs == null) {
            generateWarning(sink, "The results could not be read from GitHub, see the log of the build for details.");
        } else if (runs.isEmpty()) {
            generateWarning(sink, "There are no results.");
        } else {
            Instant latest = runs.getFirst().startedAt();
            if (latest.isBefore(now.minus(MAX_AGE))) {
                generateWarning(
                        sink,
                        "The results are outdated: the check should run daily, but the latest run is from "
                                + DATE_FORMAT.format(latest) + ".");
            }
            generateTable(sink, runs);
        }
        sink.body_();
    }

    private static void generateIntroduction(Sink sink) {
        sink.paragraph();
        sink.text("The ");
        link(sink, GITHUB_REPOSITORY_URL, "Maven Test Bench");
        sink.text(" runs ");
        sink.rawText("<code>mvn validate</code>");
        sink.text(" daily on Apache Camel, a project with several hundred modules, and checks that the heap "
                + "allocated by the main thread stays below ");
        link(sink, LIMITS_URL, "a defined limit");
        sink.text(". This is the sum of all allocations, not the heap in use at one time.");
        sink.paragraph_();

        sink.list();
        generateLegend(sink, AbstractDistCheckReport::iconSuccess, "the allocation is below the limit");
        generateLegend(sink, AbstractDistCheckReport::iconError, "the allocation exceeds the limit");
        generateLegend(sink, AbstractDistCheckReport::iconWarning, "failed without a measured allocation");
        sink.list_();
    }

    private static void generateLegend(Sink sink, Consumer<Sink> icon, String text) {
        sink.listItem();
        icon.accept(sink);
        sink.text(" " + text);
        sink.listItem_();
    }

    private static void generateWarning(Sink sink, String text) {
        sink.paragraph();
        iconWarning(sink);
        sink.text(" " + text);
        sink.paragraph_();
    }

    private static void generateTable(Sink sink, List<RunResult> runs) {
        Collection<String> names = runs.stream()
                .flatMap(run -> run.jobs().stream())
                .map(JobResult::name)
                .collect(Collectors.toCollection(() -> new TreeSet<>(BY_VERSION)));

        sink.table();
        sink.tableRows(null, true);
        sink.tableRow();
        generateHeaderCell(sink, "Date");
        names.forEach(name -> generateHeaderCell(sink, name));
        sink.tableRow_();
        for (RunResult run : runs) {
            sink.tableRow();
            sink.tableCell();
            link(sink, run.url(), DATE_FORMAT.format(run.startedAt()));
            sink.tableCell_();
            for (String name : names) {
                sink.tableCell();
                generateJob(sink, run.getJob(name));
                sink.tableCell_();
            }
            sink.tableRow_();
        }
        sink.tableRows_();
        sink.table_();
    }

    private static void generateHeaderCell(Sink sink, String text) {
        sink.tableHeaderCell();
        sink.text(text);
        sink.tableHeaderCell_();
    }

    private static void generateJob(Sink sink, JobResult job) {
        if (job == null) {
            sink.text("-");
            return;
        }
        if (job.isSuccess()) {
            iconSuccess(sink);
        } else if (job.isLimitExceeded()) {
            iconError(sink);
        } else {
            iconWarning(sink);
        }
        sink.text(" ");
        link(sink, job.url(), job.allocation() == null ? job.conclusion() : job.allocation());
    }

    private static void link(Sink sink, String url, String text) {
        SinkEventAttributes attributes = new SinkEventAttributeSet();
        // open in new tab to avoid being blocked by iframe
        attributes.addAttribute(SinkEventAttributes.TARGET, "_blank");
        sink.link(url, attributes);
        sink.text(text);
        sink.link_();
    }

    /** {@inheritDoc} */
    @Override
    protected boolean isIndexPageCheck() {
        return false;
    }

    /** {@inheritDoc} */
    @Override
    protected void checkArtifact(ConfigurationLineInfo request, String repoBase) {}

    /** {@inheritDoc} */
    @Override
    protected String getFailuresFilename() {
        return null;
    }

    /** {@inheritDoc} */
    @Override
    public String getOutputName() {
        return "dist-tool-memory-check";
    }

    /** {@inheritDoc} */
    @Override
    public String getName(Locale locale) {
        return "Dist Tool> Memory Check";
    }

    /** {@inheritDoc} */
    @Override
    public String getDescription(Locale locale) {
        return "Display how much heap several Maven versions allocate, measured daily by the Maven Test Bench";
    }
}
