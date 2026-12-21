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
package org.apache.maven.dist.tools.source;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.dist.tools.AbstractDistCheckReport;
import org.apache.maven.dist.tools.ConfigurationLineInfo;
import org.apache.maven.dist.tools.JsoupRetry;
import org.apache.maven.doxia.markup.HtmlMarkup;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.doxia.sink.impl.SinkEventAttributeSet;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.reporting.MavenReportException;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/**
 * Check presence of source-release.zip in distribution area and central repo
 *
 * @author skygo
 */
@Mojo(name = "check-source-release", requiresProject = false)
public class DistCheckSourceReleaseReport extends AbstractDistCheckReport {
    private static final String NOT_IN_DISTRIBUTION_AREA = "_not_in_distribution_area_";

    /** Constant <code>FAILURES_FILENAME="check-source-release.log"</code> */
    public static final String FAILURES_FILENAME = "check-source-release.log";

    /**
     * Dist Check Source Release Report
     */
    public DistCheckSourceReleaseReport() {}

    /** {@inheritDoc} */
    @Override
    protected boolean isIndexPageCheck() {
        return false;
    }

    /**
     * Ignore dist failure for <code>artifactId</code> or <code>artifactId:version</code>
     */
    @Parameter
    protected List<String> ignoreDistFailures;

    /**
     * <p>getFailuresFilename.</p>
     *
     * @return a {@link java.lang.String} object
     */
    protected String getFailuresFilename() {
        return FAILURES_FILENAME;
    }

    /** {@inheritDoc} */
    @Override
    public String getName(Locale locale) {
        return "Dist Tool> Check Source Release";
    }

    /** {@inheritDoc} */
    @Override
    public String getDescription(Locale locale) {
        return "Verification of source release";
    }

    final List<CheckSourceReleaseResult> results = new LinkedList<>();

    private static class DirectoryStatistics {
        final String directory;

        final String groupId;

        int artifactsCount = 0;

        int centralMissing = 0;

        int noCentral = 0;

        int distError = 0;

        int distMissing = 0;

        int distOlder = 0;

        private DirectoryStatistics(String directory, String groupId) {
            this.directory = directory;
            this.groupId = groupId;
        }

        public boolean contains(CheckSourceReleaseResult csrr) {
            return csrr.getConfigurationLine().getDirectory().equals(directory);
        }

        public void addArtifact(CheckSourceReleaseResult result) {
            artifactsCount++;
            if (result.central == null) {
                noCentral++;
            } else if (!result.central.isEmpty()) {
                centralMissing++;
            }
            if (result.dist == null) {
                return;
            }
            if (!result.dist.isEmpty() || !result.distOlder.isEmpty() || result.distOlderFailure != null) {
                distError++;
            }
            if (!result.dist.isEmpty()) {
                distMissing++;
            }
            if (!result.distOlder.isEmpty()) {
                distOlder++;
            }
        }
    }

