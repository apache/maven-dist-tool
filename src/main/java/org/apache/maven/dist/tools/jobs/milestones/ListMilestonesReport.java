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
package org.apache.maven.dist.tools.jobs.milestones;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.apache.maven.dist.tools.jobs.AbstractJobsReport;
import org.apache.maven.dist.tools.jobs.GitHubApi;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.reporting.MavenReportException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Generate report with the open GitHub milestones of every Git repository, checking if Release Drafter can clearly assign
 * a merged pull request to one of them.
 */
@Mojo(name = "list-milestones", requiresProject = false)
public class ListMilestonesReport extends AbstractJobsReport {
    private static final String TITLE = "List GitHub Milestones";

    private static final String CONVENTIONS_URL =
            "https://maven.apache.org/developers/conventions/github.html#Release_Notes";

    private static final String RELEASE_DRAFTER_CONFIG = ".github/release-drafter.yml";

    private static final String CONFLICT_ICON = "&#10060;"; // (red) CROSS MARK

    private static final String SUSPICIOUS_ICON = "&#9888;&#65039;"; // WARNING SIGN rendered as yellow

    private static final String VALID_ICON = "&#9989;"; // (green) WHITE HEAVY CHECK MARK

    /**
     * List Milestones Constructor.
     */
    public ListMilestonesReport() {}

    /** {@inheritDoc} */
    @Override
    public String getOutputName() {
        return "dist-tool-milestones";
    }

    /** {@inheritDoc} */
    @Override
    public String getName(Locale locale) {
        return "Dist Tool> List GitHub Milestones";
    }

    /** {@inheritDoc} */
    @Override
    public String getDescription(Locale locale) {
        return "Shows the open GitHub milestones of every Git repository and their conflicts on one page";
    }

    /** {@inheritDoc} */
    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        if (!GitHubApi.hasToken()) {
            getLog().warn(GitHubApi.TOKEN_ENV + " is not set: skipping " + TITLE);
            generateSkippedReport();
            return;
        }

        Collection<String> repositoryNames = repositoryNames();
        Queue<String> failed = new ConcurrentLinkedQueue<>();

        List<Result> results = Flux.fromIterable(repositoryNames)
                .flatMap(
                        repo -> Mono.fromCallable(() -> fetchResult(repo))
                                .subscribeOn(Schedulers.boundedElastic())
                                .onErrorResume(e -> {
                                    getLog().warn("Failed to check GitHub milestones of " + repo + ": "
                                            + e.getMessage());
                                    failed.add(repo);
                                    return Mono.empty();
                                }),
                        concurrency)
                .collectSortedList(Comparator.comparing(Result::repositoryName))
                .block();

