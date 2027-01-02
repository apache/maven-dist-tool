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
package org.apache.maven.dist.tools.jobs.master;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.maven.dist.tools.JsonRetry;
import org.apache.maven.dist.tools.jobs.AbstractJobsReport;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.reporting.MavenReportException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Generate report with build status of the Jenkins job for the master/main branch and the maintenance branches of every
 * Git repository in
 * <a href="https://ci-maven.apache.org/job/Maven/job/maven-box/">{@code maven-box} Apache Hosted Git Folder job</a>.
 *
 * @author Robert Scholte
 */
@Mojo(name = "list-master-jobs", requiresProject = false)
public class ListMasterJobsReport extends AbstractJobsReport {
    private static final String TITLE = "List Maintained Branch Jobs";

    private static final String MASTER = "master/main";

    /**
     * Maintained branches in addition to master/main by repository. They have to be maintained manually, because the
     * names don't tell whether a branch is still active: many repositories contain abandoned ones.
     */
    static final Map<String, List<String>> MAINTENANCE_BRANCHES = Map.ofEntries(
            Map.entry("maven", List.of("maven-3.9.x", "maven-3.10.x", "maven-4.0.x")),
            Map.entry("maven-archiver", List.of("maven-archiver-4.x")),
            Map.entry("maven-clean-plugin", List.of("maven-clean-plugin-4.x")),
            Map.entry("maven-compiler-plugin", List.of("maven-compiler-plugin-4.x")),
            Map.entry("maven-deploy-plugin", List.of("maven-deploy-plugin-4.x")),
            Map.entry("maven-filtering", List.of("maven-filtering-4.x")),
            Map.entry("maven-install-plugin", List.of("maven-install-plugin-4.x")),
            Map.entry("maven-jar-plugin", List.of("maven-jar-plugin-4.x")),
            Map.entry("maven-plugin-tools", List.of("maven-plugin-tools-3.x")),
            Map.entry("maven-resolver", List.of("maven-resolver-1.9.x")),
            Map.entry("maven-resources-plugin", List.of("maven-resources-plugin-4.x")),
            Map.entry("maven-source-plugin", List.of("maven-source-plugin-4.x")),
            Map.entry("maven-surefire", List.of("surefire-4.x")),
            Map.entry("maven-wagon", List.of("wagon-3.x")),
            Map.entry("maven-war-plugin", List.of("4.0.x")));

    /**
     * <p>Constructor for DistCheckSiteReport.</p>
     */
    public ListMasterJobsReport() {}

    /** {@inheritDoc} */
    @Override
    public String getOutputName() {
        return "dist-tool-master-jobs";
    }

    /** {@inheritDoc} */
    @Override
    public String getName(Locale locale) {
        return "Dist Tool> " + TITLE;
    }

    /** {@inheritDoc} */
    @Override
    public String getDescription(Locale locale) {
        return "Shows the status of the Jenkins jobs for the master/main and maintenance branches of every Git repository"
                + " on one page";
    }

    /** {@inheritDoc} */
    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        if (skipWithoutApiToken(TITLE)) {
            return;
        }
        Collection<String> repositoryNames = repositoryNames();
        MAINTENANCE_BRANCHES.keySet().stream()
                .filter(repo -> !repositoryNames.contains(repo))
                .forEach(repo -> getLog().warn("Maintenance branches configured for unknown repository " + repo));

        List<Result> repoStatus = Flux.fromIterable(repositoryNames)
                .flatMap(
                        repo -> JsonRetry.getAsync(MAVENBOX_JOBS_BASE_URL + repo
                                        + "/api/json?tree=jobs[name,url,color,lastBuild[result,number,timestamp]]")
                                .map(jsonNode -> buildResults(repo, jsonNode))
                                .onErrorResume(e -> {
                                    getLog().warn("Failed to read status for " + repo + " Jenkins job "
                                            + MAVENBOX_JOBS_BASE_URL + repo);
                                    return Mono.empty();
                                }),
                        concurrency)
                .flatMapIterable(results -> results)
                .collectList()
                .block();