    private void reportLine(Sink sink, CheckSourceReleaseResult csrr) {
        ConfigurationLineInfo cli = csrr.getConfigurationLine();
        String gitRepositoryId = cli.getGitRepositoryId();

        sink.tableRow();
        sink.tableCell();
        sink.anchor(cli.getArtifactId());
        sink.anchor_();
        sink.rawText(cli.getArtifactId());
        sink.text(" (");
        sink.link("https://github.com/apache/" + gitRepositoryId);
        sink.text(cli.getArtifactId().equals(gitRepositoryId) ? "Git" : (gitRepositoryId + ".git"));
        sink.link_();
        sink.text(")");
        sink.tableCell_();

        // GitHub/ATR/Catalog column
        sink.tableCell();
        sink.link("https://releases.apache.org/projects/" + gitRepositoryId);
        sink.text("ATR");
        sink.link_();
        sink.text("/");
        sink.link("https://release-catalog.apache.org/" + gitRepositoryId);
        sink.text("Catalog");
        sink.link_();
        sink.tableCell_();

        // LATEST column
        sink.tableCell();
        if (cli.isNoCentral()) {
            sink.rawText(csrr.getVersion());
        } else {
            sink.link(cli.getMetadataFileURL(repoBaseUrl));
            sink.rawText(csrr.getVersion());
            sink.link_();
        }
        String releaseCatalogUrl = "https://release-catalog.apache.org/" + gitRepositoryId + "/" + csrr.getVersion();
        sink.link(releaseCatalogUrl);
        try {
            // check that the release exists in catalog
            read(releaseCatalogUrl);
            iconInfo(sink);
        } catch (IOException ioe) {
            // not found
            iconError(sink);
        }
        sink.link_();
        sink.tableCell_();

        // DATE column
        sink.tableCell();
        if (cli.isNoCentral()) {
            sink.rawText(" ");
        } else {
            sink.rawText(cli.getReleaseDateFromMetadata());
        }
        sink.tableCell_();

        // dist column
        sink.tableCell();
        reportDistCell(sink, csrr, cli);
        sink.tableCell_();

        // central column
        sink.tableCell();
        if ("mvnd".equals(cli.getArtifactId())) {
            // no Maven Central publication for mvnd
            sink.text(" ");
        } else {
            sink.link(cli.getBaseURL(repoBaseUrl, ""));
            sink.text("<artifactId>");
            sink.link_();
            sink.text("/");
            sink.link(cli.getVersionnedFolderURL(repoBaseUrl, csrr.getVersion()));
            sink.text(csrr.getVersion());
            sink.link_();
            sink.text("/(source-release)");
            if (csrr.central.isEmpty()) {
                iconSuccess(sink);
            } else {
                iconWarning(sink);
            }
            for (String missing : csrr.central) {
                sink.lineBreak();
                iconError(sink);
                sink.rawText(missing);
            }
        }
        sink.tableCell_();

        sink.tableRow_();
    }

