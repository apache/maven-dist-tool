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
package org.apache.maven.dist.tools.jobs.branches;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.maven.dist.tools.JsonRetry;
import org.apache.maven.dist.tools.jobs.AbstractJobsReport;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.doxia.sink.SinkEventAttributes;
import org.apache.maven.doxia.sink.impl.SinkEventAttributeSet;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.reporting.MavenReportException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Ref;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/**
 * Generate report with build status of the Jenkins job for the master branch of every Git repository in
 * <a href="https://ci-maven.apache.org/job/Maven/job/maven-box/">{@code maven-box} Apache Hosted Git Folder job</a>.
 *
 * @author Robert Scholte
 */
@Mojo(name = "list-branches", requiresProject = false)
public class ListBranchesReport extends AbstractJobsReport {
    private static final String GITHUB_URL = "https://github.com/apache/";

    private static final String DEPENDABOT_CONFIG = ".github/dependabot.yml";

    private static final String GITHUB_API_URL = "https://api.github.com/repos/apache/";

    /**
     * Environment variable with the GitHub API token, used to read the open pull requests.
     */
    private static final String GITHUB_TOKEN_ENV = "GITHUB_DISTTOOL_TOKEN";

    private static final Pattern NEXT_PAGE_LINK = Pattern.compile("<([^>]+)>;\\s*rel=\"next\"");

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final HttpClient gitHubClient = HttpClient.newHttpClient();

    /**
     * List Branches Constructor.
     */
    public ListBranchesReport() {}

    /** {@inheritDoc} */
    @Override
    public String getOutputName() {
        return "dist-tool-branches";
    }

    /** {@inheritDoc} */
    @Override
    public String getName(Locale locale) {
        return "Dist Tool> List Branches";
    }

    /** {@inheritDoc} */
    @Override
    public String getDescription(Locale locale) {
        return "Shows the list of branches of every Git repository on one page";
    }

    /** {@inheritDoc} */
    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        if (skipWithoutApiToken("List Branches")) {
            return;
        }
        if (StringUtils.isBlank(System.getenv(GITHUB_TOKEN_ENV))) {
            getLog().warn(GITHUB_TOKEN_ENV
                    + " is not set: skipping all GitHub API calls, open pull requests can't be determined");
        }
        Collection<String> repositoryNames = repositoryNames();

        List<Result> repoStatus = Flux.fromIterable(repositoryNames)
                .flatMap(
                        repo -> fetchResult(repo).onErrorResume(e -> {
                            getLog().warn("Failed to read status for " + repo + " Jenkins job " + MAVENBOX_JOBS_BASE_URL
                                    + repo);
                            return Mono.empty();
                        }),
                        concurrency)
                .collectList()
                .block();

