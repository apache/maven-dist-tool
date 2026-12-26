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
package org.apache.maven.dist.tools.site;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.maven.dist.tools.AbstractDistCheckReport;
import org.apache.maven.dist.tools.ConfigurationLineInfo;
import org.apache.maven.dist.tools.JsoupRetry;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.reporting.MavenReportException;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Check that only one site archive per minor version (x.y) is kept, i.e. the one of the latest patch release.
 */
@Mojo(name = "check-site-archives", requiresProject = false)
public class DistCheckSiteArchivesReport extends AbstractDistCheckReport {
    /** Constant <code>FAILURES_FILENAME="check-site-archives.log"</code> */
    public static final String FAILURES_FILENAME = "check-site-archives.log";

    private static final String MAVEN_COMPONENTS_URL = "https://svn.apache.org/repos/asf/maven/website/components/";

    private static final String DOXIA_COMPONENTS_URL =
            "https://svn.apache.org/repos/asf/maven/doxia/website/components/";

    private static final String ARCHIVES_SUFFIX = "-archives/";

    // TODO Maven core (ref/) is not checked, see https://github.com/apache/maven-dist-tool/issues/290
    private static final List<String> ARCHIVES_URLS = List.of(
            // collections of projects
            MAVEN_COMPONENTS_URL + "extensions-archives/",
            MAVEN_COMPONENTS_URL + "plugins-archives/",
            MAVEN_COMPONENTS_URL + "pom-archives/",
            MAVEN_COMPONENTS_URL + "shared-archives/",
            MAVEN_COMPONENTS_URL + "skins-archives/",
            MAVEN_COMPONENTS_URL + "resolver-archives/",
            MAVEN_COMPONENTS_URL + "tools-archives/",
            // individual projects
            MAVEN_COMPONENTS_URL + "ant-tasks-archives/",
            MAVEN_COMPONENTS_URL + "apache-resource-bundles-archives/",
            MAVEN_COMPONENTS_URL + "archetype-archives/",
            MAVEN_COMPONENTS_URL + "archetypes-archives/",
            MAVEN_COMPONENTS_URL + "enforcer-archives/",
            MAVEN_COMPONENTS_URL + "jxr-archives/",
            MAVEN_COMPONENTS_URL + "maven-indexer-archives/",
            MAVEN_COMPONENTS_URL + "maven-release-archives/",
            MAVEN_COMPONENTS_URL + "plugin-testing-archives/",
            MAVEN_COMPONENTS_URL + "plugin-tools-archives/",
            MAVEN_COMPONENTS_URL + "scm-archives/",
            MAVEN_COMPONENTS_URL + "surefire-archives/",
            MAVEN_COMPONENTS_URL + "wagon-archives/",
            // Doxia
            DOXIA_COMPONENTS_URL + "doxia-archives/",
            DOXIA_COMPONENTS_URL + "doxia-sitetools-archives/",
            DOXIA_COMPONENTS_URL + "doxia-tools-archives/");

    /**
     * Dist Check Site Archives Report.
     */
    public DistCheckSiteArchivesReport() {}

    /** {@inheritDoc} */
    @Override
    protected void executeReport(Locale locale) throws MavenReportException {
        Map<String, List<SiteArchive>> archives = new LinkedHashMap<>();
        try {
            // remove the result of a previous build
            Path directory = Files.createDirectories(failuresDirectory.toPath());
            Files.deleteIfExists(directory.resolve(FAILURES_FILENAME));

            for (String url : ARCHIVES_URLS) {
                archives.put(url, readArchives(JsoupRetry.get(url), url));
            }
        } catch (IOException e) {
            throw new MavenReportException("Cannot check the site archives", e);
        }

        Sink sink = getSink();
        sink.head();
        sink.title();
        sink.text("Check site archives");
        sink.title_();
        sink.head_();

        sink.body();
        generateIntroduction(sink);
        archives.forEach((url, siteArchives) -> generateDirectory(sink, url, siteArchives));
        sink.body_();
        sink.flush();
        sink.close();
    }