    void reportDistCell(Sink sink, CheckSourceReleaseResult csrr, ConfigurationLineInfo cli) {
        if (csrr.dist != null) {
            String subDirectory = "";
            if (cli.isSrcBin()) {
                subDirectory = csrr.getVersion() + "/source/";
            } else if (cli.isSrcNative()) {
                subDirectory = csrr.getVersion() + "/";
            }
            if (!subDirectory.isEmpty()) {
                sink.link(distributionAreaUrl + cli.getDirectory() + '/' + subDirectory);
                sink.text(subDirectory);
                sink.link_();
            }
            if (csrr.dist.isEmpty() && csrr.distOlder.isEmpty()) {
                String main = cli.getSourceReleaseFilename(csrr.getVersion(), true);
                sink.text(main);
                iconSuccess(sink);
                // list eventual additional files, even if their existence is not checked
                if (cli.isSrcBin()) {
                    // source/*-src.zip & tar.gz + bin/*-bin.zip & tar.gz
                    sink.lineBreak();
                    sink.text(subDirectory + main.replace("-src.zip", "-src.tar.gz"));
                    sink.lineBreak();
                    subDirectory = subDirectory.replace("/source/", "/bin/");
                    sink.link(distributionAreaUrl + cli.getDirectory() + '/' + subDirectory);
                    sink.text(subDirectory);
                    sink.link_();
                    sink.text(main.replace("-src.zip", "-bin.zip"));
                    sink.lineBreak();
                    sink.text(subDirectory + main.replace("-src.zip", "-bin.tar.gz"));
                } else if (cli.isSrcNative()) {
                    // *-src.zip & tar.gz + *-<os>-<arch>.zip & tar.gz
                    sink.lineBreak();
                    sink.text(subDirectory + main.replace("-src.zip", "-src.tar.gz"));
                    sink.lineBreak();
                    sink.text(subDirectory + main.replace("-src.zip", "-<os>-<arch>.zip & tar.gz"));
                    sink.lineBreak();
                    sink.text("- <os> in darwin, linux, windows");
                    sink.lineBreak();
                    sink.text("- <arch> in aarch64, amd64");
                }
            }

            // missing from dist-area?
            StringBuilder cliMissing = new StringBuilder();
            boolean svnSyncIssues = false;
            for (String missing : csrr.dist) {
                sink.lineBreak();
                iconError(sink);
                sink.rawText(missing);

                // check if missing also from svn:dist = the RM forgot to add
                if ((csrr.svnDist != null) && !csrr.svnDist.contains(missing)) {
                    // available in svn:dist but not downloads: sync from svn to downloads
                    svnSyncIssues = true;
                } else if ((csrr.central != null) && !csrr.central.contains(missing)) {
                    // if the release distribution is in central repository, we can get it from there...
                    cliMissing.append("\nwget ");
                    cliMissing.append(cli.getVersionnedFolderURL(repoBaseUrl, csrr.getVersion()));
                    cliMissing.append(missing);
                    cliMissing.append("\nsvn add ").append(missing);
                }
            }
            if (!cliMissing.toString().isEmpty()) {
                sink.lineBreak();
                SinkEventAttributeSet atts = new SinkEventAttributeSet();
                sink.unknown("pre", new Object[] {Integer.valueOf(HtmlMarkup.TAG_TYPE_START)}, atts);
                sink.text(cliMissing.toString());
                sink.unknown("pre", new Object[] {Integer.valueOf(HtmlMarkup.TAG_TYPE_END)}, null);
            } else if (svnSyncIssues) {
                sink.lineBreak();
                iconInfo(sink);
                sink.text("infra sync issue: available in svn:dist ");
                String svnDist = svnDistAreaUrl + cli.getDirectory() + '/' + subDirectory;
                sink.link(svnDist);
                sink.text(svnDist);
                sink.link_();
            }

            if (csrr.distOlderFailure != null) {
                sink.lineBreak();
                iconWarning(sink);
                sink.text(csrr.distOlderFailure);
            }

            StringBuilder cliOlder = new StringBuilder();
            for (String missing : csrr.distOlder) {
                sink.lineBreak();
                iconRemove(sink);
                sink.rawText(missing);
                cliOlder.append("\nsvn rm ").append(missing);
            }
            // keep the older version as long as the latest one is incomplete
            if (!cliOlder.toString().isEmpty() && csrr.dist.isEmpty() && csrr.svnDist.isEmpty()) {
                sink.lineBreak();
                SinkEventAttributeSet atts = new SinkEventAttributeSet();
                sink.unknown("pre", new Object[] {Integer.valueOf(HtmlMarkup.TAG_TYPE_START)}, atts);
                sink.text(cliOlder.toString());
                sink.unknown("pre", new Object[] {Integer.valueOf(HtmlMarkup.TAG_TYPE_END)}, null);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        if (!outputDirectory.exists()) {
            outputDirectory.mkdirs();
        }

        prepareReportData();

        DirectoryStatistics stats = new DirectoryStatistics("", "org.apache.maven"); // global stats

        List<DirectoryStatistics> statistics = new ArrayList<>();
        DirectoryStatistics current = null;
        for (CheckSourceReleaseResult csrr : results) {
            if ((current == null) || !current.contains(csrr)) {
                current = new DirectoryStatistics(
                        csrr.getConfigurationLine().getDirectory(),
                        csrr.getConfigurationLine().getGroupId());
                statistics.add(current);
            }
            current.addArtifact(csrr);
            stats.addArtifact(csrr);
        }

        Sink sink = getSink();
        sink.head();
        sink.title();
        sink.text("Check source release");
        sink.title_();
        sink.head_();

        sink.body();
        sink.section1();
        sink.paragraph();
        sink.text("Check Source Release"
                + " (= <artifactId>-<version>-source-release.zip + .asc + .sha1 or .sha512) availability in:");
        sink.paragraph_();
        sink.list();
        sink.listItem();
        sink.text("Apache Maven distribution area: ");
        sink.link(distributionAreaUrl);
        sink.text(distributionAreaUrl);
        sink.link_();
        sink.text(", sync'ed from svn distribution area ");
        sink.link("https://dist.apache.org/repos/dist/release/maven/");
        sink.text("https://dist.apache.org/repos/dist/release/maven/");
        sink.link_();
        sink.text(", archived to Apache Archive Distribution area ");
        sink.link("https://archive.apache.org/dist/maven/");
        sink.text("https://archive.apache.org/dist/maven/");
        sink.link_();
        sink.listItem_();
        sink.listItem();
        sink.text("Maven central repository: ");
        sink.link(repoBaseUrl);
        sink.text(repoBaseUrl);
        sink.link_();
        sink.listItem_();
        sink.list_();
        sink.paragraph();
        sink.text("Also links to ATR and Catalog:");
        sink.paragraph_();
        sink.list();
        sink.listItem();
        sink.text("Maven Committee in ATR: ");
        sink.link("https://releases.apache.org/committees/maven");
        sink.text("https://releases.apache.org/committees/maven");
        sink.link_();
        sink.listItem_();
        sink.listItem();
        sink.text("ATR Release Catalog UI for Maven: ");
        sink.link("https://release-catalog.apache.org/maven/index.html");
        sink.text("https://release-catalog.apache.org/maven/index.html");
        sink.link_();
        sink.listItem_();
        sink.listItem();
        sink.text("ATR Release Catalog project releases data: ");
        sink.link("https://release-catalog.apache.org/project_releases.json");
        sink.text("https://release-catalog.apache.org/project_releases.json");
        sink.link_();
        sink.listItem_();
        sink.list_();
        sink.paragraph();
        sink.text("Only the latest version of each configured line should be in the distribution area: "
                + "older versions are reported as to be removed.");
        sink.paragraph_();
        sink.section1_();

        sink.table();
        sink.tableRows(null, true);
        sink.tableRow();
        sink.tableHeaderCell();
        sink.rawText("groupId/artifactId (");
        sink.link("https://github.com/orgs/apache/repositories?q=maven");
        sink.text("Git");
        sink.link_();
        sink.rawText("): " + String.valueOf(stats.artifactsCount));
        sink.tableHeaderCell_();
        sink.tableHeaderCell();
        sink.link("https://releases.apache.org/committees/maven");
        sink.text("ATR");
        sink.link_();
        sink.text("/");
        sink.link("https://release-catalog.apache.org/maven/index.html");
        sink.text("Catalog");
        sink.link_();
        sink.tableHeaderCell_();
        sink.tableHeaderCell();
        sink.rawText("LATEST");
        sink.tableHeaderCell_();
        sink.tableHeaderCell();
        sink.rawText("DATE");
        sink.tableHeaderCell_();
        reportStatisticsHeader(stats, sink);
        sink.tableRow_();

        Iterator<DirectoryStatistics> dirs = statistics.iterator();
        current = null;

        for (CheckSourceReleaseResult csrr : results) {
            if ((current == null) || !current.contains(csrr)) {
                current = dirs.next();

                sink.tableRow();
                sink.tableHeaderCell();
                // shorten groupid
                sink.rawText(csrr.getConfigurationLine().getGroupId().replaceAll("org.apache.maven", "o.a.m") + ": "
                        + String.valueOf(current.artifactsCount));
                sink.tableHeaderCell_();
                sink.tableHeaderCell();
                sink.rawText(" ");
                sink.tableHeaderCell_();
                sink.tableHeaderCell();
                sink.rawText(" ");
                sink.tableHeaderCell_();
                sink.tableHeaderCell();
                sink.rawText(" ");
                sink.tableHeaderCell_();
                reportStatisticsHeader(current, sink);
                sink.tableRow_();
            }

            reportLine(sink, csrr);
        }

        sink.tableRows_();
        sink.table_();
        sink.body_();
        sink.flush();
        sink.close();
    }

    private void reportStatisticsHeader(DirectoryStatistics current, Sink sink) {
        sink.tableHeaderCell();
        if (!NOT_IN_DISTRIBUTION_AREA.equals(current.directory)) {
            sink.link(distributionAreaUrl + current.directory);
            sink.text("<dist-area>/" + current.directory);
            sink.link_();
            sink.rawText(": " + String.valueOf(current.artifactsCount - current.distError));
            iconSuccess(sink);
            if (current.distError > 0) {
                sink.rawText("/" + String.valueOf(current.distError));
                iconWarning(sink);
                sink.rawText("= " + String.valueOf(current.distMissing));
                iconError(sink);
                sink.rawText("/" + String.valueOf(current.distOlder));
                iconRemove(sink);
            }
        }
        sink.tableHeaderCell_();

        sink.tableHeaderCell();
        if (current.artifactsCount == current.noCentral) {
            sink.text(" ");
        } else {
            sink.link(repoBaseUrl + current.groupId.replace('.', '/'));
            sink.text("<central>/" + current.groupId.replace('.', '/').replace("org/apache/maven", "o/a/m"));
            sink.link_();
            sink.rawText(": " + String.valueOf(current.artifactsCount - current.centralMissing - current.noCentral));
            iconSuccess(sink);
            if (current.centralMissing > 0) {
                sink.rawText("/" + String.valueOf(current.centralMissing));
                iconWarning(sink);
            }
        }
        sink.tableHeaderCell_();
    }

    /**
     * Report a pattern for an artifact source release.
     *
     * @param artifact artifact name
     * @return regex
     */
    protected static String getSourceReleasePattern(String artifact) {
        return "^" + artifact + "-([0-9].*)-source-release.*$";
    }

    private String cachedUrl;

    private Document cachedDocument;

    Document read(String url) throws IOException {
        if (url.startsWith(distributionAreaUrl)) {
            // distribution area: cache content, since it is read multiple times
            if (!url.equals(cachedUrl)) {
                cachedUrl = url;
                cachedDocument = JsoupRetry.get(url);
            }
            return cachedDocument;
        } else {
            return JsoupRetry.get(url);
        }
    }

    private Elements selectLinks(String repourl) throws IOException {
        try {
            return read(repourl).select("a[href]");
        } catch (IOException ioe) {
            throw new IOException("IOException while reading " + repourl, ioe);
        }
    }

    /**
     * Find what belongs to other versions than the given one, ignoring versions out of the configured range.
     * Version directories that are not older are only logged: a newer one shows that the given version is outdated.
     *
     * @param hrefs links of the component's directory index
     * @param cli the component
     * @param version the version to keep
     * @return source release files or, for components with one directory per version, version directories
     */
    List<String> findOld(List<String> hrefs, ConfigurationLineInfo cli, String version) {
        boolean versionDirectories = cli.isSrcBin() || cli.isSrcNative();
        Pattern pattern =
                Pattern.compile(versionDirectories ? "^([0-9][^/]*)/$" : getSourceReleasePattern(cli.getArtifactId()));
        String latest = versionDirectories ? version + "/" : cli.getSourceReleaseFilename(version, true);

        List<String> old = new LinkedList<>();
        for (String href : hrefs) {
            Matcher m = pattern.matcher(href);
            if (!m.matches() || href.startsWith(latest)) {
                continue;
            }
            if (cli.getVersionRange() != null
                    && !cli.getVersionRange().containsVersion(new DefaultArtifactVersion(m.group(1)))) {
                // ignore version not in range
                continue;
            }
            if (versionDirectories
                    && new DefaultArtifactVersion(m.group(1)).compareTo(new DefaultArtifactVersion(version)) >= 0) {
                getLog().warn(cli.getArtifactId() + " " + m.group(1) + " is not older than the checked version "
                        + version);
                continue;
            }
            old.add(versionDirectories ? m.group(1) : href);
        }
        return old;
    }

    private List<String> checkContainsOld(String url, ConfigurationLineInfo cli, String version) throws IOException {
        List<String> retrievedOldFiles = findOld(selectLinks(url).eachAttr("href"), cli, version);

        if (!retrievedOldFiles.isEmpty()) {
            // write the following output in red so it's more readable in jenkins console
            addErrorLine(
                    cli,
                    version,
                    ignoreDistFailures,
                    "Different version than " + version + " for " + cli.getArtifactId() + " available in " + url);
            for (String sourceItem : retrievedOldFiles) {
                addErrorLine(cli, version, ignoreDistFailures, " > " + sourceItem + " <");
            }
        }

        return retrievedOldFiles;
    }

    /**
     * Check that url points to a directory index containing expected release files (archives + .asc + fingerprint)
     *
     * @param url
     * @param cli
     * @param version
     * @return missing files
     */
    private List<String> checkDirectoryIndex(String url, ConfigurationLineInfo cli, String version, boolean dist) {
        Set<String> retrievedFiles = new HashSet<>();
        List<String> missingFiles = new ArrayList<>();

        try {
            Elements links = selectLinks(url);
            for (Element e : links) {
                retrievedFiles.add(e.attr("href"));
            }
        } catch (IOException e) {
            missingFiles.add(url + ": " + e.getMessage());
        }

        String sourceReleaseFilename = cli.getSourceReleaseFilename(version, dist);

        // require source release file
        if (!retrievedFiles.contains(sourceReleaseFilename)) {
            missingFiles.add(sourceReleaseFilename);
        }
        // require source release file signature (.asc)
        if (!retrievedFiles.contains(sourceReleaseFilename + ".asc")) {
            missingFiles.add(sourceReleaseFilename + ".asc");
        }
        // require source release file checksum (.sha1 or .sha512)
        if (!(retrievedFiles.contains(sourceReleaseFilename + ".sha1")
                || retrievedFiles.contains(sourceReleaseFilename + ".sha512"))) {
            missingFiles.add(sourceReleaseFilename + ".sha1 or .sha512");
        }

        if (!missingFiles.isEmpty()) {
            boolean error = addErrorLine(
                    cli, version, ignoreDistFailures, "Missing file for " + cli.getArtifactId() + " in " + url);
            for (String sourceItem : missingFiles) {
                addErrorLine(cli, version, ignoreDistFailures, " > " + sourceItem + " <");
            }
            if (error) {
                getLog().warn("==> when reading " + url + " got following hrefs: " + retrievedFiles);
            }
        }

        return missingFiles;
    }

    /** {@inheritDoc} */
    @Override
    protected void checkArtifact(ConfigurationLineInfo configLine, String version) throws MavenReportException {
        CheckSourceReleaseResult result = new CheckSourceReleaseResult(configLine, version);
        results.add(result);
        try {
            // central
            if (!configLine.isNoCentral()) {
                String centralUrl = configLine.getVersionnedFolderURL(repoBaseUrl, version);
                result.setMissingCentralSourceRelease(checkDirectoryIndex(centralUrl, configLine, version, false));
            }

            if (NOT_IN_DISTRIBUTION_AREA.equals(configLine.getDirectory())) {
                // no distribution check
                return;
            }

            // dist
            String distPath = configLine.getDirectory() + (configLine.isSrcBin() ? ("/" + version + "/source") : "");
            if (configLine.isSrcNative()) {
                distPath = configLine.getDirectory() + "/" + version;
            }
            String distUrl = distributionAreaUrl + distPath;
            String svnDistUrl = svnDistAreaUrl + distPath;
            result.setMissingDistSourceRelease(checkDirectoryIndex(distUrl, configLine, version, true));
            result.setMissingSvnDistSourceRelease(checkDirectoryIndex(svnDistUrl, configLine, version, true));
            result.setDistOlderSourceRelease(
                    checkContainsOld(distributionAreaUrl + configLine.getDirectory(), configLine, version));
        } catch (IOException ex) {
            // only this check is incomplete: keep the results of the others
            result.setDistOlderFailure("Older versions not checked: " + ex.getMessage());
            addErrorLine(
                    configLine,
                    version,
                    ignoreDistFailures,
                    "Older versions of " + configLine.getArtifactId() + " not checked: " + ex.getMessage());
        }
    }
}