        generateReport(repoStatus);
    }

    private Mono<Result> fetchResult(String repository) {
        String repositoryJobUrl = MAVENBOX_JOBS_BASE_URL + repository + "/api/json?tree=jobs[name]";

        Mono<JsonNode> jenkinsMono = JsonRetry.getAsync(repositoryJobUrl);
        Scheduler scheduler = Schedulers.fromExecutorService(Executors.newVirtualThreadPerTaskExecutor());
        Mono<Collection<String>> branchesMono =
                Mono.fromCallable(() -> getBranches(repository)).subscribeOn(scheduler);
        Mono<Optional<Map<String, Integer>>> openPullRequestBranchesMono =
                Mono.fromCallable(() -> getOpenPullRequestBranches(repository)).subscribeOn(scheduler);

        return Mono.zip(jenkinsMono, branchesMono, openPullRequestBranchesMono).map(tuple -> {
            JsonNode jenkinsBranchesDoc = tuple.getT1();
            Collection<String> gitBranches = tuple.getT2();
            Optional<Map<String, Integer>> openPullRequestBranches = tuple.getT3();

            Result result = new Result(repository, repositoryJobUrl);
            String masterBranchName = null;
            int masterBranchesGit = 0;
            int masterBranchesJenkins = 0;
            Collection<String> dependabotBranchesGit = new ArrayList<>();
            Collection<String> dependabotBranchesJenkins = new ArrayList<>();
            Collection<String> dependabotBranchesClosed = new ArrayList<>();
            Collection<String> openPrBranchesGit = new ArrayList<>();
            Collection<String> openPrBranchesJenkins = new ArrayList<>();
            Collection<String> restGit = new ArrayList<>();
            Collection<String> restJenkins = new ArrayList<>();

            for (String branch : gitBranches) {
                if ("master".equals(branch) || "main".equals(branch)) {
                    masterBranchesGit++;
                    if (masterBranchName == null) {
                        masterBranchName = branch;
                    }

                    if (jenkinsBranchesDoc
                            .get("jobs")
                            .valueStream()
                            .anyMatch(n -> n.get("name").asText().equals(branch))) {
                        masterBranchesJenkins++;
                    }
                } else if (branch.startsWith("dependabot/")) {
                    dependabotBranchesGit.add(branch);
                    // Dependabot opens a pull request for each of its branches: without an open one it was
                    // closed or merged, but the branch was not deleted
                    if (openPullRequestBranches.isPresent()
                            && !openPullRequestBranches.get().containsKey(branch)) {
                        dependabotBranchesClosed.add(branch);
                    }
                    if (jenkinsBranchesDoc
                            .get("jobs")
                            .valueStream()
                            .anyMatch(n -> n.get("name").asText().equals(branch))) {
                        dependabotBranchesJenkins.add(branch);
                    }
                } else if (openPullRequestBranches.isPresent()
                        && openPullRequestBranches.get().containsKey(branch)) {
                    openPrBranchesGit.add(branch);
                    // Jenkins builds branches with an open pull request as job "PR-<number>"
                    String pullRequestJob =
                            "PR-" + openPullRequestBranches.get().get(branch);
                    if (jenkinsBranchesDoc
                            .get("jobs")
                            .valueStream()
                            .anyMatch(n -> n.get("name").asText().equals(pullRequestJob))) {
                        openPrBranchesJenkins.add(branch);
                    }
                } else {
                    restGit.add(branch);
                    if (jenkinsBranchesDoc
                            .get("jobs")
                            .valueStream()
                            .anyMatch(n -> n.get("name").asText().equals(branch))) {
                        restJenkins.add(branch);
                    }
                }
            }

            result.setMasterBranchName(masterBranchName);
            result.setMasterBranchesGit(masterBranchesGit);
            result.setMasterBranchesJenkins(masterBranchesJenkins);
            result.setDependabotBranchesGit(dependabotBranchesGit);
            result.setDependabotBranchesJenkins(dependabotBranchesJenkins);
            result.setDependabotBranchesClosed(dependabotBranchesClosed);
            result.setOpenPrChecked(openPullRequestBranches.isPresent());
            result.setOpenPrBranchesGit(openPrBranchesGit);
            result.setOpenPrBranchesJenkins(openPrBranchesJenkins);
            result.setRestGit(restGit);
            result.setRestJenkins(restJenkins);

            return result;
        });
    }

    private String getGitHubBranchesUrl(String repository) {
        return GITHUB_URL + repository + "/branches/all";
    }

    private String getGitHubBranchUrl(String repository, String branch) {
        return GITHUB_URL + repository + "/tree/" + branch;
    }

    private String getJenkinsBranchUrl(String repository, String branch) {
        return MAVENBOX_JOBS_BASE_URL + repository + "/job/" + branch + "/";
    }

    @SuppressWarnings("checkstyle:MethodLength")
    private void generateReport(List<Result> repoStatus) {
        AtomicInteger masterJenkinsTotal = new AtomicInteger();
        AtomicInteger masterGitTotal = new AtomicInteger();
        AtomicInteger dependabotJenkinsTotal = new AtomicInteger();
        AtomicInteger dependabotGitTotal = new AtomicInteger();
        AtomicInteger dependabotClosedTotal = new AtomicInteger();
        AtomicInteger openPrJenkinsTotal = new AtomicInteger();
        AtomicInteger openPrGitTotal = new AtomicInteger();
        AtomicInteger restJenkinsTotal = new AtomicInteger();
        AtomicInteger restGitTotal = new AtomicInteger();

        Sink sink = getSink();

        sink.head();
        sink.title();
        sink.text("List Branches");
        sink.title_();
        sink.head_();

        sink.body();
        sink.paragraph();
        sink.rawText(
                "This report counts branches for each repository (no forks) on GitHub and checks if a Jenkins job exists for this branch.<br>");
        sink.rawText("Values are shown as <code>jenkinsBranches / gitBranches</code>, "
                + "because not all branches end up in Jenkins, this depends on the existence of the Jenkinsfile.<br>");
        sink.rawText("Hover over the values to see branch names, values link to Jenkins or GitHub.<br>");
        sink.rawText("<code>0 / 0</code> means there are no such branches.<br>");
        sink.rawText("For Dependabot: <code>0 / 0</code> means there's a <code>" + DEPENDABOT_CONFIG
                + "</code> but no open Dependabot branches, <code>no config</code> means there's no <code>"
                + DEPENDABOT_CONFIG + "</code> and <code>?</code> means it could not be checked. "
                + "<code>(n closed)</code> means n of the Dependabot branches belong to a closed or merged "
                + "pull request, but the branch was not deleted.<br>");
        sink.rawText("Open PR: branches with an open pull request (except Dependabot branches), "
                + "<code>0 / 0</code> means there are no branches with an open pull request, "
                + "<code>?</code> means the pull requests could not be read from the GitHub API "
                + "(the <code>" + GITHUB_TOKEN_ENV + "</code> environment variable is required), "
                + "these branches are then counted in Others, without their Jenkins jobs "
                + "(named <code>PR-n</code>), and closed Dependabot pull requests are not detected.");
        sink.paragraph_();

        sink.table();
        // Repository, Branches:, master/main, Dependabot, Open PR, Others, Total
        int[] justification = {
            Sink.JUSTIFY_LEFT,
            Sink.JUSTIFY_LEFT,
            Sink.JUSTIFY_CENTER,
            Sink.JUSTIFY_CENTER,
            Sink.JUSTIFY_CENTER,
            Sink.JUSTIFY_CENTER,
            Sink.JUSTIFY_CENTER
        };
        sink.tableRows(justification, true);
        // the justification only applies to data cells, so center the header cells explicitly
        SinkEventAttributes centered = new SinkEventAttributeSet();
        centered.addAttribute(SinkEventAttributes.STYLE, "text-align: center;");
        sink.tableRow();
        sink.tableHeaderCell();
        sink.text("Repository");
        sink.tableHeaderCell_();
        sink.tableHeaderCell();
        sink.text("Branches:");
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text("master/main");
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text("Dependabot");
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text("Open PR");
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text("Others");
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text("Total");
        sink.tableHeaderCell_();
        sink.tableRow_();

        repoStatus.stream()
                .sorted(Comparator.comparing(Result::getTotalJenkins)
                        .thenComparing(Result::getTotalGit)
                        .reversed())
                .forEach(r -> {
                    sink.tableRow();

                    // GitHub
                    sink.tableCell();
                    sink.link(GITHUB_URL + r.getRepositoryName());
                    sink.text(r.getRepositoryName());
                    sink.link_();
                    sink.tableCell_();

                    // branches:
                    sink.tableCell();
                    sink.tableCell_();

                    // master/main
                    sink.tableCell();
                    String masterBranchName = r.getMasterBranchName();
                    if (masterBranchName == null) {
                        sink.text(r.getMasterBranchesJenkins() + " / " + r.getMasterBranchesGit());
                    } else {
                        if (r.getMasterBranchesJenkins() > 0) {
                            SinkEventAttributes jenkinsLinkAttributes = new SinkEventAttributeSet();
                            jenkinsLinkAttributes.addAttribute(SinkEventAttributes.TITLE, masterBranchName);
                            sink.link(
                                    getJenkinsBranchUrl(r.getRepositoryName(), masterBranchName),
                                    jenkinsLinkAttributes);
                            sink.text(String.valueOf(r.getMasterBranchesJenkins()));
                            sink.link_();
                        } else {
                            sink.text(String.valueOf(r.getMasterBranchesJenkins()));
                        }
                        sink.text(" / ");
                        SinkEventAttributes gitLinkAttributes = new SinkEventAttributeSet();
                        gitLinkAttributes.addAttribute(
                                SinkEventAttributes.TITLE,
                                r.getMasterBranchesJenkins() > 0
                                        ? masterBranchName
                                        : "-- non-Jenkins branches --\n" + masterBranchName);
                        sink.link(getGitHubBranchUrl(r.getRepositoryName(), masterBranchName), gitLinkAttributes);
                        sink.text(String.valueOf(r.getMasterBranchesGit()));
                        sink.link_();
                    }
                    sink.tableCell_();
                    masterJenkinsTotal.addAndGet(r.getMasterBranchesJenkins());
                    masterGitTotal.addAndGet(r.getMasterBranchesGit());

                    // dependabot branches
                    sink.tableCell();
                    if (r.getDependabotBranchesGit().isEmpty()) {
                        try {
                            if (hasDependabotYml(r.getRepositoryName())) {
                                sink.text("0 / 0");
                            } else {
                                sink.link(GITHUB_URL + r.getRepositoryName() + "/tree/HEAD/.github");
                                sink.text("no config");
                                sink.link_();
                            }
                        } catch (IOException e) {
                            getLog().warn("Failed to check " + DEPENDABOT_CONFIG + " of " + r.getRepositoryName(), e);
                            sink.text("?");
                        }
                    } else {
                        SinkEventAttributes jenkinsLinkAttributes = new SinkEventAttributeSet();
                        jenkinsLinkAttributes.addAttribute(
                                SinkEventAttributes.TITLE,
                                r.getDependabotBranchesJenkins().stream().collect(Collectors.joining("\n")));

                        SinkEventAttributes gitLinkAttributes = new SinkEventAttributeSet();
                        r.getDependabotBranchesGit().stream()
                                .filter(n -> !r.getDependabotBranchesJenkins().contains(n))
                                .reduce((n1, n2) -> n1 + "\n" + n2)
                                .ifPresent(t -> gitLinkAttributes.addAttribute(
                                        SinkEventAttributes.TITLE, "-- non-Jenkins branches --\n" + t));

                        sink.bold();
                        sink.link(r.getBuildUrl(), jenkinsLinkAttributes);
                        sink.rawText(
                                String.valueOf(r.getDependabotBranchesJenkins().size()));
                        sink.link_();
                        sink.text(" / ");
                        sink.link(getGitHubBranchesUrl(r.getRepositoryName()), gitLinkAttributes);
                        sink.rawText(String.valueOf(r.getDependabotBranchesGit().size()));
                        sink.link_();
                        sink.bold_();

                        if (!r.getDependabotBranchesClosed().isEmpty()) {
                            SinkEventAttributes closedAttributes = new SinkEventAttributeSet();
                            closedAttributes.addAttribute(
                                    SinkEventAttributes.TITLE, String.join("\n", r.getDependabotBranchesClosed()));
                            sink.text(" (");
                            sink.inline(closedAttributes);
                            sink.text(r.getDependabotBranchesClosed().size() + " closed");
                            sink.inline_();
                            sink.text(")");
                            dependabotClosedTotal.addAndGet(
                                    r.getDependabotBranchesClosed().size());
                        }

                        dependabotJenkinsTotal.addAndGet(
                                r.getDependabotBranchesJenkins().size());
                        dependabotGitTotal.addAndGet(
                                r.getDependabotBranchesGit().size());
                    }
                    sink.tableCell_();

                    // open pull requests
                    sink.tableCell();
                    if (!r.isOpenPrChecked()) {
                        sink.text("?");
                    } else if (r.getOpenPrBranchesGit().isEmpty()) {
                        sink.text("0 / 0");
                    } else {
                        SinkEventAttributes openPrLinkAttributes = new SinkEventAttributeSet();
                        openPrLinkAttributes.addAttribute(
                                SinkEventAttributes.TITLE,
                                r.getOpenPrBranchesJenkins().stream().collect(Collectors.joining("\n")));

                        SinkEventAttributes gitLinkAttributes = new SinkEventAttributeSet();
                        r.getOpenPrBranchesGit().stream()
                                .filter(n -> !r.getOpenPrBranchesJenkins().contains(n))
                                .reduce((n1, n2) -> n1 + "\n" + n2)
                                .ifPresent(t -> gitLinkAttributes.addAttribute(
                                        SinkEventAttributes.TITLE, "-- non-Jenkins branches --\n" + t));

                        sink.bold();
                        sink.link(r.getBuildUrl(), openPrLinkAttributes);
                        sink.rawText(String.valueOf(r.getOpenPrBranchesJenkins().size()));
                        sink.link_();
                        sink.text(" / ");
                        sink.link(GITHUB_URL + r.getRepositoryName() + "/pulls", gitLinkAttributes);
                        sink.rawText(String.valueOf(r.getOpenPrBranchesGit().size()));
                        sink.link_();
                        sink.bold_();

                        openPrJenkinsTotal.addAndGet(
                                r.getOpenPrBranchesJenkins().size());
                        openPrGitTotal.addAndGet(r.getOpenPrBranchesGit().size());
                    }
                    sink.tableCell_();

                    // others
                    sink.tableCell();
                    if (r.getRestGit().isEmpty()) {
                        sink.text("0 / 0");
                    } else {
                        SinkEventAttributes restLinkAttributes = new SinkEventAttributeSet();
                        restLinkAttributes.addAttribute(
                                SinkEventAttributes.TITLE,
                                r.getRestJenkins().stream().collect(Collectors.joining("\n")));

                        SinkEventAttributes gitLinkAttributes = new SinkEventAttributeSet();
                        r.getRestGit().stream()
                                .filter(n -> !r.getRestJenkins().contains(n))
                                .reduce((n1, n2) -> n1 + "\n" + n2)
                                .ifPresent(t -> gitLinkAttributes.addAttribute(
                                        SinkEventAttributes.TITLE, "-- non-Jenkins branches --\n" + t));

                        sink.bold();
                        sink.link(r.getBuildUrl(), restLinkAttributes);
                        sink.rawText(String.valueOf(r.getRestJenkins().size()));
                        sink.link_();
                        sink.text(" / ");
                        sink.link(getGitHubBranchesUrl(r.getRepositoryName()), gitLinkAttributes);
                        sink.rawText(String.valueOf(r.getRestGit().size()));
                        sink.link_();
                        sink.bold_();

                        restJenkinsTotal.addAndGet(r.getRestJenkins().size());
                        restGitTotal.addAndGet(r.getRestGit().size());
                    }
                    sink.tableCell_();

                    // total
                    sink.tableCell();
                    sink.text(r.getTotalJenkins() + " / " + r.getTotalGit());
                    sink.tableCell_();

                    sink.tableRow_();
                });

        sink.tableRow();
        sink.tableHeaderCell();
        sink.tableHeaderCell_();
        // branches:
        sink.tableCell();
        sink.text("Total");
        sink.tableCell_();
        sink.tableHeaderCell(centered);
        sink.text(masterJenkinsTotal.get() + " / " + masterGitTotal.get());
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text(dependabotJenkinsTotal.get() + " / " + dependabotGitTotal.get()
                + (dependabotClosedTotal.get() > 0 ? " (" + dependabotClosedTotal.get() + " closed)" : ""));
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        // without any readable repository (e.g. no token) the total is unknown, not zero
        sink.text(
                repoStatus.stream().anyMatch(Result::isOpenPrChecked)
                        ? openPrJenkinsTotal.get() + " / " + openPrGitTotal.get()
                        : "?");
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text(restJenkinsTotal.get() + " / " + restGitTotal.get());
        sink.tableHeaderCell_();
        sink.tableHeaderCell(centered);
        sink.text((masterJenkinsTotal.get()
                        + dependabotJenkinsTotal.get()
                        + openPrJenkinsTotal.get()
                        + restJenkinsTotal.get())
                + " / "
                + (masterGitTotal.get() + dependabotGitTotal.get() + openPrGitTotal.get() + restGitTotal.get()));
        sink.tableHeaderCell_();
        sink.tableRow_();

        sink.tableRows_();
        sink.table_();
        sink.body_();
    }

    /**
     * <p>hasDependabotYml.</p>
     *
     * @param repositoryName a {@link java.lang.String} object
     * @return a boolean
     * @throws java.io.IOException if any.
     */
    protected static boolean hasDependabotYml(String repositoryName) throws IOException {
        URL url = new URL(GITHUB_URL + repositoryName + "/blob/HEAD/" + DEPENDABOT_CONFIG);

        HttpURLConnection con = (HttpURLConnection) url.openConnection();
        con.setRequestMethod("HEAD");

        return con.getResponseCode() == HttpURLConnection.HTTP_OK;
    }

    /**
     * Read the branches of the repository with an open pull request from the GitHub API. Pull requests
     * from forks are ignored, since their branches are not part of the repository.
     *
     * @param repository the repository name
     * @return the branch names with the number of their pull request, or empty if they could not be read
     *         (no token or API error)
     */
    private Optional<Map<String, Integer>> getOpenPullRequestBranches(String repository) {
        String token = System.getenv(GITHUB_TOKEN_ENV);
        if (StringUtils.isBlank(token)) {
            return Optional.empty();
        }

        Map<String, Integer> branches = new HashMap<>();
        String url = GITHUB_API_URL + repository + "/pulls?state=open&per_page=100";
        try {
            while (url != null) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .header("Accept", "application/vnd.github+json")
                        .header("Authorization", "Bearer " + token)
                        .header("X-GitHub-Api-Version", "2022-11-28")
                        .timeout(Duration.ofSeconds(60))
                        .GET()
                        .build();
                HttpResponse<String> response = gitHubClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != HttpURLConnection.HTTP_OK) {
                    getLog().warn("Failed to read open pull requests of " + repository + " from GitHub: HTTP "
                            + response.statusCode());
                    return Optional.empty();
                }

                for (JsonNode pullRequest : OBJECT_MAPPER.readTree(response.body())) {
                    JsonNode head = pullRequest.path("head");
                    if (("apache/" + repository)
                            .equalsIgnoreCase(
                                    head.path("repo").path("full_name").asText())) {
                        branches.put(
                                head.path("ref").asText(),
                                pullRequest.path("number").asInt());
                    }
                }

                url = response.headers()
                        .firstValue("Link")
                        .map(NEXT_PAGE_LINK::matcher)
                        .filter(Matcher::find)
                        .map(m -> m.group(1))
                        .orElse(null);
            }
        } catch (IOException e) {
            getLog().warn("Failed to read open pull requests of " + repository + " from GitHub", e);
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
        return Optional.of(branches);
    }

    private Collection<String> getBranches(String repository) throws GitAPIException {
        final var refs = Git.lsRemoteRepository()
                .setHeads(true)
                .setTags(false)
                .setRemote(GITHUB_URL + repository + ".git")
                .call();

        final var branches = new ArrayList<String>();
        for (final Ref ref : refs) {
            final var name = ref.getName();
            var branch = name.substring(11);
            branches.add(branch);
            System.out.println(branch);
        }
        return branches;
    }
}