        generateReport(repoStatus);
    }

    /**
     * Build the results of a repository: first the master/main branch, then the maintenance branches.
     *
     * @param repository the repository name
     * @param jsonNode the jobs of the repository
     * @return the results, empty if the jobs can't be read
     */
    List<Result> buildResults(String repository, JsonNode jsonNode) {
        JsonNode jobs = jsonNode.path("jobs");
        if (!jobs.isArray()) {
            getLog().warn("Failed to read jobs for " + repository + " Jenkins job " + MAVENBOX_JOBS_BASE_URL
                    + repository);
            return List.of();
        }

        List<Result> results = new ArrayList<>();
        results.add(findJob(jobs, "master")
                .or(() -> findJob(jobs, "main"))
                .map(job -> buildResult(repository, job))
                .orElseGet(() -> missingResult(repository, null)));
        for (String branch : MAINTENANCE_BRANCHES.getOrDefault(repository, List.of())) {
            results.add(findJob(jobs, branch)
                    .map(job -> buildResult(repository, job))
                    .orElseGet(() -> missingResult(repository, branch)));
        }
        return results;
    }

    private static Optional<JsonNode> findJob(JsonNode jobs, String branch) {
        return jobs.valueStream()
                .filter(job -> branch.equals(job.path("name").asText()))
                .findFirst();
    }

    private Result buildResult(String repository, JsonNode job) {
        // "result" is null while a build is still running, and lastBuild
        // itself is null for a job that has never run.
        JsonNode lastBuild = job.path("lastBuild");
        String status = lastBuild.path("result").asText("UNKNOWN");
        String buildUrl = job.path("url").asText() + lastBuild.path("number").asText("");

        Result result = new Result(repository, job.path("name").asText(), buildUrl);
        result.setStatus(status);
        result.setIcon(retrieveIcon(status));

        long timestamp = lastBuild.path("timestamp").asLong();
        if (timestamp != 0L) {
            result.setLastBuild(ZonedDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault()));
        }
        return result;
    }

    private Result missingResult(String repository, String branch) {
        getLog().info("No " + (branch == null ? MASTER : branch) + " job found for " + repository + " at "
                + MAVENBOX_JOBS_BASE_URL + repository);
        Result result = new Result(repository, branch, MAVENBOX_JOBS_BASE_URL + repository);
        result.setStatus("MISSING");
        result.setIcon(retrieveIcon("MISSING"));
        return result;
    }

    private String retrieveIcon(String status) {
        return switch (status) {
            case "FAILURE" -> "&#10060;"; // (red) CROSS MARK
            case "SUCCESS" -> "&#9989;"; // (green) WHITE HEAVY CHECK MARK
            case "UNKNOWN" -> "&#10068;"; // White Question Mark Ornament
            case "UNSTABLE" -> "&#9888;&#65039;"; // WARNING SIGN rendered as yellow
            case "MISSING" -> "&#9898;"; // medium white circle
            default -> "&#10068;"; // White Question Mark Ornament (same as Unknown)
        };
    }

    private void generateReport(List<Result> repoStatus) {
        Sink sink = getSink();

        sink.head();
        sink.title();
        sink.text(TITLE);
        sink.title_();
        sink.head_();

        sink.body();

        Map<String, List<Result>> groupedResults =
                repoStatus.stream().collect(Collectors.groupingBy(Result::getStatus));

        sink.paragraph();
        sink.link(MAVENBOX_JOBS_BASE_URL + "..");
        sink.text("Jenkins jobs");
        sink.link_();
        sink.text(" for the master/main and maintenance branches of "
                + repoStatus.stream().map(Result::getRepositoryName).distinct().count()
                + " repositories, worst status first: ");
        sink.text(groupedResults.entrySet().stream()
                        .sorted(Map.Entry.comparingByKey(resultComparator()))
                        .map(e -> e.getValue().size() + " " + e.getKey().toLowerCase(Locale.ROOT))
                        .collect(Collectors.joining(", "))
                + ".");
        sink.paragraph_();

        sink.paragraph();
        sink.text("The maintenance branches are configured manually. Missing means that there is no Jenkins job for the"
                + " branch, e.g. because it does not contain a Jenkinsfile.");
        sink.paragraph_();

        sink.table();
        sink.tableRows(
                new int[] {
                    Sink.JUSTIFY_CENTER, Sink.JUSTIFY_LEFT, Sink.JUSTIFY_LEFT, Sink.JUSTIFY_LEFT, Sink.JUSTIFY_LEFT
                },
                true);

        sink.tableRow();
        for (String header : new String[] {"Status", "Repository", "Branch", "Last build", "Sources"}) {
            sink.tableHeaderCell();
            sink.text(header);
            sink.tableHeaderCell_();
        }
        sink.tableRow_();

        groupedResults.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(resultComparator()))
                .forEach(e -> e.getValue().stream()
                        // Results arrive in completion order, which differs on every
                        // run; sort so the page is stable and diffable. The
                        // branches of a repository are already in order.
                        .sorted(Comparator.comparing(Result::getRepositoryName))
                        .forEach(r -> renderJobResult(sink, r)));

        sink.tableRows_();
        sink.table_();
        sink.body_();
    }

    private void renderJobResult(Sink sink, Result r) {
        sink.tableRow();

        sink.tableCell();
        sink.rawText(r.getIcon() + " " + r.getStatus());
        sink.tableCell_();

        sink.tableCell();
        sink.link(r.getBuildUrl());
        sink.rawText(r.getRepositoryName());
        sink.link_();
        sink.tableCell_();

        sink.tableCell();
        sink.text(r.getBranch() == null ? MASTER : r.getBranch());
        sink.tableCell_();

        sink.tableCell();
        boolean stale = (r.getLastBuild() == null)
                || r.getLastBuild().isBefore(ZonedDateTime.now().minusMonths(1));
        sink.rawText("<span"
                + (stale ? " class=\"text-red\" title=\"no build in the last month\"" : "")
                + ">"
                + ((r.getLastBuild() == null) ? "-" : r.getLastBuild().format(DateTimeFormatter.ISO_LOCAL_DATE))
                + "</span>");
        sink.tableCell_();

        sink.tableCell();
        sink.link(GITHUB_URL + r.getRepositoryName() + (r.getBranch() == null ? "" : "/tree/" + r.getBranch()));
        sink.text("GitHub");
        sink.link_();
        sink.tableCell_();

        sink.tableRow_();
    }

    private Comparator<String> resultComparator() {
        final List<String> orderedStatus = Arrays.asList("FAILURE", "UNSTABLE", "UNKNOWN", "MISSING", "SUCCESS");
        return (l, r) -> {
            return Integer.compare(orderedStatus.indexOf(l), orderedStatus.indexOf(r));
        };
    }
}