    /**
     * Read the archives from the listing of a Subversion directory.
     *
     * @param listing the listing
     * @param url the URL of the directory
     * @return the archives of versions
     */
    static List<SiteArchive> readArchives(Document listing, String url) {
        String name = getName(url);
        String defaultArtifact = name.substring(0, name.length() - ARCHIVES_SUFFIX.length());

        List<SiteArchive> archives = new ArrayList<>();
        for (Element link : listing.select("li > a[href$=/]")) {
            String href = link.attr("href");
            SiteArchive archive = SiteArchive.parse(href.substring(0, href.length() - 1), defaultArtifact);
            if (archive != null) {
                archives.add(archive);
            }
        }
        return archives;
    }

    /** Get the last segment of the URL of a directory, including the trailing slash. */
    private static String getName(String url) {
        return url.substring(url.lastIndexOf('/', url.length() - 2) + 1);
    }

    static String getRemoveCommand(String url, SiteArchive archive) {
        return "svn rm -m \"Remove outdated site archive " + archive.directory() + "\" " + url + archive.directory();
    }

    private static void generateIntroduction(Sink sink) {
        sink.paragraph();
        sink.text("Only one site archive per minor version (x.y) should be kept, i.e. the one of the latest patch"
                + " release. See ");
        sink.link("https://maven.apache.org/developers/website/index.html");
        sink.text("Maven website structure");
        sink.link_();
        sink.text(" for details on site vs components.");
        sink.paragraph_();

        sink.paragraph();
        sink.text("The archive of a pre-release is outdated as soon as there is a later version of the same minor"
                + " version, no matter if it is a pre-release or a release: 4.0.0-beta-1 is outdated by 4.0.0-beta-5,"
                + " and 3.6.0-M1 by 3.6.0. The archive of a release is only outdated by a later release, never by a"
                + " later pre-release.");
        sink.paragraph_();
    }

    private void generateDirectory(Sink sink, String url, List<SiteArchive> archives) {
        List<SiteArchive.Outdated> outdated = SiteArchive.findOutdated(archives);

        sink.section2();
        sink.sectionTitle2();
        sink.link(url);
        sink.text(getName(url));
        sink.link_();
        sink.sectionTitle2_();

        sink.paragraph();
        if (outdated.isEmpty()) {
            iconSuccess(sink);
        }
        sink.text(" " + outdated.size() + " of " + archives.size() + " archives are outdated.");
        sink.paragraph_();

        if (!outdated.isEmpty()) {
            generateTable(sink, url, outdated);
        }
        sink.section2_();
    }

    private void generateTable(Sink sink, String url, List<SiteArchive.Outdated> outdated) {
        sink.table();
        sink.tableRows(null, true);
        sink.tableRow();
        for (String header : List.of("Artifact", "Outdated", "Latest", "Command")) {
            sink.tableHeaderCell();
            sink.text(header);
            sink.tableHeaderCell_();
        }
        sink.tableRow_();

        for (SiteArchive.Outdated entry : outdated) {
            SiteArchive archive = entry.archive();
            String latest = entry.latest().version();
            String command = getRemoveCommand(url, archive);

            sink.tableRow();
            sink.tableCell();
            sink.text(archive.artifact());
            sink.tableCell_();

            sink.tableCell();
            iconError(sink);
            addErrorLine(
                    null,
                    null,
                    null,
                    archive.artifact() + ": site archive " + archive.version() + " is outdated by " + latest + ": "
                            + command);
            sink.text(" ");
            sink.link(url + archive.directory() + "/");
            sink.text(archive.version());
            sink.link_();
            sink.tableCell_();

            sink.tableCell();
            sink.text(latest);
            sink.tableCell_();

            sink.tableCell();
            sink.monospaced();
            sink.text(command);
            sink.monospaced_();
            sink.tableCell_();
            sink.tableRow_();
        }
        sink.tableRows_();
        sink.table_();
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
        return FAILURES_FILENAME;
    }

    /** {@inheritDoc} */
    @Override
    public String getName(Locale locale) {
        return "Dist Tool> Check Site Archives";
    }

    /** {@inheritDoc} */
    @Override
    public String getDescription(Locale locale) {
        return "Verification that only the site archive of the latest patch release is kept per minor version";
    }
}