        generateReport(results, failed.stream().sorted().toList());
    }

    private Result fetchResult(String repository) throws Exception {
        if (!hasFile(repository, RELEASE_DRAFTER_CONFIG)) {
            return Result.withoutReleaseDrafter(repository);
        }

        List<Milestone> milestones = GitHubApi.list(repository, "milestones?state=open").stream()
                .map(m -> Milestone.of(
                        m.path("title").asText(),
                        m.path("html_url").asText(),
                        m.path("description").asText("")))
                .sorted(Comparator.comparing(Milestone::title))
                .toList();
        // the branches are only needed to check the ones defined by the milestones
        Collection<String> branches =
                milestones.stream().anyMatch(m -> m.branch() != null) ? getBranches(repository) : List.of();
        return new Result(repository, true, milestones, branches);
    }

    private void startBody(Sink sink) {
        sink.head();
        sink.title();
        sink.text(TITLE);
        sink.title_();
        sink.head_();
        sink.body();
    }

    private void generateSkippedReport() {
        Sink sink = getSink();
        startBody(sink);
        sink.paragraph();
        sink.text(
                "This report was not generated: it reads the GitHub milestones through the GitHub API, which needs the "
                        + GitHubApi.TOKEN_ENV + " environment variable.");
        sink.paragraph_();
        sink.body_();
    }

    private void generateReport(List<Result> results, List<String> failed) {
        Sink sink = getSink();
        startBody(sink);

        sink.paragraph();
        sink.rawText("This report lists the open GitHub milestones of each repository with the branch defined by "
                + "<code>branch: &lt;branchname&gt;</code> in their description. "
                + "Release Drafter uses it to find the GitHub milestone of a merged pull request. "
                + "For more information see the <a href=\"" + CONVENTIONS_URL
                + "\">Maven GitHub conventions</a>.<br>");
        sink.rawText("Only repositories with a <code>" + RELEASE_DRAFTER_CONFIG + "</code> are checked, "
                + "all others don't use Release Drafter and are always valid.<br>");
        sink.rawText(
                "Without an open GitHub milestone there is a conflict, a single one never has a conflict. With several open GitHub milestones each one must define a "
                        + "branch, and no branch may be used twice, otherwise there is a conflict.<br>");
        sink.rawText(CONFLICT_ICON + " marks missing GitHub milestones and those with a missing or duplicate branch, "
                + SUSPICIOUS_ICON
                + " marks GitHub milestones linked to a non-existing branch, " + VALID_ICON
                + " marks GitHub milestones without any of these problems.<br>");
        sink.rawText("Repositories with both problems are listed in both tables.");
        sink.paragraph_();

        if (!failed.isEmpty()) {
            sink.paragraph();
            sink.text("The GitHub milestones of these repositories could not be checked: " + String.join(", ", failed));
            sink.paragraph_();
        }

        generateTable(
                sink,
                "Repositories with conflicting GitHub milestones",
                results.stream().filter(Result::hasConflict).toList());
        generateTable(
                sink,
                "Repositories with GitHub milestones linked to non-existing branches",
                results.stream().filter(Result::hasSuspicious).toList());
        generateTable(
                sink,
                "Repositories with valid GitHub milestones",
                results.stream()
                        .filter(r -> !r.hasConflict() && !r.hasSuspicious())
                        .toList());

        sink.body_();
    }

    private static String getIcons(Result result, Milestone milestone) {
        String icons = (result.isConflicting(milestone) ? CONFLICT_ICON : "")
                + (result.isSuspicious(milestone) ? SUSPICIOUS_ICON : "");
        return icons.isEmpty() ? VALID_ICON : icons;
    }

    private void generateTable(Sink sink, String title, List<Result> results) {
        sink.section1();
        sink.sectionTitle1();
        sink.text(title + " (" + results.size() + ")");
        sink.sectionTitle1_();

        sink.table();
        sink.tableRows(new int[] {Sink.JUSTIFY_LEFT, Sink.JUSTIFY_LEFT}, true);
        sink.tableRow();
        sink.tableHeaderCell();
        sink.text("Repository");
        sink.tableHeaderCell_();
        sink.tableHeaderCell();
        sink.text("Open GitHub milestones");
        sink.tableHeaderCell_();
        sink.tableRow_();

        for (Result result : results) {
            sink.tableRow();
            sink.tableCell();
            sink.link(GITHUB_URL + result.repositoryName());
            sink.text(result.repositoryName());
            sink.link_();
            sink.tableCell_();
            sink.tableCell();
            if (!result.releaseDrafterUsed()) {
                sink.text("Release-Drafter not used");
            } else if (result.isMilestoneMissing()) {
                sink.rawText(CONFLICT_ICON + " no open GitHub milestones");
            } else {
                sink.list();
                for (Milestone milestone : result.milestones()) {
                    sink.listItem();
                    sink.rawText(getIcons(result, milestone) + " ");
                    sink.link(milestone.url());
                    sink.text(milestone.title());
                    sink.link_();
                    sink.text(milestone.branch() == null ? " (no branch)" : " (branch: " + milestone.branch() + ")");
                    sink.listItem_();
                }
                sink.list_();
            }
            sink.tableCell_();
            sink.tableRow_();
        }

        sink.tableRows_();
        sink.table_();
        sink.section1_();
    }
}
