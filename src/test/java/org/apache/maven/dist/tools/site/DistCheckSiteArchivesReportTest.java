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

import java.util.List;
import java.util.stream.Stream;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DistCheckSiteArchivesReportTest {

    @ParameterizedTest
    @CsvSource({
        "maven-clean-plugin-3.4.1, maven-clean-plugin, 3.4.1, 3.4, false",
        "maven-pmd-plugin-3.10.0, maven-pmd-plugin, 3.10.0, 3.10, false",
        "plugin-tools-3.0, plugin-tools, 3.0, 3.0, false",
        "resolver-ant-tasks-1.5.2, resolver-ant-tasks, 1.5.2, 1.5, false",
        "maven-compiler-plugin-4.0.0-beta-1, maven-compiler-plugin, 4.0.0-beta-1, 4.0, true",
        "surefire-3.6.0-M1, surefire, 3.6.0-M1, 3.6, true",
        "asf-40, asf, 40, 40, false",
        "3.5.1, default, 3.5.1, 3.5, false"
    })
    void parsesDirectory(String directory, String artifact, String version, String minorVersion, boolean preRelease) {
        SiteArchive archive = SiteArchive.parse(directory, "default");

        assertEquals(new SiteArchive(directory, artifact, version), archive);
        assertEquals(minorVersion, archive.minorVersion());
        assertEquals(preRelease, archive.isPreRelease());
    }

    @ParameterizedTest
    @ValueSource(strings = {"LATEST", "scm-LATEST", "maven-jar-plugin-LATEST-4.x", "resolver-LATEST-1.9.22", ".."})
    void ignoresOtherDirectories(String directory) {
        assertNull(SiteArchive.parse(directory, "default"));
    }

    @Test
    void findsAllButLatestPatchRelease() {
        assertEquals(
                List.of("a-3.6.0 < a-3.6.2", "a-3.6.1 < a-3.6.2", "a-3.10.9 < a-3.10.10", "b-3.0 < b-3.0.1"),
                findOutdated("a-3.10.10", "a-3.10.9", "a-3.6.0", "a-3.6.1", "a-3.6.2", "b-3.0", "b-3.0.1", "b-3.6.0"));
    }

    @Test
    void keepsVersionsWithSingleNumber() {
        assertEquals(List.of(), findOutdated("asf-39", "asf-40", "maven-40", "maven-50"));
    }

    @Test
    void findsPreReleases() {
        assertEquals(
                List.of("a-3.6.0-M1 < a-3.6.0", "a-4.0.0-beta-2 < a-4.0.0-beta-10"),
                findOutdated("a-3.6.0", "a-3.6.0-M1", "a-4.0.0-beta-10", "a-4.0.0-beta-2"));
    }

    @Test
    void keepsReleaseIfOnlyPreReleaseIsNewer() {
        assertEquals(List.of(), findOutdated("a-3.6.0", "a-3.6.1-beta-1"));
    }

    @Test
    void readsListing() {
        String url = "https://svn.apache.org/plugin-testing-archives/";
        String listing = "<h2>asf - Revision 1: /plugin-testing-archives</h2><ul>"
                + "<li><a href=\"../\">..</a></li>"
                + "<li><a href=\"3.5.1/\">3.5.1/</a></li>"
                + "<li><a href=\"HEADER.html\">HEADER.html</a></li>"
                + "<li><a href=\"LATEST/\">LATEST/</a></li></ul>";

        assertEquals(
                List.of(new SiteArchive("3.5.1", "plugin-testing", "3.5.1")),
                DistCheckSiteArchivesReport.readArchives(Jsoup.parse(listing), url));
    }

    @Test
    void suggestsRemoveCommand() {
        assertEquals(
                "svn rm -m \"Remove outdated site archive a-3.6.0\" https://svn.apache.org/a-archives/a-3.6.0",
                DistCheckSiteArchivesReport.getRemoveCommand(
                        "https://svn.apache.org/a-archives/", SiteArchive.parse("a-3.6.0", "a")));
    }

    private static List<String> findOutdated(String... directories) {
        List<SiteArchive> archives = Stream.of(directories)
                .map(directory -> SiteArchive.parse(directory, "default"))
                .toList();
        return SiteArchive.findOutdated(archives).stream()
                .map(outdated -> outdated.archive().directory() + " < "
                        + outdated.latest().directory())
                .toList();
    }
}
